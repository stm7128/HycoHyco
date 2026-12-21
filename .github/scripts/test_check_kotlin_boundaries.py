"""check_kotlin_boundaries.py の正常系・異常系・境界値テスト。"""

from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parent))
import check_kotlin_boundaries as checker  # noqa: E402

MAIN_BASE = "app/src/main/java/com/github/stm7128/hycohyco"


class KotlinBoundariesTest(unittest.TestCase):
    def test_count_lines_handles_lf_crlf_trailing_newline_empty_and_japanese(self) -> None:
        self.assertEqual(0, checker.count_lines(""))
        self.assertEqual(1, checker.count_lines("単一行"))
        self.assertEqual(1, checker.count_lines("単一行\n"))
        self.assertEqual(2, checker.count_lines("1行目\n2行目"))
        self.assertEqual(2, checker.count_lines("1行目\n2行目\n"))
        self.assertEqual(2, checker.count_lines("1行目\r\n2行目\r\n"))
        self.assertEqual(3, checker.count_lines("1行目\r\n\r\n// コメント\r\n"))

    def test_300_lines_passes_and_301_fails_including_tests(self) -> None:
        lines_300 = "\n".join(f"// 日本語コメント {i}" for i in range(300))
        lines_301 = lines_300 + "\n// 超過"

        self.assertEqual([], checker.inspect_kotlin_source("app/src/test/java/SampleTest.kt", lines_300))
        self.assertEqual([], checker.inspect_kotlin_source("app/src/test/java/SampleTest.kt", lines_300 + "\n"))
        self.assertEqual([], checker.inspect_kotlin_source("app/src/androidTest/java/SampleAndroidTest.kt", lines_300.replace("\n", "\r\n") + "\r\n"))

        violations = checker.inspect_kotlin_source("app/src/test/java/SampleTest.kt", lines_301)
        self.assertEqual(1, len(violations))
        self.assertEqual("LINE_LIMIT_EXCEEDED", violations[0].rule)

    def test_baseline_blocks_regression_only(self) -> None:
        path = "app/src/debug/java/Legacy.kt"
        baseline = {path: (305, "既存例外テスト")}
        self.assertEqual([], checker.inspect_kotlin_source(path, "\n".join(["val x = 1"] * 305), baseline))
        regressed = checker.inspect_kotlin_source(path, "\n".join(["val x = 1"] * 306), baseline)
        self.assertEqual(["LINE_LIMIT_REGRESSED"], [v.rule for v in regressed])

    def test_detects_layer_violations_for_imports_aliases_wildcards_and_fqn(self) -> None:
        data_bad = """
        package com.github.stm7128.hycohyco.data.repo
        import com.github.stm7128.hycohyco.ui.home.HomeScreen as AliasHome
        import androidx.compose.runtime.*
        fun x() = com.github.stm7128.hycohyco.ui.player.PlayerState()
        """.strip()
        data_rules = [v.rule for v in checker.inspect_kotlin_source(f"{MAIN_BASE}/data/repo/Bad.kt", data_bad)]
        self.assertEqual(["DATA_TO_UI", "DATA_TO_COMPOSE", "DATA_TO_UI"], data_rules)

        domain_bad = """
        package com.github.stm7128.hycohyco.domain.usecase
        import com.github.stm7128.hycohyco.data.api.NicoApi
        import com.github.stm7128.hycohyco.ui.main.*
        import android.content.Context
        fun y() = androidx.core.os.bundleOf()
        """.strip()
        domain_rules = [v.rule for v in checker.inspect_kotlin_source(f"{MAIN_BASE}/domain/usecase/Bad.kt", domain_bad)]
        self.assertEqual(["DOMAIN_TO_DATA", "DOMAIN_TO_UI", "DOMAIN_TO_ANDROID", "DOMAIN_TO_ANDROID"], domain_rules)

        ds_bad = """
        package com.github.stm7128.hycohyco.ui.designsystem.components
        import com.github.stm7128.hycohyco.ui.home.HomeCard
        fun z() = com.github.stm7128.hycohyco.ui.settings.SettingsRow()
        """.strip()
        ds_rules = [v.rule for v in checker.inspect_kotlin_source(f"{MAIN_BASE}/ui/designsystem/components/Bad.kt", ds_bad)]
        self.assertEqual(["DESIGNSYSTEM_TO_FEATURE_UI", "DESIGNSYSTEM_TO_FEATURE_UI"], ds_rules)

    def test_ignores_comments_strings_package_and_partial_names(self) -> None:
        safe_data = '''
        package com.github.stm7128.hycohyco.data.uihelper
        // import com.github.stm7128.hycohyco.ui.home.HomeScreen
        /* outer /* com.github.stm7128.hycohyco.ui.player.PlayerViewModel */ androidx.compose.ui.Modifier */
        val msg = "com.github.stm7128.hycohyco.ui.home.HomeScreen"
        val raw = """
            import androidx.compose.material3.Text
        """
        fun ok() = com.github.stm7128.hycohyco.data.uihelper.Helper()
        '''.strip()
        self.assertEqual([], checker.inspect_kotlin_source(f"{MAIN_BASE}/data/uihelper/Safe.kt", safe_data))

        safe_domain = """
        package com.github.stm7128.hycohyco.domain.model
        import com.github.stm7128.hycohyco.domain.repository.VideoRepository
        fun ok() = com.github.stm7128.hycohyco.domain.util.NicoUrlParser
        """.strip()
        self.assertEqual([], checker.inspect_kotlin_source(f"{MAIN_BASE}/domain/model/Safe.kt", safe_domain))

        safe_ds = """
        package com.github.stm7128.hycohyco.ui.designsystem.components
        import com.github.stm7128.hycohyco.ui.designsystem.theme.HycoTheme
        """.strip()
        self.assertEqual([], checker.inspect_kotlin_source(f"{MAIN_BASE}/ui/designsystem/components/Safe.kt", safe_ds))

    def test_tracks_only_git_tracked_app_src_files(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            subprocess.run(["git", "init", "-q"], cwd=root, check=True)
            tracked = root / "app/src/main/java/Tracked.kt"
            tracked.parent.mkdir(parents=True, exist_ok=True)
            tracked.write_text("class Tracked\n", encoding="utf-8")
            subprocess.run(["git", "add", "app/src/main/java/Tracked.kt"], cwd=root, check=True)

            untracked = root / "app/build/generated/Gen.kt"
            untracked.parent.mkdir(parents=True, exist_ok=True)
            untracked.write_text("\n".join(["val x = 1"] * 400), encoding="utf-8")

            untracked_src = root / "app/src/test/java/Untracked.kt"
            untracked_src.parent.mkdir(parents=True, exist_ok=True)
            untracked_src.write_text("\n".join(["val x = 1"] * 400), encoding="utf-8")

            files = checker.tracked_kotlin_files(root)
            self.assertEqual(["app/src/main/java/Tracked.kt"], files)

    def test_windows_backslash_path_normalized(self) -> None:
        source = f"package com.github.stm7128.hycohyco.data.repo\nimport com.github.stm7128.hycohyco.ui.home.Home\n"
        path = r"app\src\main\java\com\github\stm7128\hycohyco\data\repo\Win.kt"
        violations = checker.inspect_kotlin_source(path, source)
        self.assertEqual(1, len(violations))
        self.assertEqual(path.replace("\\", "/"), violations[0].file_path)


if __name__ == "__main__":
    unittest.main()
