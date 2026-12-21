#!/usr/bin/env python3
"""CI 失敗時に公開リポジトリ向けの安全な要約レポートを生成する。

生ログ、例外本文、標準出力・標準エラー、絶対パス、認証情報、署名鍵、APK、mapping.txt は
一切収集・出力しない。許可したメタデータのみを厳格に検証して保存する。
"""

from __future__ import annotations

import argparse
from dataclasses import asdict
import json
from pathlib import Path
import sys

# python3 -I 実行時でも同じ配置先の補助モジュールを読み込めるようにする。
_SCRIPT_DIR = str(Path(__file__).resolve().parent)
if _SCRIPT_DIR not in sys.path:
    sys.path.insert(0, _SCRIPT_DIR)

from ci_report_collector import (  # noqa: E402
    FailedTestSummary,
    FailureReport,
    LintIssueSummary,
    MAX_FAILED_TESTS,
    MAX_LINT_ISSUES,
    build_report,
    collect_junit_summary,
    collect_lint_summary,
)
from ci_report_sanitizer import (  # noqa: E402
    MAX_TEST_NAME_LEN,
    MAX_TOKEN_LEN,
    format_markdown_code,
    sanitize_relative_path,
    sanitize_status,
    sanitize_test_name,
    sanitize_token,
)

__all__ = [
    "FailedTestSummary",
    "FailureReport",
    "LintIssueSummary",
    "MAX_FAILED_TESTS",
    "MAX_LINT_ISSUES",
    "MAX_TEST_NAME_LEN",
    "MAX_TOKEN_LEN",
    "build_report",
    "collect_junit_summary",
    "collect_lint_summary",
    "main",
    "parse_outcomes",
    "render_markdown",
    "sanitize_relative_path",
    "sanitize_status",
    "sanitize_test_name",
    "sanitize_token",
]


def render_markdown(report: FailureReport) -> str:
    lines = [
        "# CI 失敗要約レポート",
        "",
        f"- ワークフロー: {format_markdown_code(report.workflow)}",
        f"- 検査種別: {format_markdown_code(report.check_kind)}",
        f"- 結果: {format_markdown_code(report.status)}",
        "",
        "## ステップ結果",
        "",
    ]
    if report.step_outcomes:
        for name, outcome in report.step_outcomes.items():
            lines.append(f"- {format_markdown_code(name)}: {format_markdown_code(outcome)}")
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
            lines.append(
                f"- [{format_markdown_code(item.kind)}] "
                f"{format_markdown_code(item.class_name)} :: {format_markdown_code(item.test_name)}"
            )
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
            lines.append(
                f"- [{format_markdown_code(issue.severity)}] "
                f"{format_markdown_code(issue.issue_id)} {format_markdown_code(f'{issue.file}{pos}')}"
            )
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
