"""summarize_coverage.py の集計・除外ルール単体テスト。"""

from pathlib import Path
import sys
import tempfile
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parent))
import summarize_coverage as sc  # noqa: E402


class SummarizeCoverageTest(unittest.TestCase):
    def test_excludes_generated_classes_and_aggregates_areas(self) -> None:
        xml = """
        <report name="app">
          <package name="com/github/stm7128/hycohyco">
            <class name="com/github/stm7128/hycohyco/BuildConfig">
              <counter type="LINE" missed="5" covered="0"/>
            </class>
            <class name="com/github/stm7128/hycohyco/HycoHycoApp">
              <counter type="LINE" missed="5" covered="5"/>
            </class>
          </package>
          <package name="com/github/stm7128/hycohyco/domain/model">
            <class name="com/github/stm7128/hycohyco/domain/model/Item">
              <counter type="LINE" missed="2" covered="8"/>
            </class>
            <class name="com/github/stm7128/hycohyco/domain/model/Item$$serializer">
              <counter type="LINE" missed="50" covered="0"/>
            </class>
          </package>
          <package name="com/github/stm7128/hycohyco/ui/player">
            <class name="com/github/stm7128/hycohyco/ui/player/ComposableSingletons$PlayerKt">
              <counter type="LINE" missed="100" covered="0"/>
            </class>
            <class name="com/github/stm7128/hycohyco/ui/player/PlayerViewModel">
              <counter type="LINE" missed="10" covered="10"/>
            </class>
          </package>
        </report>
        """.strip()
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "report.xml"
            path.write_text(xml, encoding="utf-8")
            total, areas, _ = sc.summarize(path)

        self.assertEqual(23, total.covered_lines)
        self.assertEqual(40, total.total_lines)
        self.assertEqual(57.5, total.line_rate_percent)
        area_map = {a.name: (a.covered_lines, a.total_lines) for a in areas}
        self.assertEqual({"(root)": (5, 10), "domain": (8, 10), "ui/player": (10, 20)}, area_map)


if __name__ == "__main__":
    unittest.main()
