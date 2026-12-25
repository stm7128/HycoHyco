package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.data.diagnostics.CRASH_DIAGNOSTICS_SCHEMA_VERSION
import com.github.stm7128.hycohyco.data.diagnostics.CrashDiagnosticFrame
import com.github.stm7128.hycohyco.data.diagnostics.CrashDiagnosticRecord
import com.github.stm7128.hycohyco.data.diagnostics.CrashDiagnosticsPendingFailure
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
 * [SettingsCrashDiagnosticsSheet] の HyperOS / Material You 両テーマ表示・スクロール・
 * 削除確認ダイアログ（キャンセル非削除・確定 1 回削除）・再試行導線の検証（AndroidTest、端末未実行）。
 */
class SettingsCrashDiagnosticsSheetTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun hyperOsVerifiesScrollDeleteDialogCancelConfirmAndRetry() {
        verifyDeleteDialogFlow(AppThemeMode.HYPER_OS)
    }

    @Test
    fun materialYouVerifiesScrollDeleteDialogCancelConfirmAndRetry() {
        verifyDeleteDialogFlow(AppThemeMode.MATERIAL_YOU)
    }

    @Test
    fun hyperOsDisplaysDistinctPendingFailureRetryButtons() {
        verifyPendingFailureRetry(AppThemeMode.HYPER_OS)
    }

    @Test
    fun materialYouDisplaysDistinctPendingFailureRetryButtons() {
        verifyPendingFailureRetry(AppThemeMode.MATERIAL_YOU)
    }

    private fun verifyDeleteDialogFlow(themeMode: AppThemeMode) {
        val longRecord = CrashDiagnosticRecord(
            schemaVersion = CRASH_DIAGNOSTICS_SCHEMA_VERSION,
            appVersion = "1.12.0-debug",
            apiLevel = 34,
            exceptionType = "java.lang.IllegalStateException",
            frames = (1..32).map { index ->
                CrashDiagnosticFrame(
                    className = "com.github.stm7128.hycohyco.sample.LongFrameHolder",
                    methodName = "step$index",
                    lineNumber = index * 10,
                )
            },
        )
        val preview = formatCrashDiagnosticForDisplay(longRecord)
        var copyCount = 0
        var deleteRequestCount = 0
        var dismissCount = 0
        var confirmDeleteCount = 0
        var uiState by mutableStateOf(
            SettingsCrashDiagnosticsUiState(
                isEnabled = true,
                isLoading = false,
                recordState = CrashDiagnosticsRecordState.Available(longRecord, preview),
                isSheetVisible = true,
            ),
        )

        composeRule.setContent {
            HycoTheme(ThemeSettings(themeMode = themeMode, darkThemeConfig = DarkThemeConfig.DARK)) {
                // 小画面環境を模擬してシート内スクロールを強制する
                Box(modifier = Modifier.size(width = 320.dp, height = 420.dp)) {
                    HycoOverlayHost {
                        HycoScaffold {
                            SettingsCrashDiagnosticsSheet(
                                uiState = uiState,
                                isDebuggable = true,
                                overlayTag = Any(),
                                onDismissRequest = {},
                                onSetEnabled = {},
                                onCopyPreview = { copyCount++ },
                                onRequestDelete = {
                                    deleteRequestCount++
                                    uiState = uiState.copy(isDeleteConfirmVisible = true)
                                },
                                onConfirmDelete = {
                                    confirmDeleteCount++
                                    uiState = uiState.copy(
                                        isDeleteConfirmVisible = false,
                                        recordState = CrashDiagnosticsRecordState.Empty,
                                    )
                                },
                                onDismissDeleteConfirm = {
                                    dismissCount++
                                    uiState = uiState.copy(isDeleteConfirmVisible = false)
                                },
                                onRetryPendingDelete = {},
                                onRefresh = {},
                                onCreateDebugSample = {},
                            )
                        }
                    }
                }
            }
        }

        composeRule.onNodeWithText("クラッシュ診断").assertIsDisplayed()

        // 小画面・長文 32 フレームでも対象操作までスクロールできることを確認する
        val targetCopy = composeRule.onNodeWithText("内容をコピー")
        if (themeMode == AppThemeMode.HYPER_OS) {
            val scroller = composeRule.onAllNodes(hasScrollAction())[0]
            repeat(12) {
                if (targetCopy.fetchSemanticsNode().boundsInRoot.height > 0f) return@repeat
                scroller.performTouchInput { swipeUp() }
                composeRule.waitForIdle()
            }
        } else {
            targetCopy.performScrollTo()
        }
        targetCopy.assertIsDisplayed().performClick()
        assertEquals(1, copyCount)

        composeRule.onNodeWithText("記録を削除").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(1, deleteRequestCount)

        // 確認ダイアログが表示され、キャンセル時は削除されないこと
        composeRule.onNodeWithText("診断記録を削除しますか？").assertIsDisplayed()
        composeRule.onNodeWithText("キャンセル").assertIsDisplayed().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithText("診断記録を削除しますか？").fetchSemanticsNodes().isEmpty()
        }
        assertEquals(1, dismissCount)
        assertEquals(0, confirmDeleteCount)
        composeRule.onNodeWithText("記録を削除").performScrollTo().assertIsDisplayed()

        // 再度開いて確定すると削除処理が 1 回だけ呼ばれること
        composeRule.onNodeWithText("記録を削除").performScrollTo().performClick()
        composeRule.onNodeWithText("診断記録を削除しますか？").assertIsDisplayed()
        composeRule.onNodeWithText("削除する").assertIsDisplayed().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            composeRule.onAllNodesWithText("診断記録を削除しますか？").fetchSemanticsNodes().isEmpty()
        }
        assertEquals(1, confirmDeleteCount)
        composeRule.onNodeWithText("保存されている記録はありません。").performScrollTo().assertIsDisplayed()
    }

    private fun verifyPendingFailureRetry(themeMode: AppThemeMode) {
        var retryCount = 0
        var uiState by mutableStateOf(
            SettingsCrashDiagnosticsUiState(
                isEnabled = true,
                isLoading = false,
                recordState = CrashDiagnosticsRecordState.PendingDeletion,
                pendingFailure = CrashDiagnosticsPendingFailure.SESSION_DELETE,
                isSheetVisible = true,
            ),
        )

        composeRule.setContent {
            HycoTheme(ThemeSettings(themeMode = themeMode, darkThemeConfig = DarkThemeConfig.DARK)) {
                Box(modifier = Modifier.size(width = 320.dp, height = 420.dp)) {
                    HycoOverlayHost {
                        HycoScaffold {
                            SettingsCrashDiagnosticsSheet(
                                uiState = uiState,
                                isDebuggable = false,
                                overlayTag = Any(),
                                onDismissRequest = {},
                                onSetEnabled = {},
                                onCopyPreview = {},
                                onRequestDelete = {},
                                onConfirmDelete = {},
                                onDismissDeleteConfirm = {},
                                onRetryPendingDelete = { retryCount++ },
                                onRefresh = {},
                                onCreateDebugSample = {},
                            )
                        }
                    }
                }
            }
        }

        composeRule.onNodeWithText("削除を再試行").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(1, retryCount)

        composeRule.runOnIdle {
            uiState = uiState.copy(
                isEnabled = false,
                recordState = CrashDiagnosticsRecordState.Empty,
                pendingFailure = CrashDiagnosticsPendingFailure.DISABLE_FLAG_SAVE,
            )
        }
        composeRule.onNodeWithText("無効化を再試行").performScrollTo().assertIsDisplayed()
    }
}
