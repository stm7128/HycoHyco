package com.github.stm7128.hycohyco.ui.guide

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig
import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoOverlayHost
import kotlinx.coroutines.CoroutineScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * M73-F1-R02: 操作ガイドシートの再生状態遷移・中間進捗・停止維持・再実演・
 * 終了維持・動きの軽減を両テーマで検証する Compose AndroidTest（端末未実行）。
 */
class OperationGuideSheetAndroidTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun hyperOsThemeVerifiesFullPlaybackStateTransitions() {
        verifyPlaybackLifecycle(AppThemeMode.HYPER_OS)
    }

    @Test
    fun materialYouThemeVerifiesFullPlaybackStateTransitions() {
        verifyPlaybackLifecycle(AppThemeMode.MATERIAL_YOU)
    }

    private fun verifyPlaybackLifecycle(themeMode: AppThemeMode) = withManualGuideClock(composeRule) {
        val listState = LazyListState()
        lateinit var testScope: CoroutineScope
        composeRule.setContent {
            testScope = rememberCoroutineScope()
            CompositionLocalProvider(LocalGuideAnimationScaleOverride provides 1f) {
                HycoTheme(themeSettings = ThemeSettings(themeMode = themeMode, darkThemeConfig = DarkThemeConfig.DARK)) {
                    HycoOverlayHost {
                        OperationGuideSheet(
                            visible = true,
                            entryContext = GuideEntryContext.SETTINGS,
                            gestureMode = PlayerGestureMode.DISABLED,
                            onDismissRequest = {},
                            listState = listState,
                        )
                    }
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(400)

        // 初期状態は全項目閉じている
        GuideItemId.entries.forEach { id ->
            composeRule.onNodeWithTag(OperationGuideTags.itemBody(id)).assertDoesNotExist()
        }

        // 展開 → 可視条件成立で再生中・ボタン「停止」
        val target = GuideItemId.LONG_PRESS
        composeRule.onNodeWithTag(OperationGuideTags.itemHeader(target)).performClick()
        advanceGuideClockUntil(composeRule, description = "$target が PLAYING になること") {
            readDemoPhaseOrNull(composeRule, target) == GuideDemoPhase.PLAYING
        }
        assertDemoStateLabel(composeRule, target, "再生中")
        assertDemoControlButtonText(composeRule, target, "停止")

        // 再生途中の中間進捗を確認（0 < progress < 1）
        composeRule.mainClock.advanceTimeBy(1_200L)
        val midProgress = readDemoProgressOrNull(composeRule, target) ?: -1f
        assertTrue("中間進捗が期待範囲外: $midProgress", midProgress > 0.05f && midProgress < 0.95f)

        // 停止操作 → 静止図・ボタン「もう一度見る」・時間経過後も維持
        composeRule.onNodeWithTag(OperationGuideTags.demoControlButton(target)).performClick()
        advanceGuideClockUntil(composeRule, description = "$target が STOPPED になること") {
            readDemoPhaseOrNull(composeRule, target) == GuideDemoPhase.STOPPED
        }
        assertDemoStateLabel(composeRule, target, "静止図")
        assertDemoControlButtonText(composeRule, target, "もう一度見る")
        composeRule.mainClock.advanceTimeBy(1_500L)
        assertEquals(GuideDemoPhase.STOPPED, readDemoPhaseOrNull(composeRule, target))
        assertDemoStateLabel(composeRule, target, "静止図")

        // 再実演 → 先頭付近から再生中へ復帰
        composeRule.onNodeWithTag(OperationGuideTags.demoControlButton(target)).performClick()
        advanceGuideClockUntil(composeRule, description = "$target の再実演が PLAYING になること") {
            readDemoPhaseOrNull(composeRule, target) == GuideDemoPhase.PLAYING
        }
        val restartProgress = readDemoProgressOrNull(composeRule, target) ?: 1f
        assertTrue("再実演直後は先頭付近であること: $restartProgress", restartProgress < 0.25f)
        assertDemoStateLabel(composeRule, target, "再生中")
        assertDemoControlButtonText(composeRule, target, "停止")

        // 所定時間経過 → 再生終了・追加時間経過後も維持
        composeRule.mainClock.advanceTimeBy(GuideDemoConfig.durationMs(target).toLong() + 500L)
        advanceGuideClockUntil(composeRule, description = "$target が COMPLETED になること") {
            readDemoPhaseOrNull(composeRule, target) == GuideDemoPhase.COMPLETED
        }
        assertDemoStateLabel(composeRule, target, "再生終了")
        assertDemoControlButtonText(composeRule, target, "もう一度見る")
        composeRule.mainClock.advanceTimeBy(1_200L)
        assertEquals(GuideDemoPhase.COMPLETED, readDemoPhaseOrNull(composeRule, target))
        assertDemoStateLabel(composeRule, target, "再生終了")

        // 他項目展開 → 前項目は閉じ、新項目のみ展開・再生中
        val next = GuideItemId.PLAYBACK_QUEUE
        scrollGuideListToItem(composeRule, testScope, listState, 4)
        composeRule.onNodeWithTag(OperationGuideTags.itemHeader(next)).performClick()
        advanceGuideClockUntil(composeRule, description = "$next が PLAYING になること") {
            readDemoPhaseOrNull(composeRule, next) == GuideDemoPhase.PLAYING
        }
        composeRule.mainClock.advanceTimeBy(400L)
        composeRule.onNodeWithTag(OperationGuideTags.itemBody(target)).assertDoesNotExist()
        composeRule.onNodeWithTag(OperationGuideTags.itemBody(next), useUnmergedTree = true).assertIsDisplayed()
        assertDemoStateLabel(composeRule, next, "再生中")
    }

    @Test
    fun reducedMotionShowsStaticGuideWithoutControlButton() = withManualGuideClock(composeRule) {
        val listState = LazyListState()
        lateinit var testScope: CoroutineScope
        composeRule.setContent {
            testScope = rememberCoroutineScope()
            CompositionLocalProvider(LocalGuideAnimationScaleOverride provides 0f) {
                HycoTheme(themeSettings = ThemeSettings(themeMode = AppThemeMode.MATERIAL_YOU)) {
                    HycoOverlayHost {
                        OperationGuideSheet(
                            visible = true,
                            entryContext = GuideEntryContext.FIRST_LAUNCH,
                            gestureMode = PlayerGestureMode.FULLSCREEN_ONLY,
                            onDismissRequest = {},
                            listState = listState,
                        )
                    }
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(300)
        val target = GuideItemId.SETTINGS_SEARCH
        scrollGuideListToItem(composeRule, testScope, listState, 6)
        composeRule.onNodeWithTag(OperationGuideTags.itemHeader(target)).performClick()
        composeRule.mainClock.advanceTimeBy(600)
        assertDemoStateLabel(composeRule, target, "静止図（アニメーション無効）")
        assertEquals(GuideDemoPhase.STOPPED, readDemoPhaseOrNull(composeRule, target))
        composeRule.onNodeWithTag(OperationGuideTags.demoControlButton(target)).assertDoesNotExist()
    }
}
