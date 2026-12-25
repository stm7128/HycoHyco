package com.github.stm7128.hycohyco.ui.guide

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoOverlayHost
import kotlinx.coroutines.CoroutineScope
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * 操作ガイドのライフサイクル停止・復帰、アニメーション倍率の動的変更、
 * 閉鎖/再オープン初期化、高速切替を検証する Compose AndroidTest（端末未実行）。
 */
class OperationGuideLifecycleAndroidTest {

    @get:Rule
    val composeRule = createComposeRule()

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

        composeRule.runOnIdle { owner.handleEvent(Lifecycle.Event.ON_STOP) }
        composeRule.mainClock.advanceTimeBy(200)
        assertEquals(GuideDemoPhase.STOPPED, readDemoPhaseOrNull(composeRule, target))
        composeRule.runOnIdle { owner.handleEvent(Lifecycle.Event.ON_START) }
        composeRule.runOnIdle { owner.handleEvent(Lifecycle.Event.ON_RESUME) }
        composeRule.mainClock.advanceTimeBy(500)
        assertEquals(GuideDemoPhase.STOPPED, readDemoPhaseOrNull(composeRule, target))

        composeRule.onNodeWithTag(OperationGuideTags.demoControlButton(target)).performClick()
        advanceGuideClockUntil(composeRule, description = "再実演開始") {
            readDemoPhaseOrNull(composeRule, target) == GuideDemoPhase.PLAYING
        }
        animScale = 0f
        composeRule.mainClock.advanceTimeBy(300)
        assertEquals(GuideDemoPhase.STOPPED, readDemoPhaseOrNull(composeRule, target))
        assertDemoStateLabel(composeRule, target, "静止図（アニメーション無効）")
        composeRule.onNodeWithTag(OperationGuideTags.demoControlButton(target)).assertDoesNotExist()

        animScale = 1f
        composeRule.mainClock.advanceTimeBy(400)
        assertEquals(GuideDemoPhase.STOPPED, readDemoPhaseOrNull(composeRule, target))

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
        val listState = LazyListState()
        lateinit var testScope: CoroutineScope
        composeRule.setContent {
            testScope = rememberCoroutineScope()
            CompositionLocalProvider(LocalGuideAnimationScaleOverride provides 1f) {
                HycoTheme(themeSettings = ThemeSettings(themeMode = AppThemeMode.MATERIAL_YOU)) {
                    HycoOverlayHost {
                        OperationGuideSheet(
                            visible = true,
                            entryContext = GuideEntryContext.SETTINGS,
                            gestureMode = PlayerGestureMode.FULLSCREEN_ONLY,
                            onDismissRequest = {},
                            listState = listState,
                        )
                    }
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(300)
        scrollGuideListToItem(composeRule, testScope, listState, 1)
        composeRule.onNodeWithTag(OperationGuideTags.itemHeader(GuideItemId.HOME_TABS)).performClick()
        composeRule.mainClock.advanceTimeBy(100)
        scrollGuideListToItem(composeRule, testScope, listState, 6)
        composeRule.onNodeWithTag(OperationGuideTags.itemHeader(GuideItemId.SETTINGS_SEARCH)).performClick()
        composeRule.mainClock.advanceTimeBy(100)
        scrollGuideListToItem(composeRule, testScope, listState, 2)
        composeRule.onNodeWithTag(OperationGuideTags.itemHeader(GuideItemId.LONG_PRESS)).performClick()
        composeRule.mainClock.advanceTimeBy(100)
        composeRule.onNodeWithTag(OperationGuideTags.itemHeader(GuideItemId.LONG_PRESS)).performClick()
        composeRule.mainClock.advanceTimeBy(100)
        scrollGuideListToItem(composeRule, testScope, listState, 4)
        composeRule.onNodeWithTag(OperationGuideTags.itemHeader(GuideItemId.PLAYBACK_QUEUE)).performClick()
        composeRule.mainClock.advanceTimeBy(400)
        composeRule.onNodeWithTag(OperationGuideTags.itemBody(GuideItemId.HOME_TABS)).assertDoesNotExist()
        composeRule.onNodeWithTag(OperationGuideTags.itemBody(GuideItemId.SETTINGS_SEARCH)).assertDoesNotExist()
        composeRule.onNodeWithTag(OperationGuideTags.itemBody(GuideItemId.LONG_PRESS)).assertDoesNotExist()
        composeRule.onNodeWithTag(OperationGuideTags.itemBody(GuideItemId.PLAYBACK_QUEUE)).assertIsDisplayed()
    }

    private class TestLifecycleOwner(initialState: Lifecycle.State) : LifecycleOwner {
        private val registry = LifecycleRegistry.createUnsafe(this).apply { currentState = initialState }
        override val lifecycle: Lifecycle get() = registry
        fun handleEvent(event: Lifecycle.Event) = registry.handleLifecycleEvent(event)
    }
}
