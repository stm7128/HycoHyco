#!/usr/bin/env python3
"""JaCoCo XML レポートからパッケージ別・主要領域別の安全な行カバレッジ要約を出力する。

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
    total_lines: int
    line_rate_percent: float


def _line_counts(element: ElementTree.Element) -> tuple[int, int]:
    for counter in element.findall("counter"):
        if counter.attrib.get("type") == "LINE":
            covered = int(counter.attrib.get("covered", "0"))
            missed = int(counter.attrib.get("missed", "0"))
            return covered, covered + missed
    return 0, 0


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


def _should_exclude_class(class_name: str) -> bool:
    simple = class_name.rsplit("/", 1)[-1]
    if simple == "R" or simple.startswith("R$"):
        return True
    if simple == "BuildConfig":
        return True
    if simple.startswith("ComposableSingletons$"):
        return True
    if simple.endswith("$$serializer") or simple.endswith("$Companion"):
        return True
    return False


def summarize(xml_path: Path) -> tuple[CoverageBucket, list[CoverageBucket], list[CoverageBucket]]:
    root = ElementTree.fromstring(xml_path.read_text(encoding="utf-8"))
    areas: dict[str, list[int]] = {}
    packages: dict[str, list[int]] = {}
    total_cov = 0
    total_lines = 0

    for pkg in root.findall("package"):
        pkg_name = pkg.attrib.get("name", "").replace("/", ".")
        pkg_cov = 0
        pkg_tot = 0
        for cls in pkg.findall("class"):
            cls_name = cls.attrib.get("name", "")
            if _should_exclude_class(cls_name):
                continue
            cov, tot = _line_counts(cls)
            if tot == 0:
                continue
            pkg_cov += cov
            pkg_tot += tot
        if pkg_tot == 0:
            continue
        total_cov += pkg_cov
        total_lines += pkg_tot
        cur_p = packages.setdefault(pkg_name, [0, 0])
        cur_p[0] += pkg_cov
        cur_p[1] += pkg_tot
        area = _area_name(pkg_name)
        cur_a = areas.setdefault(area, [0, 0])
        cur_a[0] += pkg_cov
        cur_a[1] += pkg_tot

    def to_bucket(name: str, cov: int, tot: int) -> CoverageBucket:
        pct = round((cov * 100.0 / tot), 1) if tot else 0.0
        return CoverageBucket(name=name, covered_lines=cov, total_lines=tot, line_rate_percent=pct)

    total_bucket = to_bucket("TOTAL", total_cov, total_lines)
    area_buckets = [to_bucket(k, v[0], v[1]) for k, v in sorted(areas.items())]
    pkg_buckets = [to_bucket(k, v[0], v[1]) for k, v in sorted(packages.items())]
    return total_bucket, area_buckets, pkg_buckets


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

    total, areas, packages = summarize(args.xml)
    if total.total_lines == 0:
        print("ERROR: カバレッジ XML に計測行がありません", file=sys.stderr)
        return 1

    print(f"TOTAL: {total.covered_lines}/{total.total_lines} lines ({total.line_rate_percent:.1f}%)")
    print("Areas:")
    for bucket in areas:
        print(f"  {bucket.name:22s}: {bucket.covered_lines:5d}/{bucket.total_lines:5d} ({bucket.line_rate_percent:5.1f}%)")

    if args.json_out is not None:
        args.json_out.parent.mkdir(parents=True, exist_ok=True)
        payload = {
            "total": asdict(total),
            "areas": [asdict(b) for b in areas],
            "packages": [asdict(b) for b in packages],
        }
        args.json_out.write_text(json.dumps(payload, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    return 0


if __name__ == "__main__":
    sys.exit(main())
