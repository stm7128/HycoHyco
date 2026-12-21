package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.github.stm7128.hycohyco.data.diagnostics.createSyntheticCrashDiagnosticSample
import com.github.stm7128.hycohyco.data.diagnostics.formatCrashDiagnosticForDisplay
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoOverlayHost
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoScaffold
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * [SettingsCrashDiagnosticsSheet] の HyperOS / Material You 両テーマ表示・操作検証（AndroidTest、端末未実行）。
 */
class SettingsCrashDiagnosticsSheetTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun hyperOsDisplaysPreviewCopyNoticeAndDeleteConfirm() {
        verifySheet(AppThemeMode.HYPER_OS)
    }

    @Test
    fun materialYouDisplaysPreviewCopyNoticeAndDeleteConfirm() {
        verifySheet(AppThemeMode.MATERIAL_YOU)
    }

    private fun verifySheet(themeMode: AppThemeMode) {
        val sample = createSyntheticCrashDiagnosticSample("1.12.0-debug", 34)
        val preview = formatCrashDiagnosticForDisplay(sample)
        var copyCount = 0
        var deleteRequestCount = 0
        val state = SettingsCrashDiagnosticsUiState(
            isEnabled = true,
            isLoading = false,
            recordState = CrashDiagnosticsRecordState.Available(sample, preview),
            isSheetVisible = true,
        )

        composeRule.setContent {
            HycoTheme(ThemeSettings(themeMode = themeMode, darkThemeConfig = DarkThemeConfig.DARK)) {
                HycoOverlayHost {
                    HycoScaffold {
                        SettingsCrashDiagnosticsSheet(
                            uiState = state,
                            isDebuggable = true,
                            overlayTag = Any(),
                            onDismissRequest = {},
                            onSetEnabled = {},
                            onCopyPreview = { copyCount++ },
                            onRequestDelete = { deleteRequestCount++ },
                            onConfirmDelete = {},
                            onDismissDeleteConfirm = {},
                            onRetryPendingDelete = {},
                            onRefresh = {},
                            onCreateDebugSample = {},
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithText("クラッシュ診断").assertIsDisplayed()
        composeRule.onNodeWithText("内容をコピー").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("記録を削除").assertIsDisplayed().performClick()
        assertEquals(1, copyCount)
        assertEquals(1, deleteRequestCount)
    }
}
