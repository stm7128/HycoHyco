package com.github.stm7128.hycohyco.ui.settings.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * スクロール座標丸めと1回限り補正判定の単体テスト。
 */
class SettingsSearchPositionTest {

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
    fun correctionPassRunsOnlyWhenDifferenceExceedsTolerance() {
        assertFalse(shouldApplyCorrectionPass(initialTargetPx = 500, currentTargetPx = 500))
        assertFalse(shouldApplyCorrectionPass(initialTargetPx = 500, currentTargetPx = 502))
        assertTrue(shouldApplyCorrectionPass(initialTargetPx = 500, currentTargetPx = 503))
        assertTrue(shouldApplyCorrectionPass(initialTargetPx = 500, currentTargetPx = 450))
    }

    @Test
    fun viewportVisibilityHandlesEndItemsAndOversizedBlocks() {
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
    }
}
