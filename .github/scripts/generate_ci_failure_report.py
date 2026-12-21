#!/usr/bin/env python3
"""CI 失敗時に公開リポジトリ向けの安全な要約レポートを生成する。

生ログ、例外本文、標準出力・標準エラー、絶対パス、認証情報、署名鍵、APK、mapping.txt は
一切収集・出力しない。許可したメタデータのみを厳格に検証して保存する。
"""

from __future__ import annotations

import argparse
from dataclasses import asdict, dataclass
import json
from pathlib import Path
import re
import sys
from xml.etree import ElementTree

MAX_FAILED_TESTS = 50
MAX_LINT_ISSUES = 50
MAX_TOKEN_LEN = 160

SAFE_NAME_RE = re.compile(r"^[A-Za-z0-9_.$ -]{1,160}$")
SAFE_REL_PATH_RE = re.compile(r"^[A-Za-z0-9_./-]{1,200}$")
SAFE_STATUS_RE = re.compile(r"^[a-z_-]{1,32}$")
SAFE_ID_RE = re.compile(r"^[A-Za-z0-9_.-]{1,80}$")
SECRET_LIKE_RE = re.compile(
    r"(?i)(cookie|user_session|token|secret|password|keystore|bearer|authorization|api[_-]?key|-----begin)"
)


@dataclass(frozen=True)
class FailedTestSummary:
    class_name: str
    test_name: str
    kind: str


@dataclass(frozen=True)
class LintIssueSummary:
    issue_id: str
    severity: str
    file: str
    line: int | None


@dataclass(frozen=True)
class FailureReport:
    workflow: str
    check_kind: str
    status: str
    step_outcomes: dict[str, str]
    junit_tests: int
    junit_failures: int
    junit_errors: int
    junit_skipped: int
    failed_tests: list[FailedTestSummary]
    failed_tests_truncated: bool
    lint_errors: int
    lint_warnings: int
    lint_issues: list[LintIssueSummary]
    lint_issues_truncated: bool


def sanitize_token(value: str | None, fallback: str = "redacted", max_len: int = MAX_TOKEN_LEN) -> str:
    """識別子などの文字列を許可文字のみに制限し、機密らしい文字列を伏せる。"""
    if not value:
        return fallback
    cleaned = value.strip()
    if not cleaned or len(cleaned) > max_len or SECRET_LIKE_RE.search(cleaned):
        return fallback
    if not SAFE_NAME_RE.match(cleaned):
        # 日本語テスト名などが含まれる場合は安全なラベルに縮退させ、本文や記号列は残さない。
        return "non-ascii-or-special-name"
    return cleaned


def sanitize_relative_path(raw_path: str | None, repo_root: Path) -> str:
    """絶対パスや親ディレクトリ参照を除去し、リポジトリ相対パスのみ返す。"""
    if not raw_path:
        return "unknown"
    normalized = raw_path.strip().replace("\\", "/")
    root_posix = repo_root.resolve().as_posix().rstrip("/")
    if normalized.startswith(root_posix + "/"):
        normalized = normalized[len(root_posix) + 1 :]
    elif ":" in normalized or normalized.startswith("/") or normalized.startswith("~"):
        # 個人環境などの絶対パスはそのまま出さず、app/ 以降の相対部分だけを残す。
        marker = "/app/"
        if marker in normalized:
            normalized = "app/" + normalized.split(marker, 1)[1]
        elif "/gradle/" in normalized:
            normalized = "gradle/" + normalized.split("/gradle/", 1)[1]
        else:
            return "external-or-redacted-path"
    while normalized.startswith("./"):
        normalized = normalized[2:]
    if ".." in Path(normalized).parts or SECRET_LIKE_RE.search(normalized):
        return "redacted-path"
    if not SAFE_REL_PATH_RE.match(normalized):
        return "redacted-path"
    return normalized


def sanitize_status(value: str | None) -> str:
    if not value:
        return "unknown"
    lowered = value.strip().lower()
    return lowered if SAFE_STATUS_RE.match(lowered) else "unknown"


def _safe_int(value: str | None) -> int:
    try:
        return max(0, int(value or "0"))
    except ValueError:
        return 0


def _is_within_dir(target: Path, base: Path) -> bool:
    try:
        target.resolve().relative_to(base.resolve())
        return True
    except ValueError:
        return False


def collect_junit_summary(
    junit_dir: Path,
) -> tuple[int, int, int, int, list[FailedTestSummary], bool]:
    if not junit_dir.is_dir():
        return 0, 0, 0, 0, [], False
    total = failures = errors = skipped = 0
    failed_items: list[FailedTestSummary] = []
    truncated = False

    for xml_path in sorted(junit_dir.glob("TEST-*.xml")):
        if xml_path.is_symlink() or not _is_within_dir(xml_path, junit_dir):
            continue
        try:
            root = ElementTree.fromstring(xml_path.read_text(encoding="utf-8", errors="replace"))
        except ElementTree.ParseError:
            continue
        total += _safe_int(root.attrib.get("tests"))
        failures += _safe_int(root.attrib.get("failures"))
        errors += _safe_int(root.attrib.get("errors"))
        skipped += _safe_int(root.attrib.get("skipped"))

        for case in root.findall("testcase"):
            kind: str | None = None
            if case.find("failure") is not None:
                kind = "failure"
            elif case.find("error") is not None:
                kind = "error"
            if kind is None:
                continue
            if len(failed_items) >= MAX_FAILED_TESTS:
                truncated = True
                continue
            failed_items.append(
                FailedTestSummary(
                    class_name=sanitize_token(case.attrib.get("classname"), fallback="unknown-class"),
                    test_name=sanitize_token(case.attrib.get("name"), fallback="unknown-test"),
                    kind=kind,
                )
            )
    return total, failures, errors, skipped, failed_items, truncated


def collect_lint_summary(
    lint_xml: Path,
    repo_root: Path,
) -> tuple[int, int, list[LintIssueSummary], bool]:
    if not lint_xml.is_file() or lint_xml.is_symlink():
        return 0, 0, [], False
    try:
        root = ElementTree.fromstring(lint_xml.read_text(encoding="utf-8", errors="replace"))
    except ElementTree.ParseError:
        return 0, 0, [], False

    error_count = 0
    warning_count = 0
    items: list[LintIssueSummary] = []
    truncated = False

    for issue in root.findall("issue"):
        severity = sanitize_status(issue.attrib.get("severity"))
        if severity in {"error", "fatal"}:
            error_count += 1
        elif severity == "warning":
            warning_count += 1
        else:
            continue
        if len(items) >= MAX_LINT_ISSUES:
            truncated = True
            continue
        raw_id = (issue.attrib.get("id") or "").strip()
        issue_id = raw_id if SAFE_ID_RE.match(raw_id) and not SECRET_LIKE_RE.search(raw_id) else "redacted-id"
        loc = issue.find("location")
        rel_file = sanitize_relative_path(loc.attrib.get("file") if loc is not None else None, repo_root)
        line_num: int | None = None
        if loc is not None and loc.attrib.get("line", "").isdigit():
            line_num = int(loc.attrib["line"])
        items.append(
            LintIssueSummary(issue_id=issue_id, severity=severity, file=rel_file, line=line_num)
        )
    return error_count, warning_count, items, truncated


def build_report(
    workflow: str,
    check_kind: str,
    status: str,
    step_outcomes: dict[str, str],
    repo_root: Path,
    junit_dir: Path | None,
    lint_xml: Path | None,
) -> FailureReport:
    safe_outcomes = {
        sanitize_token(k, fallback="step", max_len=64): sanitize_status(v)
        for k, v in sorted(step_outcomes.items())
    }
    if junit_dir is not None:
        j_total, j_fail, j_err, j_skip, failed_tests, f_trunc = collect_junit_summary(junit_dir)
    else:
        j_total = j_fail = j_err = j_skip = 0
        failed_tests, f_trunc = [], False

    if lint_xml is not None:
        l_err, l_warn, lint_issues, l_trunc = collect_lint_summary(lint_xml, repo_root)
    else:
        l_err = l_warn = 0
        lint_issues, l_trunc = [], False

    return FailureReport(
        workflow=sanitize_token(workflow, fallback="workflow", max_len=80),
        check_kind=sanitize_token(check_kind, fallback="ci", max_len=64),
        status=sanitize_status(status),
        step_outcomes=safe_outcomes,
        junit_tests=j_total,
        junit_failures=j_fail,
        junit_errors=j_err,
        junit_skipped=j_skip,
        failed_tests=failed_tests,
        failed_tests_truncated=f_trunc,
        lint_errors=l_err,
        lint_warnings=l_warn,
        lint_issues=lint_issues,
        lint_issues_truncated=l_trunc,
    )


def render_markdown(report: FailureReport) -> str:
    lines = [
        "# CI 失敗要約レポート",
        "",
        f"- ワークフロー: `{report.workflow}`",
        f"- 検査種別: `{report.check_kind}`",
        f"- 結果: `{report.status}`",
        "",
        "## ステップ結果",
        "",
    ]
    if report.step_outcomes:
        for name, outcome in report.step_outcomes.items():
            lines.append(f"- `{name}`: `{outcome}`")
    else:
        lines.append("- 記録なし")

    lines.extend(
        [
            "",
            "## 単体テスト要約",
            "",
            f"- 合計: {report.junit_tests} / 失敗: {report.junit_failures} / エラー: {report.junit_errors} / スキップ: {report.junit_skipped}",
        ]
    )
    if report.failed_tests:
        lines.append("")
        for item in report.failed_tests:
            lines.append(f"- [{item.kind}] `{item.class_name}` :: `{item.test_name}`")
        if report.failed_tests_truncated:
            lines.append(f"- （上限 {MAX_FAILED_TESTS} 件により省略あり）")

    lines.extend(
        [
            "",
            "## Lint 要約",
            "",
            f"- エラー: {report.lint_errors} / 警告: {report.lint_warnings}",
        ]
    )
    if report.lint_issues:
        lines.append("")
        for issue in report.lint_issues:
            pos = f":{issue.line}" if issue.line is not None else ""
            lines.append(f"- [{issue.severity}] `{issue.issue_id}` `{issue.file}{pos}`")
        if report.lint_issues_truncated:
            lines.append(f"- （上限 {MAX_LINT_ISSUES} 件により省略あり）")

    lines.append("")
    lines.append("生ログ・例外本文・絶対パス・認証情報・APK・対応表は含めていません。")
    return "\n".join(lines) + "\n"


def parse_outcomes(raw_pairs: list[str]) -> dict[str, str]:
    outcomes: dict[str, str] = {}
    for pair in raw_pairs:
        if "=" not in pair:
            continue
        k, v = pair.split("=", 1)
        outcomes[k.strip()] = v.strip()
    return outcomes


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="CI 失敗要約レポート生成")
    parser.add_argument("--workflow", required=True)
    parser.add_argument("--check-kind", default="ci")
    parser.add_argument("--status", default="failure")
    parser.add_argument("--repo-root", type=Path, default=Path("."))
    parser.add_argument("--junit-dir", type=Path, default=None)
    parser.add_argument("--lint-xml", type=Path, default=None)
    parser.add_argument("--outcome", action="append", default=[])
    parser.add_argument("--output-dir", type=Path, required=True)
    args = parser.parse_args(argv)

    report = build_report(
        workflow=args.workflow,
        check_kind=args.check_kind,
        status=args.status,
        step_outcomes=parse_outcomes(args.outcome),
        repo_root=args.repo_root,
        junit_dir=args.junit_dir,
        lint_xml=args.lint_xml,
    )
    args.output_dir.mkdir(parents=True, exist_ok=True)
    (args.output_dir / "summary.json").write_text(
        json.dumps(asdict(report), ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    (args.output_dir / "summary.md").write_text(render_markdown(report), encoding="utf-8")
    return 0


if __name__ == "__main__":
    sys.exit(main())
