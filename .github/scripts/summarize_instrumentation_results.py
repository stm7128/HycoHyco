#!/usr/bin/env python3
"""AndroidTest の JUnit XML 結果を厳格に検証し、安全な要約だけを生成する。

生ログ、例外本文、スタックトレース、logcat、スクリーンショット、APK、秘密情報は
一切出力しない。0件・欠損・破損・全件スキップ・必須クラス未実行・失敗は非ゼロで終了する。
"""

from __future__ import annotations

import argparse
from dataclasses import asdict, dataclass
import json
from pathlib import Path
import sys
from xml.etree import ElementTree

_SCRIPT_DIR = str(Path(__file__).resolve().parent)
if _SCRIPT_DIR not in sys.path:
    sys.path.insert(0, _SCRIPT_DIR)

from ci_report_sanitizer import (  # noqa: E402
    format_markdown_code,
    sanitize_status,
    sanitize_test_name,
    sanitize_token,
)

MAX_FAILED_TESTS = 50


@dataclass(frozen=True)
class ClassResultSummary:
    class_name: str
    total: int
    passed: int
    failures: int
    errors: int
    skipped: int


@dataclass(frozen=True)
class FailedCaseSummary:
    class_name: str
    test_name: str
    kind: str


@dataclass(frozen=True)
class InstrumentationSummary:
    status: str
    stage: str
    api_level: str
    system_image: str
    boot_duration_sec: int | None
    test_duration_sec: int | None
    total_duration_sec: int | None
    xml_file_count: int
    corrupt_xml_count: int
    total_tests: int
    passed_tests: int
    failed_tests_count: int
    error_tests_count: int
    skipped_tests: int
    required_classes: list[str]
    missing_required_classes: list[str]
    class_results: list[ClassResultSummary]
    failed_tests: list[FailedCaseSummary]
    failed_tests_truncated: bool
    reasons: list[str]


def _is_within_dir(target: Path, base: Path) -> bool:
    try:
        target.resolve().relative_to(base.resolve())
        return True
    except ValueError:
        return False


def _parse_int_opt(raw: str | None) -> int | None:
    stripped = (raw or "").strip()
    return int(stripped) if stripped.isdigit() else None


def _iter_testsuites(root: ElementTree.Element) -> list[ElementTree.Element]:
    if root.tag == "testsuite":
        return [root]
    return list(root.findall("testsuite")) if root.tag == "testsuites" else []


def collect_instrumentation_summary(
    results_dir: Path,
    required_classes: list[str],
    stage: str,
    api_level: str,
    system_image: str,
    boot_duration_sec: int | None = None,
    test_duration_sec: int | None = None,
    total_duration_sec: int | None = None,
) -> tuple[InstrumentationSummary, int]:
    """結果ディレクトリを解析して要約と終了コード (0=成功, 1=失敗) を返す。"""
    safe_stage = sanitize_token(stage, fallback="unknown", max_len=64)
    safe_api = sanitize_token(api_level, fallback="unknown", max_len=16)
    safe_image = sanitize_token(system_image.replace(";", "_"), fallback="unknown", max_len=120)
    sanitized_required = [sanitize_test_name(cls, fallback_prefix="redacted-class") for cls in required_classes]

    reasons: list[str] = []
    class_counts: dict[str, dict[str, int]] = {}
    failed_cases: list[FailedCaseSummary] = []
    truncated = False
    xml_count = corrupt_count = total = passed = failures = errors = skipped = 0

    xml_files = sorted(results_dir.rglob("TEST-*.xml")) if results_dir.is_dir() else []
    if not results_dir.is_dir():
        reasons.append("results_dir_missing")
    elif not xml_files:
        reasons.append("no_xml_files")

    for xml_path in xml_files:
        if xml_path.is_symlink() or not _is_within_dir(xml_path, results_dir):
            corrupt_count += 1
            continue
        xml_count += 1
        try:
            root = ElementTree.fromstring(xml_path.read_text(encoding="utf-8", errors="replace"))
        except ElementTree.ParseError:
            corrupt_count += 1
            continue
        suites = _iter_testsuites(root)
        if not suites:
            corrupt_count += 1
            continue
        for suite in suites:
            cases = suite.findall("testcase")
            counts = {"tests": len(cases)}
            for attr, tag in (("failures", "failure"), ("errors", "error"), ("skipped", "skipped")):
                counts[attr] = sum(case.find(tag) is not None for case in cases)
            # 属性省略は許容し、宣言がある場合だけ実数との一致を要求する。
            for attr, actual in counts.items():
                declared = suite.get(attr)
                if declared is not None and _parse_int_opt(declared) != actual:
                    reasons.append("suite_count_mismatch")
                    break
            for case in cases:
                raw_cls = case.attrib.get("classname") or ""
                safe_cls = sanitize_test_name(raw_cls, fallback_prefix="redacted-class", empty_fallback="unknown-class")
                entry = class_counts.setdefault(
                    raw_cls, {"total": 0, "passed": 0, "failures": 0, "errors": 0, "skipped": 0}
                )
                entry["total"] += 1
                total += 1
                if case.find("skipped") is not None:
                    entry["skipped"] += 1
                    skipped += 1
                elif (kind := "failure" if case.find("failure") is not None else "error" if case.find("error") is not None else None):
                    entry["failures" if kind == "failure" else "errors"] += 1
                    if kind == "failure":
                        failures += 1
                    else:
                        errors += 1
                    if len(failed_cases) >= MAX_FAILED_TESTS:
                        truncated = True
                    else:
                        failed_cases.append(FailedCaseSummary(safe_cls, sanitize_test_name(case.attrib.get("name")), kind))
                else:
                    entry["passed"] += 1
                    passed += 1

    if corrupt_count > 0:
        reasons.append("corrupt_xml")
    if total == 0:
        reasons.append("zero_tests")
    elif passed + failures + errors == 0:
        reasons.append("all_skipped")
    if failures > 0 or errors > 0:
        reasons.append("test_failures")

    missing_required = [
        safe_req
        for raw_req, safe_req in zip(required_classes, sanitized_required)
        if (c := class_counts.get(raw_req)) is None or (c["passed"] + c["failures"] + c["errors"]) < 1
    ]
    if missing_required:
        reasons.append("missing_required_classes")
    if safe_stage != "completed":
        reasons.append("incomplete_stage")

    class_results = [
        ClassResultSummary(
            sanitize_test_name(raw_cls, fallback_prefix="redacted-class"),
            c["total"], c["passed"], c["failures"], c["errors"], c["skipped"],
        )
        for raw_cls, c in sorted(class_counts.items())
    ]
    ok = not reasons
    return InstrumentationSummary(
        status="success" if ok else "failure",
        stage=safe_stage,
        api_level=safe_api,
        system_image=safe_image,
        boot_duration_sec=boot_duration_sec,
        test_duration_sec=test_duration_sec,
        total_duration_sec=total_duration_sec,
        xml_file_count=xml_count,
        corrupt_xml_count=corrupt_count,
        total_tests=total,
        passed_tests=passed,
        failed_tests_count=failures,
        error_tests_count=errors,
        skipped_tests=skipped,
        required_classes=sanitized_required,
        missing_required_classes=missing_required,
        class_results=class_results,
        failed_tests=failed_cases,
        failed_tests_truncated=truncated,
        reasons=reasons,
    ), (0 if ok else 1)


def render_markdown(summary: InstrumentationSummary) -> str:
    lines = [
        "# AndroidTest 実行要約レポート",
        "",
        f"- 結果: {format_markdown_code(sanitize_status(summary.status))}",
        f"- 段階: {format_markdown_code(summary.stage)}",
        f"- API レベル: {format_markdown_code(summary.api_level)}",
        f"- イメージ: {format_markdown_code(summary.system_image)}",
        f"- 所要時間（秒）: boot={summary.boot_duration_sec} / test={summary.test_duration_sec} / total={summary.total_duration_sec}",
        f"- 件数: 合計={summary.total_tests} / 成功={summary.passed_tests} / 失敗={summary.failed_tests_count} / エラー={summary.error_tests_count} / スキップ={summary.skipped_tests}",
    ]
    if summary.reasons:
        lines.append(f"- 失敗理由コード: {', '.join(format_markdown_code(r) for r in summary.reasons)}")
    if summary.missing_required_classes:
        lines.append("- 未実行の必須クラス: " + ", ".join(format_markdown_code(c) for c in summary.missing_required_classes))
    if summary.class_results:
        lines.extend(["", "## クラス別集計", ""])
        lines.extend(
            f"- {format_markdown_code(it.class_name)}: total={it.total} pass={it.passed} fail={it.failures} err={it.errors} skip={it.skipped}"
            for it in summary.class_results
        )
    if summary.failed_tests:
        lines.extend(["", "## 失敗テスト", ""])
        lines.extend(
            f"- [{format_markdown_code(fc.kind)}] {format_markdown_code(fc.class_name)} :: {format_markdown_code(fc.test_name)}"
            for fc in summary.failed_tests
        )
        if summary.failed_tests_truncated:
            lines.append(f"- （上限 {MAX_FAILED_TESTS} 件により省略あり）")
    lines.extend(["", "生ログ・スタックトレース・logcat・画面・APK・秘密情報は含めていません。"])
    return "\n".join(lines) + "\n"


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="AndroidTest 結果検証・安全要約生成")
    parser.add_argument("--results-dir", type=Path, required=True)
    parser.add_argument("--required-class", action="append", default=[])
    parser.add_argument("--stage", default="completed")
    parser.add_argument("--api-level", default="unknown")
    parser.add_argument("--system-image", default="unknown")
    parser.add_argument("--boot-duration-sec", default=None)
    parser.add_argument("--test-duration-sec", default=None)
    parser.add_argument("--total-duration-sec", default=None)
    parser.add_argument("--output-dir", type=Path, required=True)
    args = parser.parse_args(argv)
    summary, rc = collect_instrumentation_summary(
        args.results_dir, args.required_class, args.stage, args.api_level, args.system_image,
        _parse_int_opt(args.boot_duration_sec), _parse_int_opt(args.test_duration_sec), _parse_int_opt(args.total_duration_sec),
    )
    args.output_dir.mkdir(parents=True, exist_ok=True)
    (args.output_dir / "summary.json").write_text(json.dumps(asdict(summary), ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    (args.output_dir / "summary.md").write_text(render_markdown(summary), encoding="utf-8")
    return rc


if __name__ == "__main__":
    sys.exit(main())
