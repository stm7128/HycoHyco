package com.github.stm7128.hycohyco.ui.main

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.github.stm7128.hycohyco.data.update.ApkDownloadProgress
import com.github.stm7128.hycohyco.domain.model.AppInstallMethod
import com.github.stm7128.hycohyco.domain.model.AppReleaseInfo
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig
import com.github.stm7128.hycohyco.domain.model.InstallMethodAvailability
import com.github.stm7128.hycohyco.domain.model.ParsedReleaseNotes
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.ui.common.AppUpdatePhase
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoOverlayHost
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Morphe 風 [AppUpdateSheet] のカテゴリカード展開とアクションボタン統合テスト。
 */
class AppUpdateSheetTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleRelease() = AppReleaseInfo(
        tagName = "v1.4.0",
        displayVersion = "v1.4.0",
        htmlUrl = "https://github.com/stm7128/androidnico/releases/tag/v1.4.0",
        downloadUrl = "https://example.com/hycohyco.apk",
        publishedAtIso = "2026-12-08T00:00:00Z",
        displayDate = "2026/12/08",
        notes = ParsedReleaseNotes(
            important = true,
            notice = "重要なお知らせテスト",
            features = listOf("再生キュー一覧・編集シートを追加"),
            fixes = listOf("Lint 警告を解消"),
            improvements = listOf("統合テストを追加"),
            isStructuredFromJson = true,
        ),
    )

    @Test
    fun updateSheetRendersCategoriesAndFiresActionCallbacks() {
        var skipped = false
        var openedGitHub = false
        var downloaded = false

        composeRule.setContent {
            HycoTheme(ThemeSettings(themeMode = AppThemeMode.HYPER_OS, darkThemeConfig = DarkThemeConfig.DARK)) {
                HycoOverlayHost {
                    AppUpdateSheet(
                        visible = true,
                        release = sampleRelease(),
                        currentVersion = "1.3.2",
                        onDismissRequest = {},
                        onSkipVersion = { skipped = true },
                        onOpenGitHub = { openedGitHub = true },
                        onDownload = { downloaded = true },
                    )
                }
            }
        }

        composeRule.onNodeWithText("アップデートが利用可能です").assertIsDisplayed()
        composeRule.onNodeWithText("v1.4.0").assertIsDisplayed()
        composeRule.onNodeWithText("重要なお知らせテスト").assertIsDisplayed()
        composeRule.onNodeWithText("再生キュー一覧・編集シートを追加").assertIsDisplayed()

        composeRule.onNodeWithText("この版をスキップ").performClick()
        assertTrue(skipped)

        composeRule.onNodeWithText("GitHub").performClick()
        assertTrue(openedGitHub)

        composeRule.onNodeWithText("ダウンロード").performClick()
        assertTrue(downloaded)
    }

    @Test
    fun updateSheetShowsInstallMethodSelectorAndProgressInDirectMode() {
        composeRule.setContent {
            HycoTheme(ThemeSettings(themeMode = AppThemeMode.MATERIAL_YOU, darkThemeConfig = DarkThemeConfig.DARK)) {
                HycoOverlayHost {
                    AppUpdateSheet(
                        visible = true,
                        release = sampleRelease(),
                        currentVersion = "1.3.4",
                        onDismissRequest = {},
                        onSkipVersion = {},
                        onOpenGitHub = {},
                        onDownload = {},
                        hasDirectApk = true,
                        installMethod = AppInstallMethod.SHIZUKU,
                        methodAvailabilities = listOf(
                            InstallMethodAvailability(AppInstallMethod.SHIZUKU, true, "利用可能（許可済み）")
                        ),
                        updatePhase = AppUpdatePhase.Downloading(ApkDownloadProgress(5L * 1024 * 1024, 10L * 1024 * 1024)),
                    )
                }
            }
        }

        composeRule.onNodeWithText("標準インストーラー").assertIsDisplayed()
        composeRule.onNodeWithText("Shizuku").assertIsDisplayed()
        composeRule.onNodeWithText("Shevery").assertIsDisplayed()
        composeRule.onNodeWithText("InstallerX Revived").assertIsDisplayed()
        composeRule.onNodeWithText("適用方式: Shizuku（利用可能（許可済み））").assertIsDisplayed()
        composeRule.onNodeWithText("ダウンロードを中止").assertIsDisplayed()
    }
}
