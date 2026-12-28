package com.github.stm7128.hycohyco.ui.settings.search

import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * スクロール座標丸め・上部固定ヘッダーインセット差し引き・1回限り補正判定の単体テスト。
 */
class SettingsSearchPositionTest {

    private val defaultContext = SettingsAvailabilityContext(
        themeMode = AppThemeMode.HYPER_OS,
        darkThemeConfig = DarkThemeConfig.DARK,
        sdkInt = 34,
        isLoggedIn = true,
        isWatchHistorySyncReady = true,
        isAutoUpdateCheckEnabled = true,
    )

    @Test
    fun clampsTopMiddleBottomAndNonFiniteCoordinatesSafely() {
        assertEquals(0, computeSettingsScrollTargetPx(anchorTopPx = -120f, maxScrollPx = 1000))
        assertEquals(0, computeSettingsScrollTargetPx(anchorTopPx = 0f, maxScrollPx = 1000))
        assertEquals(420, computeSettingsScrollTargetPx(anchorTopPx = 419.6f, maxScrollPx = 1000))
        assertEquals(1000, computeSettingsScrollTargetPx(anchorTopPx = 1850f, maxScrollPx = 1000))
        assertEquals(0, computeSettingsScrollTargetPx(anchorTopPx = 500f, maxScrollPx = 0))
        assertEquals(0, computeSettingsScrollTargetPx(anchorTopPx = Float.NaN, maxScrollPx = 1000))
        assertEquals(0, computeSettingsScrollTargetPx(anchorTopPx = Float.POSITIVE_INFINITY, maxScrollPx = 1000))
    }

    @Test
    fun subtractsTopViewportInsetAndIgnoresInvalidInsetValues() {
        assertEquals(420, computeSettingsScrollTargetPx(anchorTopPx = 600f, maxScrollPx = 1000, topViewportInsetPx = 180f))
        assertEquals(0, computeSettingsScrollTargetPx(anchorTopPx = 120f, maxScrollPx = 1000, topViewportInsetPx = 180f))
        assertEquals(1000, computeSettingsScrollTargetPx(anchorTopPx = 1500f, maxScrollPx = 1000, topViewportInsetPx = 180f))
        assertEquals(400, computeSettingsScrollTargetPx(anchorTopPx = 400f, maxScrollPx = 1000, topViewportInsetPx = -50f))
        assertEquals(400, computeSettingsScrollTargetPx(anchorTopPx = 400f, maxScrollPx = 1000, topViewportInsetPx = Float.NaN))
    }

    @Test
    fun correctionPassRunsOnlyWhenDifferenceExceedsTolerance() {
        assertFalse(shouldApplyCorrectionPass(initialTargetPx = 500, currentTargetPx = 500))
        assertFalse(shouldApplyCorrectionPass(initialTargetPx = 500, currentTargetPx = 502))
        assertTrue(shouldApplyCorrectionPass(initialTargetPx = 500, currentTargetPx = 503))
        assertTrue(shouldApplyCorrectionPass(initialTargetPx = 500, currentTargetPx = 450))
    }

    @Test
    fun viewportVisibilityHandlesEndItemsOversizedBlocksAndTopInset() {
        // 先頭・中央・末尾の一部可視
        assertTrue(isAnchorVisibleInViewport(anchorTopPx = 0f, anchorHeightPx = 100f, scrollPx = 0, viewportHeightPx = 800))
        assertTrue(isAnchorVisibleInViewport(anchorTopPx = 750f, anchorHeightPx = 120f, scrollPx = 0, viewportHeightPx = 800))
        // 画面より高い NG 編集ブロックが画面全体を跨ぐ場合
        assertTrue(isAnchorVisibleInViewport(anchorTopPx = 200f, anchorHeightPx = 1600f, scrollPx = 500, viewportHeightPx = 800))
        // 完全に画面外
        assertFalse(isAnchorVisibleInViewport(anchorTopPx = 0f, anchorHeightPx = 100f, scrollPx = 200, viewportHeightPx = 800))
        assertFalse(isAnchorVisibleInViewport(anchorTopPx = 1200f, anchorHeightPx = 100f, scrollPx = 0, viewportHeightPx = 800))
        assertFalse(isAnchorVisibleInViewport(anchorTopPx = Float.NaN, anchorHeightPx = 100f, scrollPx = 0, viewportHeightPx = 800))
        assertFalse(isAnchorVisibleInViewport(anchorTopPx = 100f, anchorHeightPx = 100f, scrollPx = 0, viewportHeightPx = 0))

        // 上部固定ヘッダー裏に完全に隠れているアンカーは不可視と判定する
        assertFalse(
            isAnchorVisibleInViewport(
                anchorTopPx = 820f,
                anchorHeightPx = 100f,
                scrollPx = 800,
                viewportHeightPx = 900,
                topViewportInsetPx = 180f,
            )
        )
        // ヘッダー下端（800 + 180 = 980）より下へ露出していれば可視と判定する
        assertTrue(
            isAnchorVisibleInViewport(
                anchorTopPx = 820f,
                anchorHeightPx = 200f,
                scrollPx = 800,
                viewportHeightPx = 900,
                topViewportInsetPx = 180f,
            )
        )
        // インセット差し引き位置（820 - 180 = 640）へスクロール済みなら全体がヘッダー下に可視
        assertTrue(
            isAnchorVisibleInViewport(
                anchorTopPx = 820f,
                anchorHeightPx = 100f,
                scrollPx = 640,
                viewportHeightPx = 900,
                topViewportInsetPx = 180f,
            )
        )
        // インセットがビューポート高以上の異常値なら不可視
        assertFalse(
            isAnchorVisibleInViewport(
                anchorTopPx = 100f,
                anchorHeightPx = 100f,
                scrollPx = 0,
                viewportHeightPx = 160,
                topViewportInsetPx = 160f,
            )
        )
    }

    @Test
    fun executeScrollSubtractsTopInsetAndRejectsAnchorOccludedByHeader() = runTest {
        val target = SettingsSearchTarget.Item(SettingId.APP_INFO_CRASH_DIAGNOSTICS)
        val token = Any()

        // 1. サブ画面遷移中に topViewportInsetPx が 0f -> 180f へ更新されてもインセット差し引き位置へ移動する
        val holder1 = SettingsSearchStateHolder(initialContext = defaultContext)
        holder1.openSheet()
        val req1 = holder1.uiState.value.requestId
        holder1.selectTarget(target)
        holder1.onSheetDismissFinished(req1)

        var dynamicTopInset = 0f
        var frame1 = 0
        var scrollValue1 = 0
        var afterInitial1 = false
        val scrollCalls1 = mutableListOf<Int>()
        val arrived1 = executeSettingsSearchScroll(
            request = holder1.uiState.value.activeScrollRequest!!,
            getActiveRequestId = { holder1.uiState.value.activeScrollRequest?.requestId },
            hasCompetingOverlay = { false },
            getContext = { defaultContext },
            resolveSnapshot = { _, _ ->
                if (frame1 < 2) null
                else SettingsAnchorSnapshot(token = token, yPx = if (afterInitial1) 840f else 820f, heightPx = 96f)
            },
            resolveContainerHeightPx = { 900f },
            getMaxScrollPx = { 1400 },
            getScrollValuePx = { scrollValue1 },
            getViewportSizePx = { 900 },
            getTopViewportInsetPx = { dynamicTopInset },
            awaitFrame = {
                frame1++
                if (frame1 == 1) dynamicTopInset = 180f
            },
            animateScrollTo = { px ->
                scrollCalls1.add(px)
                scrollValue1 = px
                afterInitial1 = true
            },
            onArrived = holder1::onScrollArrived,
            onCancelled = holder1::onScrollCancelled,
        )

        assertTrue(arrived1)
        // 初回 820 - 180 = 640、補正パス 840 - 180 = 660
        assertEquals(listOf(640, 660), scrollCalls1)
        assertNotNull(holder1.uiState.value.highlightedTarget)

        // 2. スクロール後でもアンカーが上部固定ヘッダー裏に隠れたままなら到着扱いにせずキャンセルする
        val holder2 = SettingsSearchStateHolder(initialContext = defaultContext)
        holder2.openSheet()
        val req2 = holder2.uiState.value.requestId
        holder2.selectTarget(target)
        holder2.onSheetDismissFinished(req2)

        val arrived2 = executeSettingsSearchScroll(
            request = holder2.uiState.value.activeScrollRequest!!,
            getActiveRequestId = { holder2.uiState.value.activeScrollRequest?.requestId },
            hasCompetingOverlay = { false },
            getContext = { defaultContext },
            resolveSnapshot = { _, _ -> SettingsAnchorSnapshot(token = token, yPx = 820f, heightPx = 80f) },
            resolveContainerHeightPx = { 900f },
            getMaxScrollPx = { 1400 },
            // スクロール位置が 800 に留まり、820..900 がヘッダー区間 800..980 に完全に覆われているケース
            getScrollValuePx = { 800 },
            getViewportSizePx = { 900 },
            topViewportInsetPx = 180f,
            awaitFrame = { },
            animateScrollTo = { },
            onArrived = holder2::onScrollArrived,
            onCancelled = holder2::onScrollCancelled,
        )

        assertFalse(arrived2)
        assertNull(holder2.uiState.value.highlightedTarget)
        assertNull(holder2.uiState.value.announcement)
    }
}
