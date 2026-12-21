"""summarize_coverage.py の JaCoCo 標準ソースファイル集計・異常系単体テスト（R04）。"""

from __future__ import annotations

import json
from pathlib import Path
import sys
import tempfile
import unittest
from xml.etree import ElementTree

sys.path.insert(0, str(Path(__file__).resolve().parent))
import summarize_coverage as sc  # noqa: E402


class SummarizeCoverageTest(unittest.TestCase):
    def _write(self, tmp: str, content: str) -> Path:
        path = Path(tmp) / "report.xml"
        path.write_text(content.strip(), encoding="utf-8")
        return path

    def test_uses_sourcefile_counters_to_avoid_class_double_counting_and_keeps_companion(self) -> None:
        xml = """
        <report name="app">
          <package name="com/github/stm7128/hycohyco/domain/model">
            <class name="com/github/stm7128/hycohyco/domain/model/Item" sourcefilename="Item.kt">
              <counter type="LINE" missed="2" covered="8"/>
            </class>
            <class name="com/github/stm7128/hycohyco/domain/model/Item$Companion" sourcefilename="Item.kt">
              <counter type="LINE" missed="1" covered="5"/>
            </class>
            <class name="com/github/stm7128/hycohyco/domain/model/Item$$inlined$map" sourcefilename="Item.kt">
              <counter type="LINE" missed="2" covered="8"/>
            </class>
            <sourcefile name="Item.kt">
              <counter type="LINE" missed="3" covered="10"/>
            </sourcefile>
            <counter type="LINE" missed="3" covered="10"/>
          </package>
          <package name="com/github/stm7128/hycohyco/ui/player">
            <class name="com/github/stm7128/hycohyco/ui/player/ComposableSingletons$PlayerKt" sourcefilename="Player.kt">
              <counter type="LINE" missed="4" covered="0"/>
            </class>
            <class name="com/github/stm7128/hycohyco/ui/player/PlayerViewModel" sourcefilename="Player.kt">
              <counter type="LINE" missed="6" covered="10"/>
            </class>
            <sourcefile name="Player.kt">
              <counter type="LINE" missed="10" covered="10"/>
            </sourcefile>
            <counter type="LINE" missed="10" covered="10"/>
          </package>
          <counter type="LINE" missed="13" covered="20"/>
        </report>
        """
        with tempfile.TemporaryDirectory() as tmp:
            report = sc.summarize_report(self._write(tmp, xml))

        # class 合算 (31/46) ではなく sourcefile/report 標準値 (20/33) と完全一致する
        self.assertEqual(20, report.total.covered_lines)
        self.assertEqual(13, report.total.missed_lines)
        self.assertEqual(33, report.total.total_lines)
        self.assertEqual(60.6, report.total.line_rate_percent)
        self.assertIsNotNone(report.jacoco_report_total)
        assert report.jacoco_report_total is not None
        self.assertEqual(report.total.covered_lines, report.jacoco_report_total.covered_lines)
        self.assertEqual(report.total.total_lines, report.jacoco_report_total.total_lines)

        area_map = {a.name: (a.covered_lines, a.missed_lines, a.total_lines) for a in report.areas}
        self.assertEqual({"domain": (10, 3, 13), "ui/player": (10, 10, 20)}, area_map)
        pkg_map = {p.name: (p.covered_lines, p.total_lines) for p in report.packages}
        self.assertEqual(
            {
                "com.github.stm7128.hycohyco.domain.model": (10, 13),
                "com.github.stm7128.hycohyco.ui.player": (10, 20),
            },
            pkg_map,
        )

    def test_handles_same_filename_in_different_packages_and_partial_lines(self) -> None:
        xml = """
        <report name="app">
          <package name="com/github/stm7128/hycohyco/data">
            <sourcefile name="Util.kt">
              <line nr="1" mi="0" ci="3" mb="0" cb="0"/>
              <line nr="2" mi="1" ci="1" mb="0" cb="0"/>
              <line nr="3" mi="2" ci="0" mb="0" cb="0"/>
            </sourcefile>
          </package>
          <package name="com/github/stm7128/hycohyco/util">
            <sourcefile name="Util.kt">
              <line nr="1" mi="0" ci="2" mb="0" cb="0"/>
              <line nr="2" mi="3" ci="0" mb="0" cb="0"/>
            </sourcefile>
          </package>
          <counter type="LINE" missed="2" covered="3"/>
        </report>
        """
        with tempfile.TemporaryDirectory() as tmp:
            report = sc.summarize_report(self._write(tmp, xml))

        # 部分カバー行 (mi=1, ci=1) は JaCoCo 標準仕様に従い covered として計上
        self.assertEqual(3, report.total.covered_lines)
        self.assertEqual(2, report.total.missed_lines)
        self.assertEqual(5, report.total.total_lines)
        area_map = {a.name: (a.covered_lines, a.total_lines) for a in report.areas}
        self.assertEqual({"data": (2, 3), "util": (1, 2)}, area_map)

    def test_falls_back_to_package_counter_when_sourcefile_absent(self) -> None:
        xml = """
        <report name="app">
          <package name="com/github/stm7128/hycohyco">
            <counter type="LINE" missed="4" covered="6"/>
          </package>
          <counter type="LINE" missed="4" covered="6"/>
        </report>
        """
        with tempfile.TemporaryDirectory() as tmp:
            total, areas, _ = sc.summarize(self._write(tmp, xml))

        self.assertEqual(6, total.covered_lines)
        self.assertEqual(4, total.missed_lines)
        self.assertEqual(10, total.total_lines)
        self.assertEqual("(root)", areas[0].name)

    def test_missing_line_counter_and_zero_line_report_fail_cli(self) -> None:
        zero_xml = """
        <report name="app">
          <package name="com/github/stm7128/hycohyco/domain">
            <sourcefile name="Empty.kt"/>
          </package>
        </report>
        """
        with tempfile.TemporaryDirectory() as tmp:
            path = self._write(tmp, zero_xml)
            self.assertEqual(1, sc.main(["--xml", str(path)]))

    def test_malformed_xml_raises_and_fails_cli(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            path = self._write(tmp, "<report><broken>")
            with self.assertRaises(ElementTree.ParseError):
                sc.summarize_report(path)
            self.assertEqual(1, sc.main(["--xml", str(path)]))

    def test_json_output_includes_jacoco_root_and_no_exclusions(self) -> None:
        xml = """
        <report name="app">
          <package name="com/github/stm7128/hycohyco/player">
            <sourcefile name="Bridge.kt">
              <counter type="LINE" missed="2" covered="8"/>
            </sourcefile>
            <counter type="LINE" missed="2" covered="8"/>
          </package>
          <counter type="LINE" missed="2" covered="8"/>
        </report>
        """
        with tempfile.TemporaryDirectory() as tmp:
            xml_path = self._write(tmp, xml)
            json_path = Path(tmp) / "summary.json"
            self.assertEqual(0, sc.main(["--xml", str(xml_path), "--json-out", str(json_path)]))
            payload = json.loads(json_path.read_text(encoding="utf-8"))

        self.assertEqual("jacoco-sourcefile-line", payload["aggregation_unit"])
        self.assertEqual([], payload["exclusions"])
        self.assertEqual(8, payload["total"]["covered_lines"])
        self.assertEqual(2, payload["total"]["missed_lines"])
        self.assertEqual(10, payload["jacoco_report_total"]["total_lines"])


if __name__ == "__main__":
    unittest.main()
