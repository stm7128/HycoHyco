package com.github.stm7128.hycohyco.ui.setup

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.guide.OperationGuideTags
import com.github.stm7128.hycohyco.ui.settings.FakeAndroidTestThemeRepository
import com.github.stm7128.hycohyco.ui.settings.HomeTabEditorOverlay
import com.github.stm7128.hycohyco.ui.settings.HomeTabEditorViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * 初回セットアップ画面の最短開始・ガイド閲覧・ホームタブ編集保存を
 * HyperOS / Material You 両テーマで検証する Compose AndroidTest（端末未実行）。
 */
class FirstLaunchFlowAndroidTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun minimalStartOnHyperOsConfirmsImmediatelyWithoutOpeningGuide() {
        var confirmed = 0
        var selectedMode = AppThemeMode.HYPER_OS
        composeRule.setContent {
            HycoTheme(themeSettings = ThemeSettings(themeMode = selectedMode)) {
                FirstLaunchScreen(
                    themeSettings = ThemeSettings(themeMode = selectedMode),
                    gestureMode = PlayerGestureMode.FULLSCREEN_ONLY,
                    isSaving = false,
                    saveError = null,
                    onSelectThemeMode = { selectedMode = it },
                    onConfirm = { confirmed++ },
                )
            }
        }
        composeRule.onNodeWithTag(OperationGuideTags.FIRST_LAUNCH_CONFIRM_BUTTON).performClick()
        assertEquals(1, confirmed)
        composeRule.onNodeWithTag(OperationGuideTags.SHEET_CONTENT).assertDoesNotExist()
    }

    @Test
    fun guideCanBeOpenedClosedAndStillConfirmOnMaterialYou() {
        var confirmed = 0
        composeRule.setContent {
            HycoTheme(themeSettings = ThemeSettings(themeMode = AppThemeMode.MATERIAL_YOU)) {
                FirstLaunchScreen(
                    themeSettings = ThemeSettings(themeMode = AppThemeMode.MATERIAL_YOU),
                    gestureMode = PlayerGestureMode.DISABLED,
                    isSaving = false,
                    saveError = null,
                    onSelectThemeMode = {},
                    onConfirm = { confirmed++ },
                )
            }
        }
        composeRule.onNodeWithTag(OperationGuideTags.FIRST_LAUNCH_GUIDE_BUTTON).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(OperationGuideTags.SHEET_CONTENT).assertIsDisplayed()
        composeRule.onNodeWithText("閉じる").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(OperationGuideTags.FIRST_LAUNCH_CONFIRM_BUTTON).performClick()
        assertEquals(1, confirmed)
    }

    @Test
    fun homeTabEditorCanSaveIndependentlyBeforeFirstLaunchConfirm() {
        val repo = FakeAndroidTestThemeRepository()
        val editorVm = HomeTabEditorViewModel(repo)
        var confirmed = 0
        var isEditorVisible by mutableStateOf(false)
        composeRule.setContent {
            HycoTheme(themeSettings = ThemeSettings(themeMode = AppThemeMode.HYPER_OS)) {
                FirstLaunchScreen(
                    themeSettings = ThemeSettings(themeMode = AppThemeMode.HYPER_OS),
                    gestureMode = PlayerGestureMode.FULLSCREEN_ONLY,
                    isSaving = false,
                    saveError = null,
                    onSelectThemeMode = {},
                    onConfirm = { confirmed++ },
                    onOpenHomeTabEditor = {
                        editorVm.openEditor()
                        isEditorVisible = true
                    },
                    isHomeTabEditorVisible = isEditorVisible,
                    homeTabEditorOverlay = { overlayTag ->
                        HomeTabEditorOverlay(
                            viewModel = editorVm,
                            overlayTag = overlayTag,
                            headerNote = "タブ配置の保存は、初回セットアップの完了とは独立して反映されます。",
                        )
                    },
                )
            }
        }
        composeRule.onNodeWithTag(OperationGuideTags.FIRST_LAUNCH_HOME_TABS_BUTTON).performClick()
        composeRule.waitForIdle()
        editorVm.setModeVisible(HomeMode.RANKING, false)
        editorVm.save()
        composeRule.waitForIdle()
        isEditorVisible = false
        composeRule.waitForIdle()
        assertTrue(HomeMode.RANKING in repo.storedLayout.hiddenModes)
        assertEquals(0, confirmed)

        composeRule.onNodeWithTag(OperationGuideTags.FIRST_LAUNCH_CONFIRM_BUTTON).performClick()
        assertEquals(1, confirmed)
    }
}
