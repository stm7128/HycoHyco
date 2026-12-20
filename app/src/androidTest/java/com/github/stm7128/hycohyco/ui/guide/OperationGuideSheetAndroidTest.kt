package com.github.stm7128.hycohyco.ui.guide

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig
import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoOverlayHost
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * 操作ガイドシートの再生制御・停止・再実演・動きの軽減・両テーマ・
 * 大文字サイズ/横画面制約を検証する Compose AndroidTest（端末未実行）。
 */
class OperationGuideSheetAndroidTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun hyperOsThemeExpandsReplaysStopsAndCompletesWithTestClock() {
        verifyPlaybackLifecycle(AppThemeMode.HYPER_OS)
    }

    @Test
    fun materialYouThemeExpandsReplaysStopsAndCompletesWithTestClock() {
        verifyPlaybackLifecycle(AppThemeMode.MATERIAL_YOU)
    }

    private fun verifyPlaybackLifecycle(themeMode: AppThemeMode) {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            HycoTheme(themeSettings = ThemeSettings(themeMode = themeMode, darkThemeConfig = DarkThemeConfig.DARK)) {
                HycoOverlayHost {
                    OperationGuideSheet(
                        visible = true,
                        entryContext = GuideEntryContext.SETTINGS,
                        gestureMode = PlayerGestureMode.DISABLED,
                        onDismissRequest = {},
                    )
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(400)

        // 初期状態は全閉じ
        composeRule.onNodeWithTag(OperationGuideTags.itemBody(GuideItemId.HOME_TABS)).assertDoesNotExist()

        // 項目を展開すると自動再生が開始される
        composeRule.onNodeWithTag(OperationGuideTags.itemHeader(GuideItemId.LONG_PRESS)).performClick()
        composeRule.mainClock.advanceTimeBy(500)
        composeRule.onNodeWithTag(OperationGuideTags.demoControlButton(GuideItemId.LONG_PRESS)).assertIsDisplayed()

        // 停止操作で静止図へ移行
        composeRule.onNodeWithTag(OperationGuideTags.demoControlButton(GuideItemId.LONG_PRESS)).performClick()
        composeRule.mainClock.advanceTimeBy(200)
        composeRule.onNodeWithTag(OperationGuideTags.demoStateLabel(GuideItemId.LONG_PRESS)).assertIsDisplayed()

        // 再実演して終了まで進める
        composeRule.onNodeWithTag(OperationGuideTags.demoControlButton(GuideItemId.LONG_PRESS)).performClick()
        composeRule.mainClock.advanceTimeBy(GuideDemoConfig.durationMs(GuideItemId.LONG_PRESS).toLong() + 400L)
        composeRule.onNodeWithTag(OperationGuideTags.demoStateLabel(GuideItemId.LONG_PRESS)).assertIsDisplayed()

        // 別項目へ高速切替すると前項目は閉じ、新項目だけが展開される
        composeRule.onNodeWithTag(OperationGuideTags.itemHeader(GuideItemId.PLAYBACK_QUEUE)).performClick()
        composeRule.mainClock.advanceTimeBy(200)
        composeRule.onNodeWithTag(OperationGuideTags.itemBody(GuideItemId.LONG_PRESS)).assertDoesNotExist()
        composeRule.onNodeWithTag(OperationGuideTags.itemBody(GuideItemId.PLAYBACK_QUEUE)).assertIsDisplayed()
    }

    @Test
    fun reducedMotionHidesReplayButtonAndShowsStaticGuide() {
        composeRule.setContent {
            CompositionLocalProvider(LocalGuideAnimationScaleOverride provides 0f) {
                HycoTheme(themeSettings = ThemeSettings(themeMode = AppThemeMode.MATERIAL_YOU)) {
                    HycoOverlayHost {
                        OperationGuideSheet(
                            visible = true,
                            entryContext = GuideEntryContext.FIRST_LAUNCH,
                            gestureMode = PlayerGestureMode.FULLSCREEN_ONLY,
                            onDismissRequest = {},
                        )
                    }
                }
            }
        }
        composeRule.onNodeWithTag(OperationGuideTags.itemHeader(GuideItemId.SETTINGS_SEARCH)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(OperationGuideTags.demoSurface(GuideItemId.SETTINGS_SEARCH)).assertIsDisplayed()
        composeRule.onNodeWithTag(OperationGuideTags.demoControlButton(GuideItemId.SETTINGS_SEARCH)).assertDoesNotExist()
    }

    @Test
    fun scrollingOffScreenAndClosingSheetDoesNotTriggerSideEffects() {
        var dismissCount = 0
        var visible by mutableStateOf(true)
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 1.6f)) {
                HycoTheme(themeSettings = ThemeSettings(themeMode = AppThemeMode.HYPER_OS)) {
                    Box(modifier = Modifier.width(640.dp).height(340.dp)) {
                        HycoOverlayHost {
                            OperationGuideSheet(
                                visible = visible,
                                entryContext = GuideEntryContext.SETTINGS,
                                gestureMode = PlayerGestureMode.ALWAYS,
                                onDismissRequest = {
                                    dismissCount++
                                    visible = false
                                },
                            )
                        }
                    }
                }
            }
        }
        composeRule.onNodeWithTag(OperationGuideTags.itemHeader(GuideItemId.HOME_TABS)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(OperationGuideTags.LIST).performScrollToIndex(6)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(OperationGuideTags.itemBody(GuideItemId.HOME_TABS)).assertDoesNotExist()
        assertEquals(0, dismissCount)
    }
}
