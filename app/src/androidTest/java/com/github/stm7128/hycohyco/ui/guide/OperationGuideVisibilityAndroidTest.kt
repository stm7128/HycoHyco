package com.github.stm7128.hycohyco.ui.guide

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoOverlayHost
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * M73-F1-R03: 画面外停止・再表示非再開・閉鎖/再オープン初期化・ライフサイクル遷移・
 * アニメーション倍率動的変更・高速切替を両テーマで検証する Compose AndroidTest（端末未実行）。
 */
class OperationGuideVisibilityAndroidTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun hyperOsScrollOffStopsAndReturnDoesNotAutoResume() {
        verifyScrollOffAndReturn(AppThemeMode.HYPER_OS)
    }

    @Test
    fun materialYouScrollOffStopsAndReturnDoesNotAutoResume() {
        verifyScrollOffAndReturn(AppThemeMode.MATERIAL_YOU)
    }

    private fun verifyScrollOffAndReturn(themeMode: AppThemeMode) = withManualGuideClock(composeRule) {
        var dismissCount = 0
        val listState = LazyListState()
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(baseDensity.density, fontScale = 1.6f),
                LocalGuideAnimationScaleOverride provides 1f,
            ) {
                HycoTheme(themeSettings = ThemeSettings(themeMode = themeMode)) {
                    Box(modifier = Modifier.width(640.dp).height(340.dp)) {
                        HycoOverlayHost {
                            OperationGuideSheet(
                                visible = true,
                                entryContext = GuideEntryContext.SETTINGS,
                                gestureMode = PlayerGestureMode.ALWAYS,
                                onDismissRequest = { dismissCount++ },
                                listState = listState,
                            )
                        }
                    }
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(400)

        val target = GuideItemId.HOME_TABS
        composeRule.onNodeWithTag(OperationGuideTags.itemHeader(target)).performClick()
        advanceGuideClockUntil(composeRule, description = "$target が可視になり PLAYING になること") {
            readDemoPhaseOrNull(composeRule, target) == GuideDemoPhase.PLAYING
        }

        // デモだけが画面外へ出て説明文側が残る距離だけスクロール → STOPPED を確認
        runBlocking { listState.scrollBy(900f) }
        advanceGuideClockUntil(composeRule, description = "画面外移動で STOPPED になること") {
            val phase = readDemoPhaseOrNull(composeRule, target)
            phase == GuideDemoPhase.STOPPED || phase == null
        }

        // さらに末尾までスクロールして構成から外す
        runBlocking { listState.scrollToItem(6) }
        composeRule.mainClock.advanceTimeBy(1_200L)
        composeRule.onNodeWithTag(OperationGuideTags.itemBody(target)).assertDoesNotExist()
        assertEquals(0, dismissCount)

        // 元の位置へ戻っても自動再開しない（静止図を維持）
        runBlocking { listState.scrollToItem(0) }
        composeRule.mainClock.advanceTimeBy(800L)
        assertEquals(GuideDemoPhase.STOPPED, readDemoPhaseOrNull(composeRule, target))
        assertDemoStateLabel(composeRule, target, "静止図")
        assertDemoControlButtonText(composeRule, target, "もう一度見る")

        // 明示的な「もう一度見る」で再開できる
        composeRule.onNodeWithTag(OperationGuideTags.demoControlButton(target)).performClick()
        advanceGuideClockUntil(composeRule, description = "明示的な再実演で PLAYING になること") {
            readDemoPhaseOrNull(composeRule, target) == GuideDemoPhase.PLAYING
        }
        assertDemoStateLabel(composeRule, target, "再生中")
    }

    @Test
    fun lifecyclePauseResumeDynamicScaleAndCloseReopenReset() = withManualGuideClock(composeRule) {
        val owner = TestLifecycleOwner(Lifecycle.State.RESUMED)
        var visible by mutableStateOf(true)
        var animScale by mutableFloatStateOf(1f)
        composeRule.setContent {
            CompositionLocalProvider(
                LocalLifecycleOwner provides owner,
                LocalGuideAnimationScaleOverride provides animScale,
            ) {
                HycoTheme(themeSettings = ThemeSettings(themeMode = AppThemeMode.HYPER_OS)) {
                    HycoOverlayHost {
                        OperationGuideSheet(
                            visible = visible,
                            entryContext = GuideEntryContext.SETTINGS,
                            gestureMode = PlayerGestureMode.FULLSCREEN_ONLY,
                            onDismissRequest = { visible = false },
                        )
                    }
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(400)

        val target = GuideItemId.LONG_PRESS
        composeRule.onNodeWithTag(OperationGuideTags.itemHeader(target)).performClick()
        advanceGuideClockUntil(composeRule, description = "再生開始") {
            readDemoPhaseOrNull(composeRule, target) == GuideDemoPhase.PLAYING
        }

        // バックグラウンド移行で停止し、復帰後も自動再開しない
        composeRule.runOnIdle { owner.handleEvent(Lifecycle.Event.ON_STOP) }
        composeRule.mainClock.advanceTimeBy(200)
        assertEquals(GuideDemoPhase.STOPPED, readDemoPhaseOrNull(composeRule, target))
        composeRule.runOnIdle { owner.handleEvent(Lifecycle.Event.ON_START) }
        composeRule.runOnIdle { owner.handleEvent(Lifecycle.Event.ON_RESUME) }
        composeRule.mainClock.advanceTimeBy(500)
        assertEquals(GuideDemoPhase.STOPPED, readDemoPhaseOrNull(composeRule, target))

        // 再実演中にアニメーション倍率を 0 へ変更 → 即時停止・ボタン非表示
        composeRule.onNodeWithTag(OperationGuideTags.demoControlButton(target)).performClick()
        advanceGuideClockUntil(composeRule, description = "再実演開始") {
            readDemoPhaseOrNull(composeRule, target) == GuideDemoPhase.PLAYING
        }
        animScale = 0f
        composeRule.mainClock.advanceTimeBy(300)
        assertEquals(GuideDemoPhase.STOPPED, readDemoPhaseOrNull(composeRule, target))
        assertDemoStateLabel(composeRule, target, "静止図（アニメーション無効）")
        composeRule.onNodeWithTag(OperationGuideTags.demoControlButton(target)).assertDoesNotExist()

        // 倍率を戻しても自動再開しない
        animScale = 1f
        composeRule.mainClock.advanceTimeBy(400)
        assertEquals(GuideDemoPhase.STOPPED, readDemoPhaseOrNull(composeRule, target))

        // 閉鎖して再オープン → 全項目が初期状態（全閉じ）へ戻る
        visible = false
        composeRule.mainClock.advanceTimeBy(600)
        visible = true
        composeRule.mainClock.advanceTimeBy(500)
        GuideItemId.entries.forEach { id ->
            composeRule.onNodeWithTag(OperationGuideTags.itemBody(id)).assertDoesNotExist()
        }
    }

    @Test
    fun rapidItemSwitchingKeepsOnlyLatestExpanded() = withManualGuideClock(composeRule) {
        composeRule.setContent {
            CompositionLocalProvider(LocalGuideAnimationScaleOverride provides 1f) {
                HycoTheme(themeSettings = ThemeSettings(themeMode = AppThemeMode.MATERIAL_YOU)) {
                    HycoOverlayHost {
                        OperationGuideSheet(
                            visible = true,
                            entryContext = GuideEntryContext.SETTINGS,
                            gestureMode = PlayerGestureMode.FULLSCREEN_ONLY,
                            onDismissRequest = {},
                        )
                    }
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(300)

        composeRule.onNodeWithTag(OperationGuideTags.itemHeader(GuideItemId.HOME_TABS)).performClick()
        composeRule.mainClock.advanceTimeBy(100)
        composeRule.onNodeWithTag(OperationGuideTags.itemHeader(GuideItemId.SETTINGS_SEARCH)).performClick()
        composeRule.mainClock.advanceTimeBy(100)
        composeRule.onNodeWithTag(OperationGuideTags.itemHeader(GuideItemId.LONG_PRESS)).performClick()
        composeRule.mainClock.advanceTimeBy(100)
        composeRule.onNodeWithTag(OperationGuideTags.itemHeader(GuideItemId.LONG_PRESS)).performClick()
        composeRule.mainClock.advanceTimeBy(100)
        composeRule.onNodeWithTag(OperationGuideTags.itemHeader(GuideItemId.PLAYBACK_QUEUE)).performClick()
        composeRule.mainClock.advanceTimeBy(400)

        composeRule.onNodeWithTag(OperationGuideTags.itemBody(GuideItemId.HOME_TABS)).assertDoesNotExist()
        composeRule.onNodeWithTag(OperationGuideTags.itemBody(GuideItemId.SETTINGS_SEARCH)).assertDoesNotExist()
        composeRule.onNodeWithTag(OperationGuideTags.itemBody(GuideItemId.LONG_PRESS)).assertDoesNotExist()
        composeRule.onNodeWithTag(OperationGuideTags.itemBody(GuideItemId.PLAYBACK_QUEUE)).assertIsDisplayed()
    }

    private class TestLifecycleOwner(initialState: Lifecycle.State) : LifecycleOwner {
        private val registry = LifecycleRegistry(this).apply { currentState = initialState }
        override val lifecycle: Lifecycle get() = registry
        fun handleEvent(event: Lifecycle.Event) = registry.handleLifecycleEvent(event)
    }
}
