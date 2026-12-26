"""check_designsystem_quarantine.py の単体テスト。"""

from pathlib import Path
import sys
import tempfile
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parent))
import check_designsystem_quarantine as checker  # noqa: E402

PKG_BASE = Path("app/src/main/java/com/github/stm7128/hycohyco")


class QuarantineCheckerTest(unittest.TestCase):
    def _write_kt(self, root: Path, rel: str, content: str) -> None:
        target = root / PKG_BASE / rel
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(content, encoding="utf-8")

    def test_ignores_comments_and_strings(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            self._write_kt(
                root,
                "ui/home/SafeScreen.kt",
                '''
                package com.github.stm7128.hycohyco.ui.home
                // import top.yukonga.miuix.kmp.basic.Button
                /* outer /* Color(0xFF0095FF) MaterialTheme.colorScheme */ ModalBottomSheet */
                val text = "import androidx.compose.material3.AlertDialog"
                val raw = """
                    Color(0xFF00C8FF)
                """
                '''.strip(),
            )
            self.assertEqual([], checker.run_checks(root, stage=1))

    def test_main_tab_not_false_positive_for_m3_tab(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            self._write_kt(
                root,
                "ui/main/MainTab.kt",
                """
                package com.github.stm7128.hycohyco.ui.main
                enum class MainTab { HOME, SHORTS, SEARCH }
                fun isTab(tab: MainTab) = tab == MainTab.HOME
                """.strip(),
            )
            self.assertEqual([], checker.run_checks(root, stage=1))

    def test_detects_m3_alias_and_wildcard_and_qualified_tab(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            self._write_kt(
                root,
                "ui/search/BadSearch.kt",
                """
                package com.github.stm7128.hycohyco.ui.search
                import androidx.compose.material3.Button as M3Button
                import androidx.compose.material3.*
                fun demo() {
                    androidx.compose.material3.Tab(selected = true, onClick = {}) {}
                }
                """.strip(),
            )
            violations = checker.run_checks(root, stage=1)
            rules = [v.rule for v in violations]
            self.assertEqual(
                ["STAGE1_BANNED_M3", "STAGE1_BANNED_M3_WILDCARD", "STAGE1_BANNED_M3"],
                rules,
            )

    def test_blocks_external_miuix_and_widget_ui_libs_in_stage0(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            self._write_kt(
                root,
                "ui/player/Leak.kt",
                """
                package com.github.stm7128.hycohyco.ui.player
                import top.yukonga.miuix.kmp.basic.Card
                """.strip(),
            )
            self._write_kt(
                root,
                "ui/widget/BadWidget.kt",
                """
                package com.github.stm7128.hycohyco.ui.widget
                import androidx.compose.material3.Text
                """.strip(),
            )
            violations = checker.run_checks(root, stage=0)
            self.assertEqual(
                {"NO_EXTERNAL_MIUIX", "NO_WIDGET_UI_LIB"},
                {v.rule for v in violations},
            )

    def test_reverse_dep_blocked_with_zero_exceptions_in_stage0_and_stage1(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            self._write_kt(
                root,
                "ui/designsystem/components/HycoAsyncImage.kt",
                """
                package com.github.stm7128.hycohyco.ui.designsystem.components
                import com.github.stm7128.hycohyco.data.api.HycoHttpClientProvider
                """.strip(),
            )
            self._write_kt(
                root,
                "ui/designsystem/components/HycoOverlayHost.kt",
                """
                package com.github.stm7128.hycohyco.ui.designsystem.components
                import com.github.stm7128.hycohyco.ui.player.PlayerSheetContent
                """.strip(),
            )
            stage0 = checker.run_checks(root, stage=0)
            self.assertEqual(2, len(stage0))

            stage1 = checker.run_checks(root, stage=1)
            self.assertEqual(2, len(stage1))

    def test_detects_color_scheme_and_hardcoded_blues_and_window_dialog(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            self._write_kt(
                root,
                "ui/player/BadColors.kt",
                """
                package com.github.stm7128.hycohyco.ui.player
                import androidx.compose.material3.MaterialTheme
                import androidx.compose.ui.window.Dialog
                val c1 = Color(0xFF0095FF)
                val c2 = Color(0xFF00C8FF)
                fun bg() = MaterialTheme.colorScheme.surface
                """.strip(),
            )
            violations = checker.run_checks(root, stage=1)
            rules = {v.rule for v in violations}
            self.assertEqual(
                {"STAGE1_BANNED_M3", "STAGE1_BANNED_HARDCODED_BLUE", "STAGE1_BANNED_COLOR_TOKEN"},
                rules,
            )

    def test_main_defaults_to_stage1_when_enabled(self) -> None:
        self.assertTrue(checker.ENABLE_STAGE_1_CONTAINER_BAN)
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            self._write_kt(
                root,
                "ui/home/Leak.kt",
                """
                package com.github.stm7128.hycohyco.ui.home
                import androidx.compose.material3.Button
                import androidx.compose.material3.DropdownMenu
                """.strip(),
            )
            self.assertEqual(1, checker.main(["--root", str(root)]))

    def test_detects_dropdown_menu_ban_in_stage1(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            self._write_kt(
                root,
                "ui/settings/DropdownLeak.kt",
                """
                package com.github.stm7128.hycohyco.ui.settings
                import androidx.compose.material3.DropdownMenu
                import androidx.compose.material3.DropdownMenuItem
                """.strip(),
            )
            violations = checker.run_checks(root, stage=1)
            self.assertEqual(2, len(violations))
            self.assertTrue(all(v.rule == "STAGE1_BANNED_M3" for v in violations))

    def test_stage4_bans_all_remaining_m3_and_material_icons_outside_designsystem(self) -> None:
        self.assertTrue(checker.ENABLE_STAGE_4_FULL_PURGE)
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            self._write_kt(
                root,
                "ui/player/LegacyM3Usage.kt",
                """
                package com.github.stm7128.hycohyco.ui.player
                import androidx.compose.material3.Text
                import androidx.compose.material3.Surface
                import androidx.compose.material.icons.Icons
                import androidx.compose.material.icons.filled.Close
                fun render() {
                    val icon = Icons.Default.Close
                    val style = MaterialTheme.typography.bodyMedium
                    androidx.compose.material3.HorizontalDivider()
                }
                """.strip(),
            )
            violations = checker.run_checks(root, stage=4)
            rules = {v.rule for v in violations}
            self.assertEqual(
                {
                    "STAGE4_BANNED_M3_ALL",
                    "STAGE4_BANNED_MATERIAL_ICONS",
                    "STAGE4_BANNED_TYPOGRAPHY_TOKEN",
                },
                rules,
            )
            self.assertEqual(7, len(violations))

    def test_stage4_allows_m3_and_icons_inside_designsystem(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            self._write_kt(
                root,
                "ui/designsystem/components/HycoText.kt",
                """
                package com.github.stm7128.hycohyco.ui.designsystem.components
                import androidx.compose.material3.Text
                import androidx.compose.material.icons.Icons
                import top.yukonga.miuix.kmp.basic.Text as MiuixText
                """.strip(),
            )
            self.assertEqual([], checker.run_checks(root, stage=4))

    def test_main_defaults_to_stage4_blocks_legacy_surface(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            self._write_kt(
                root,
                "ui/home/SurfaceLeak.kt",
                """
                package com.github.stm7128.hycohyco.ui.home
                import androidx.compose.material3.Surface
                """.strip(),
            )
            self.assertEqual(1, checker.main(["--root", str(root)]))

    def test_blocks_hyco_textfield_direct_flow_and_uistate_binding(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            self._write_kt(
                root,
                "ui/search/BadInput.kt",
                """
                package com.github.stm7128.hycohyco.ui.search
                fun BadSearch(viewModel: SearchViewModel, uiState: SearchUiState) {
                    val query by viewModel.query.collectAsStateWithLifecycle()
                    HycoTextField(
                        value = query,
                        onValueChange = viewModel::onQueryChange,
                    )
                    HycoTextField(
                        value = uiState.draft.body,
                        onValueChange = { viewModel.onQueryChange(it) },
                    )
                }
                """.strip(),
            )
            violations = checker.run_checks(root, stage=4)
            rules = [v.rule for v in violations]
            self.assertEqual(
                [
                    "HYCO_TEXTFIELD_DIRECT_FLOW_VALUE",
                    "HYCO_TEXTFIELD_DIRECT_FLOW_VALUE",
                    "HYCO_TEXTFIELD_DIRECT_FLOW_VALUE",
                ],
                rules,
            )

    def test_allows_hyco_textfield_with_sync_mutable_state(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            self._write_kt(
                root,
                "ui/search/GoodInput.kt",
                """
                package com.github.stm7128.hycohyco.ui.search
                fun GoodSearch(viewModel: SearchViewModel, uiState: SearchUiState) {
                    val query by viewModel.query.collectAsStateWithLifecycle()
                    var inputQuery by remember { mutableStateOf(query) }
                    HycoTextField(
                        value = inputQuery,
                        onValueChange = { next ->
                            inputQuery = next
                            viewModel.onQueryChange(next)
                        },
                    )
                }
                """.strip(),
            )
            self.assertEqual([], checker.run_checks(root, stage=4))


if __name__ == "__main__":
    unittest.main()
