package com.github.stm7128.hycohyco.ui.guide

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoOverlayHost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * M73-F2-R02: 実測座標に基づく画面外停止（項目残存と構成離脱を独立検証）・
 * 見出しのみ可視時の非再生・再表示非再開・明示再実演・ライフサイクル/倍率変更・高速切替の AndroidTest（端末未実行）。
 */
class OperationGuideVisibilityAndroidTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun hyperOsHeaderOnlyVisibleDoesNotAutoPlay() {
        verifyHeaderOnlyDoesNotAutoPlay(AppThemeMode.HYPER_OS)
    }

    @Test
    fun materialYouHeaderOnlyVisibleDoesNotAutoPlay() {
        verifyHeaderOnlyDoesNotAutoPlay(AppThemeMode.MATERIAL_YOU)
    }

    @Test
    fun hyperOsPartialScrollStopsThenFullScrollOffAndReturnDoesNotAutoResume() {
        verifyScrollOffCases(AppThemeMode.HYPER_OS)
    }

    @Test
    fun materialYouPartialScrollStopsThenFullScrollOffAndReturnDoesNotAutoResume() {
        verifyScrollOffCases(AppThemeMode.MATERIAL_YOU)
    }

    /**
     * ケース A: 自動スクロールを抑止した直接構成で、見出しのみ画面内・デモ本体が 60% 未満なら再生しない。
     */
    private fun verifyHeaderOnlyDoesNotAutoPlay(themeMode: AppThemeMode) = withManualGuideClock(composeRule) {
        val target = GuideItemId.HOME_TABS
        val listState = LazyListState()
        val controller = GuideDemoPlaybackController()
        val boundsRegistry = GuideDemoBoundsRegistry()
        lateinit var testScope: CoroutineScope

        composeRule.setContent {
            testScope = rememberCoroutineScope()
            val baseDensity = LocalDensity.current
            var playbackState by remember { mutableStateOf(controller.onExpandedItemChanged(target)) }
            val sessionId = controller.currentExpansionSessionId
            LaunchedEffect(listState, sessionId) {
                snapshotFlow {
                    boundsRegistry.layoutRevision
                    listState.firstVisibleItemIndex
                    listState.firstVisibleItemScrollOffset
                    listState.layoutInfo.viewportSize
                    val b = boundsRegistry.measureDemoBoundsInViewport(target, sessionId)
                    if (b == null) 0f to false else {
                        computeDemoVisibleFraction(b.topPx, b.bottomPx, 0f, b.viewportHeightPx) to true
                    }
                }.distinctUntilChanged().collect { (f, measured) ->
                    playbackState = controller.onDemoVisibilityChanged(target, sessionId, f, measured)
                }
            }
            CompositionLocalProvider(LocalDensity provides Density(baseDensity.density, fontScale = 1.6f)) {
                HycoTheme(themeSettings = ThemeSettings(themeMode = themeMode)) {
                    Box(modifier = Modifier.width(360.dp).height(110.dp)) {
                        OperationGuideContent(
                            entryContext = GuideEntryContext.SETTINGS,
                            gestureMode = PlayerGestureMode.ALWAYS,
                            expandedItemId = target,
                            onToggleItem = {},
                            listState = listState,
                            onViewportPositioned = { boundsRegistry.updateViewport(it) },
                            demoSlot = { spec, _ ->
                                GuideDemoHost(
                                    spec = spec,
                                    gestureMode = PlayerGestureMode.ALWAYS,
                                    playbackState = playbackState,
                                    onStop = { playbackState = controller.stop(it) },
                                    onReplay = { playbackState = controller.replay(it) },
                                    onAnimationFinished = { id, gen ->
                                        playbackState = controller.onAnimationFinished(id, gen)
                                    },
                                    boundsRegistry = boundsRegistry,
                                )
                            },
                        )
                    }
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(200)
        // 見出しが画面内に収まる位置へ実測ベースで移動
        scrollGuideListToItem(composeRule, testScope, listState, 1)
        assertItemBodyInComposition(composeRule, target)
        val fraction = measureDemoVisibleFraction(composeRule, target)
        assertTrue("見出しのみ可視時は 60% 未満であること: $fraction", fraction < GUIDE_DEMO_START_VISIBLE_FRACTION)
        composeRule.mainClock.advanceTimeBy(500)
        assertEquals(GuideDemoPhase.IDLE, readDemoPhaseOrNull(composeRule, target))
    }

    /**
     * ケース B（デモのみ画面外・項目残存で明示 STOPPED）、
     * ケース C（項目全体が構成離脱後に戻っても STOPPED 維持）、
     * ケース D（再表示後の明示再実演で PLAYING）。
     */
    private fun verifyScrollOffCases(themeMode: AppThemeMode) = withManualGuideClock(composeRule) {
        var dismissCount = 0
        val listState = LazyListState()
        lateinit var testScope: CoroutineScope
        val boxHeight = if (themeMode == AppThemeMode.HYPER_OS) 420.dp else 340.dp
        composeRule.setContent {
            testScope = rememberCoroutineScope()
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(baseDensity.density, fontScale = 1.6f),
                LocalGuideAnimationScaleOverride provides 1f,
            ) {
                HycoTheme(themeSettings = ThemeSettings(themeMode = themeMode)) {
                    Box(modifier = Modifier.width(640.dp).height(boxHeight)) {
                        HycoOverlayHost {
                            OperationGuideSheet(
                                visible = true,
                                entryContext = GuideEntryContext.SETTINGS,
                                gestureMode = PlayerGestureMode.ALWAYS,
                                onDismissRequest = { dismissCount++ },
                                modifier = Modifier.heightIn(max = 340.dp),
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
        composeRule.mainClock.advanceTimeBy(400L)

        // ケース B: 実測座標から「デモ本体だけ可視率約 10% (< 25%)、説明文は画面内に残存」するスクロール量を算出
        val viewport = measureListViewportBounds(composeRule)
        var currentDemo = measureDemoFrameBoundsOrNull(composeRule, target)
            ?: error("demoFrame の実測座標が取得できません")
        val targetVisiblePx = minOf(currentDemo.height, viewport.height) * 0.10f
        repeat(3) {
            val delta = (currentDemo.bottom - viewport.top) - targetVisiblePx
            if (delta <= 1f || measureDemoVisibleFraction(composeRule, target) < GUIDE_DEMO_STOP_VISIBLE_FRACTION) return@repeat
            scrollGuideListBy(composeRule, testScope, listState, delta)
            currentDemo = measureDemoFrameBoundsOrNull(composeRule, target) ?: return@repeat
        }

        assertItemBodyInComposition(composeRule, target)
        val afterPartialFraction = measureDemoVisibleFraction(composeRule, target)
        assertTrue(
            "デモ本体の可視率が停止閾値 (25%) 未満であること: $afterPartialFraction (vp=$viewport, afterDemo=$currentDemo)",
            afterPartialFraction < GUIDE_DEMO_STOP_VISIBLE_FRACTION,
        )
        advanceGuideClockUntil(composeRule, description = "項目残存のまま明示的に STOPPED になること") {
            readDemoPhaseOrNull(composeRule, target) == GuideDemoPhase.STOPPED
        }
        assertItemBodyInComposition(composeRule, target)
        assertEquals(GuideDemoPhase.STOPPED, readDemoPhaseOrNull(composeRule, target))

        // ケース C: 項目全体が画面外・Composition から外れるケースを独立検証
        scrollGuideListToItem(composeRule, testScope, listState, 6)
        composeRule.mainClock.advanceTimeBy(1_200L)
        composeRule.onNodeWithTag(OperationGuideTags.itemBody(target)).assertDoesNotExist()
        assertEquals(0, dismissCount)

        // 元の位置へ戻っても自動再開しない（静止図を維持）
        scrollGuideListToItem(composeRule, testScope, listState, 1)
        composeRule.mainClock.advanceTimeBy(800L)
        assertEquals(GuideDemoPhase.STOPPED, readDemoPhaseOrNull(composeRule, target))
        assertDemoStateLabel(composeRule, target, "静止図")
        assertDemoControlButtonText(composeRule, target, "もう一度見る")

        // ケース D: 明示的な「もう一度見る」で R01 判定を経由して PLAYING へ復帰
        val beforeD = measureDemoVisibleFraction(composeRule, target)
        val vpD = measureListViewportBounds(composeRule)
        val demoD = measureDemoFrameBoundsOrNull(composeRule, target)
        val btnD = fetchNodeBoundsOrNull(composeRule, OperationGuideTags.demoControlButton(target))
        if (beforeD < 0.1f && demoD != null) {
            val deltaToShowDemo = demoD.bottom - vpD.bottom
            val safeDelta = if (btnD != null && btnD.height > 0f) {
                minOf(deltaToShowDemo, btnD.top - vpD.top)
            } else {
                deltaToShowDemo
            }
            if (safeDelta > 1f) {
                scrollGuideListBy(composeRule, testScope, listState, safeDelta)
            }
        }
        composeRule.onNodeWithTag(OperationGuideTags.demoControlButton(target)).performClick()
        advanceGuideClockUntil(
            composeRule,
            description = "明示的な再実演で PLAYING になること",
        ) {
            readDemoPhaseOrNull(composeRule, target) == GuideDemoPhase.PLAYING
        }
        assertDemoStateLabel(composeRule, target, "再生中")
    }
}
