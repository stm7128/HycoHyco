#!/usr/bin/env python3
"""JaCoCo XML レポートからパッケージ別・主要領域別の正確な行カバレッジ要約を出力する。

集計基準は JaCoCo 標準のソースファイル単位（`<sourcefile>` の `LINE` カウンター、
欠落時は `<line>` 要素または `<package>` の `LINE` カウンター）を採用し、
Kotlin の複数クラス生成による重複計上および `$Companion` 等の手書き処理除外を防ぐ。
ソース本文を含む HTML レポート全体ではなく、集計件数と割合のみを出力する。
"""

from __future__ import annotations

import argparse
from dataclasses import asdict, dataclass
import json
from pathlib import Path
import sys
from xml.etree import ElementTree

BASE_PREFIX = "com.github.stm7128.hycohyco."
ROOT_PKG = "com.github.stm7128.hycohyco"


@dataclass(frozen=True)
class CoverageBucket:
    name: str
    covered_lines: int
    missed_lines: int
    total_lines: int
    line_rate_percent: float


@dataclass(frozen=True)
class CoverageReport:
    total: CoverageBucket
    jacoco_report_total: CoverageBucket | None
    areas: list[CoverageBucket]
    packages: list[CoverageBucket]
    aggregation_unit: str = "jacoco-sourcefile-line"


def _to_bucket(name: str, covered: int, missed: int) -> CoverageBucket:
    total = covered + missed
    rate = round((covered * 100.0 / total), 1) if total > 0 else 0.0
    return CoverageBucket(
        name=name,
        covered_lines=covered,
        missed_lines=missed,
        total_lines=total,
        line_rate_percent=rate,
    )


def _line_counter(element: ElementTree.Element) -> tuple[int, int] | None:
    """要素直下の `<counter type="LINE">` から `(covered, missed)` を返す。"""
    for counter in element.findall("counter"):
        if counter.attrib.get("type") == "LINE":
            covered = max(0, int(counter.attrib.get("covered", "0")))
            missed = max(0, int(counter.attrib.get("missed", "0")))
            return covered, missed
    return None


def _sourcefile_line_counts(sourcefile: ElementTree.Element) -> tuple[int, int]:
    """`<sourcefile>` の `LINE` カウンター、無ければ `<line>` 要素から集計する。"""
    counter = _line_counter(sourcefile)
    if counter is not None:
        return counter
    covered = 0
    missed = 0
    for line in sourcefile.findall("line"):
        ci = int(line.attrib.get("ci", "0"))
        mi = int(line.attrib.get("mi", "0"))
        if ci > 0:
            covered += 1
        elif mi > 0:
            missed += 1
    return covered, missed


def _package_line_counts(pkg: ElementTree.Element) -> tuple[int, int]:
    """パッケージ内の重複ない行数を返す（`sourcefile` 優先、無ければ `package` カウンター）。"""
    sourcefiles = pkg.findall("sourcefile")
    if sourcefiles:
        pkg_cov = 0
        pkg_mis = 0
        for sf in sourcefiles:
            cov, mis = _sourcefile_line_counts(sf)
            pkg_cov += cov
            pkg_mis += mis
        return pkg_cov, pkg_mis
    counter = _line_counter(pkg)
    return counter if counter is not None else (0, 0)


def _area_name(pkg_name: str) -> str:
    if pkg_name == ROOT_PKG:
        return "(root)"
    if not pkg_name.startswith(BASE_PREFIX):
        return "other"
    short = pkg_name[len(BASE_PREFIX) :]
    parts = short.split(".")
    if parts[0] == "ui" and len(parts) >= 2:
        return f"ui/{parts[1]}"
    return parts[0]


def summarize_report(xml_path: Path) -> CoverageReport:
    """JaCoCo XML を解析し、標準行カバレッジの全体・領域別・パッケージ別集計を返す。"""
    root = ElementTree.fromstring(xml_path.read_text(encoding="utf-8"))
    if root.tag != "report":
        raise ElementTree.ParseError(f"ルート要素が report ではありません: {root.tag}")

    areas: dict[str, list[int]] = {}
    packages: dict[str, list[int]] = {}
    total_cov = 0
    total_mis = 0

    for pkg in root.findall("package"):
        pkg_name = pkg.attrib.get("name", "").replace("/", ".")
        pkg_cov, pkg_mis = _package_line_counts(pkg)
        if pkg_cov + pkg_mis == 0:
            continue
        total_cov += pkg_cov
        total_mis += pkg_mis
        cur_p = packages.setdefault(pkg_name, [0, 0])
        cur_p[0] += pkg_cov
        cur_p[1] += pkg_mis
        area = _area_name(pkg_name)
        cur_a = areas.setdefault(area, [0, 0])
        cur_a[0] += pkg_cov
        cur_a[1] += pkg_mis

    report_counter = _line_counter(root)
    report_bucket = (
        _to_bucket("JACOCO_REPORT", report_counter[0], report_counter[1])
        if report_counter is not None
        else None
    )
    return CoverageReport(
        total=_to_bucket("TOTAL", total_cov, total_mis),
        jacoco_report_total=report_bucket,
        areas=[_to_bucket(k, v[0], v[1]) for k, v in sorted(areas.items())],
        packages=[_to_bucket(k, v[0], v[1]) for k, v in sorted(packages.items())],
    )


def summarize(xml_path: Path) -> tuple[CoverageBucket, list[CoverageBucket], list[CoverageBucket]]:
    report = summarize_report(xml_path)
    return report.total, report.areas, report.packages


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="JaCoCo XML 行カバレッジ要約")
    parser.add_argument(
        "--xml",
        type=Path,
        default=Path("app/build/reports/coverage/test/debug/report.xml"),
        help="JaCoCo XML パス",
    )
    parser.add_argument("--json-out", type=Path, default=None, help="JSON 要約出力先（任意）")
    args = parser.parse_args(argv)

    if not args.xml.is_file():
        print(f"ERROR: カバレッジ XML が見つかりません: {args.xml}", file=sys.stderr)
        return 1

    try:
        report = summarize_report(args.xml)
    except (ElementTree.ParseError, ValueError, OSError) as exc:
        print(f"ERROR: カバレッジ XML の解析に失敗しました: {type(exc).__name__}", file=sys.stderr)
        return 1

    total = report.total
    if total.total_lines == 0:
        print("ERROR: カバレッジ XML に計測行がありません", file=sys.stderr)
        return 1

    print(
        f"TOTAL: {total.covered_lines}/{total.total_lines} lines "
        f"(missed {total.missed_lines}, {total.line_rate_percent:.1f}%)"
    )
    if report.jacoco_report_total is not None:
        jr = report.jacoco_report_total
        diff_cov = total.covered_lines - jr.covered_lines
        diff_tot = total.total_lines - jr.total_lines
        print(
            f"JACOCO_REPORT: {jr.covered_lines}/{jr.total_lines} lines "
            f"(missed {jr.missed_lines}, {jr.line_rate_percent:.1f}%, "
            f"diff covered={diff_cov:+d}, total={diff_tot:+d})"
        )
    print(f"Aggregation: {report.aggregation_unit} (exclusions: none)")
    print("Areas:")
    for bucket in report.areas:
        print(
            f"  {bucket.name:22s}: {bucket.covered_lines:5d}/{bucket.total_lines:5d} "
            f"(missed {bucket.missed_lines:5d}, {bucket.line_rate_percent:5.1f}%)"
        )

    if args.json_out is not None:
        args.json_out.parent.mkdir(parents=True, exist_ok=True)
        payload = {
            "aggregation_unit": report.aggregation_unit,
            "exclusions": [],
            "total": asdict(report.total),
            "jacoco_report_total": asdict(report.jacoco_report_total) if report.jacoco_report_total else None,
            "areas": [asdict(b) for b in report.areas],
            "packages": [asdict(b) for b in report.packages],
        }
        args.json_out.write_text(json.dumps(payload, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    return 0


if __name__ == "__main__":
    sys.exit(main())
