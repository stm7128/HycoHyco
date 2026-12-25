package com.github.stm7128.hycohyco.ui.guide

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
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
 * M73-F2-R01 / R02: 手動再実演の可視率不足・部分表示・横画面低高/文字拡大・
 * 手動スクロール競合キャンセルと再操作を HyperOS / Material You 両テーマで検証する AndroidTest（端末未実行）。
 */
class OperationGuideReplayAndroidTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun hyperOsReplayFromPartialAndButtonOnlyScrollsThenPlays() {
        verifyReplayFromPartialAndButtonOnly(AppThemeMode.HYPER_OS)
    }

    @Test
    fun materialYouReplayFromPartialAndButtonOnlyScrollsThenPlays() {
        verifyReplayFromPartialAndButtonOnly(AppThemeMode.MATERIAL_YOU)
    }

    @Test
    fun hyperOsReplayInCompactLandscapeWithLargeFontAndManualInterrupt() {
        verifyCompactLandscapeAndManualInterrupt(AppThemeMode.HYPER_OS)
    }

    @Test
    fun materialYouReplayInCompactLandscapeWithLargeFontAndManualInterrupt() {
        verifyCompactLandscapeAndManualInterrupt(AppThemeMode.MATERIAL_YOU)
    }

    private fun verifyReplayFromPartialAndButtonOnly(themeMode: AppThemeMode) = withManualGuideClock(composeRule) {
        val listState = LazyListState()
        lateinit var testScope: CoroutineScope
        composeRule.setContent {
            testScope = rememberCoroutineScope()
            CompositionLocalProvider(LocalGuideAnimationScaleOverride provides 1f) {
                HycoTheme(themeSettings = ThemeSettings(themeMode = themeMode)) {
                    Box(modifier = Modifier.width(400.dp).height(360.dp)) {
                        HycoOverlayHost {
                            OperationGuideSheet(
                                visible = true,
                                entryContext = GuideEntryContext.SETTINGS,
                                gestureMode = PlayerGestureMode.ALWAYS,
                                onDismissRequest = {},
                                listState = listState,
                            )
                        }
                    }
                }
            }
        }
        composeRule.mainClock.advanceTimeBy(400)

        val target = GuideItemId.PLAYBACK_QUEUE
        scrollGuideListToItem(composeRule, testScope, listState, 4)
        composeRule.onNodeWithTag(OperationGuideTags.itemHeader(target)).performClick()
        advanceGuideClockUntil(composeRule, description = "初回自動再生開始") {
            readDemoPhaseOrNull(composeRule, target) == GuideDemoPhase.PLAYING
        }
        composeRule.mainClock.advanceTimeBy(400L)

        // 停止後に「デモ本体が約 40%（部分表示・60% 未満）」となる位置へ実測スクロール
        val stopControlBounds = fetchNodeBoundsOrNull(composeRule, OperationGuideTags.demoControlButton(target))
        val stopViewport = measureListViewportBounds(composeRule)
        composeRule.onNodeWithTag(OperationGuideTags.demoControlButton(target)).performClick()
        advanceGuideClockUntil(
            composeRule,
            description = "停止完了 (phase=${readDemoPhaseOrNull(composeRule, target)}, btn=$stopControlBounds, vp=$stopViewport)",
        ) {
            readDemoPhaseOrNull(composeRule, target) == GuideDemoPhase.STOPPED
        }
        val viewport = measureListViewportBounds(composeRule)
        val demo = measureDemoFrameBoundsOrNull(composeRule, target) ?: error("demoFrame 未測定")
        val partialDelta = demo.top - viewport.bottom + minOf(demo.height, viewport.height) * 0.40f
        scrollGuideListBy(composeRule, testScope, listState, partialDelta)
        val partialFraction = measureDemoVisibleFraction(composeRule, target)
        assertTrue("デモが部分表示であること: $partialFraction", partialFraction > 0f)
        assertTrue("部分表示 (<60%) であること: $partialFraction", partialFraction < GUIDE_DEMO_START_VISIBLE_FRACTION)
        val partialControl = fetchNodeBoundsOrNull(composeRule, OperationGuideTags.demoControlButton(target))
            ?: error("部分表示位置の再実演ボタンが取得できません")
        assertTrue("部分表示位置で再実演ボタンがビューポート内にあること",
            partialControl.bottom > viewport.top && partialControl.top < viewport.bottom)

        // 部分表示からの再実演 → 自動スクロールで 60% 以上になってから PLAYING 開始
        composeRule.onNodeWithTag(OperationGuideTags.demoControlButton(target)).performClick()
        advanceGuideClockUntil(composeRule, description = "部分表示からの再実演で PLAYING になること") {
            readDemoPhaseOrNull(composeRule, target) == GuideDemoPhase.PLAYING
        }
        assertTrue(
            "再実演開始時は 60% 以上可視であること",
            measureDemoVisibleFraction(composeRule, target) >= GUIDE_DEMO_START_VISIBLE_FRACTION,
        )

        // 停止後に「再実演ボタンだけが見える / デモ本体が画面下外」の位置へ実測スクロール
        composeRule.onNodeWithTag(OperationGuideTags.demoControlButton(target)).performClick()
        advanceGuideClockUntil(composeRule, description = "2 回目停止完了") {
            readDemoPhaseOrNull(composeRule, target) == GuideDemoPhase.STOPPED
        }
        val viewport2 = measureListViewportBounds(composeRule)
        val demo2 = measureDemoFrameBoundsOrNull(composeRule, target) ?: error("demoFrame 未測定")
        val buttonOnlyDelta = demo2.top - viewport2.bottom
        scrollGuideListBy(composeRule, testScope, listState, buttonOnlyDelta)
        val buttonOnlyFraction = measureDemoVisibleFraction(composeRule, target)
        assertTrue(
            "デモ本体が画面外側 (25% 未満) であること: $buttonOnlyFraction",
            buttonOnlyFraction < GUIDE_DEMO_STOP_VISIBLE_FRACTION,
        )
        val controlBounds = fetchNodeBoundsOrNull(composeRule, OperationGuideTags.demoControlButton(target))
            ?: error("再実演ボタンが取得できません")
        assertTrue(
            "再実演ボタンがビューポート内に表示されていること",
            controlBounds.bottom > viewport2.top && controlBounds.top < viewport2.bottom,
        )
        composeRule.onNodeWithTag(OperationGuideTags.demoControlButton(target)).performClick()
        advanceGuideClockUntil(composeRule, description = "ボタンのみ可視状態からの再実演で PLAYING になること") {
            readDemoPhaseOrNull(composeRule, target) == GuideDemoPhase.PLAYING
        }
    }

    private fun verifyCompactLandscapeAndManualInterrupt(themeMode: AppThemeMode) = withManualGuideClock(composeRule) {
        val listState = LazyListState()
        lateinit var testScope: CoroutineScope
        composeRule.setContent {
            testScope = rememberCoroutineScope()
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(baseDensity.density, fontScale = 1.6f),
                LocalGuideAnimationScaleOverride provides 1f,
            ) {
                HycoTheme(themeSettings = ThemeSettings(themeMode = themeMode)) {
                    // 横画面相当の低い表示領域＋文字サイズ拡大
                    Box(modifier = Modifier.width(640.dp).height(260.dp)) {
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
        }
        composeRule.mainClock.advanceTimeBy(400)

        val target = GuideItemId.PLAYBACK_QUEUE
        scrollGuideListToItem(composeRule, testScope, listState, 4)
        composeRule.onNodeWithTag(OperationGuideTags.itemHeader(target)).performClick()
        advanceGuideClockUntil(composeRule, description = "低高画面で PLAYING になること") {
            readDemoPhaseOrNull(composeRule, target) == GuideDemoPhase.PLAYING
        }
        composeRule.mainClock.advanceTimeBy(400L)

        // 停止 → デモ本体が画面下外・ボタンのみ可視の位置へ移動し、再実演直後に手動ドラッグ開始で中断
        var compactStopBtn = fetchNodeBoundsOrNull(composeRule, OperationGuideTags.demoControlButton(target))
        val compactVp = measureListViewportBounds(composeRule)
        if (compactStopBtn == null || compactStopBtn.height <= 0f) {
            scrollGuideListToItem(composeRule, testScope, listState, 4)
            compactStopBtn = fetchNodeBoundsOrNull(composeRule, OperationGuideTags.demoControlButton(target))
        }
        composeRule.onNodeWithTag(OperationGuideTags.demoControlButton(target)).performClick()
        advanceGuideClockUntil(
            composeRule,
            description = "停止完了 (phase=${readDemoPhaseOrNull(composeRule, target)}, btn=$compactStopBtn, vp=$compactVp)",
        ) {
            readDemoPhaseOrNull(composeRule, target) == GuideDemoPhase.STOPPED
        }
        val viewport = measureListViewportBounds(composeRule)
        val demo = measureDemoFrameBoundsOrNull(composeRule, target) ?: error("demoFrame 未測定")
        val hideBelowDelta = demo.top - viewport.bottom
        scrollGuideListBy(composeRule, testScope, listState, hideBelowDelta)

        val controlBounds = fetchNodeBoundsOrNull(composeRule, OperationGuideTags.demoControlButton(target))
            ?: error("再実演ボタンが取得できません")
        assertTrue(
            "低高画面で再実演ボタンがビューポート内にあること",
            controlBounds.bottom > viewport.top && controlBounds.top < viewport.bottom,
        )
        composeRule.onNodeWithTag(OperationGuideTags.demoControlButton(target)).performClick()
        composeRule.onNodeWithTag(OperationGuideTags.LIST).performTouchInput {
            down(center)
            moveBy(Offset(0f, 60f))
            cancel()
        }
        composeRule.mainClock.advanceTimeBy(800)
        assertEquals(GuideDemoPhase.STOPPED, readDemoPhaseOrNull(composeRule, target))

        // 再操作で正常に再実演を開始できる
        composeRule.onNodeWithTag(OperationGuideTags.demoControlButton(target)).performClick()
        advanceGuideClockUntil(composeRule, description = "中断後の再操作で PLAYING になること") {
            readDemoPhaseOrNull(composeRule, target) == GuideDemoPhase.PLAYING
        }
    }
}
