#!/usr/bin/env python3
"""CI 失敗要約レポート向けに JUnit XML と Lint XML から安全メタデータのみを集計する。"""

from __future__ import annotations

from dataclasses import dataclass
from pathlib import Path
from xml.etree import ElementTree

from ci_report_sanitizer import (
    sanitize_issue_id,
    sanitize_relative_path,
    sanitize_status,
    sanitize_test_name,
    sanitize_token,
)

MAX_FAILED_TESTS = 50
MAX_LINT_ISSUES = 50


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
                    class_name=sanitize_test_name(
                        case.attrib.get("classname"),
                        fallback_prefix="redacted-class",
                        empty_fallback="unknown-class",
                    ),
                    test_name=sanitize_test_name(
                        case.attrib.get("name"),
                        fallback_prefix="redacted-test",
                        empty_fallback="unknown-test",
                    ),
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
        issue_id = sanitize_issue_id(issue.attrib.get("id"))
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
