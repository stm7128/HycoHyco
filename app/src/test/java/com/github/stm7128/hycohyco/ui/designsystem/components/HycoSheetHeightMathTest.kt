package com.github.stm7128.hycohyco.ui.designsystem.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [HycoSheetHeightMath] の境界・フリー停止・フリックスナップ・Dim 算出テスト
 */
class HycoSheetHeightMathTest {

    private val portraitBounds = resolveSheetHeightBounds(maxHeightPx = 1000f, maxWidthPx = 450f)

    @Test
    fun `縦画面時は初期中間高さ60パーセント・調整範囲38から94パーセントで算出される`() {
        assertEquals(380f, portraitBounds.minHeightPx, 0.1f)
        assertEquals(600f, portraitBounds.partialHeightPx, 0.1f)
        assertEquals(940f, portraitBounds.expandedHeightPx, 0.1f)
    }

    @Test
    fun `ゆっくりドラッグして離したときは任意の中間高さでフリー停止する`() {
        val target = resolveSheetTargetHeight(
            currentHeightPx = 735f,
            velocityY = 120f,
            bounds = portraitBounds,
            edgeSnapTolerancePx = 24f
        )
        assertEquals(735f, target, 0.1f)

        val lowerTarget = resolveSheetTargetHeight(
            currentHeightPx = 490f,
            velocityY = -80f,
            bounds = portraitBounds,
            edgeSnapTolerancePx = 24f
        )
        assertEquals(490f, lowerTarget, 0.1f)
    }

    @Test
    fun `上端または下端の近傍で離したときは綺麗に端へ吸着する`() {
        assertEquals(
            portraitBounds.expandedHeightPx,
            resolveSheetTargetHeight(922f, 0f, portraitBounds, edgeSnapTolerancePx = 24f),
            0.1f
        )
        assertEquals(
            portraitBounds.minHeightPx,
            resolveSheetTargetHeight(398f, 0f, portraitBounds, edgeSnapTolerancePx = 24f),
            0.1f
        )
    }

    @Test
    fun `高速フリック時は段階的にスナップする`() {
        // 最小域から上フリックでまず初期中間高さへ
        assertEquals(
            portraitBounds.partialHeightPx,
            resolveSheetTargetHeight(450f, -800f, portraitBounds, edgeSnapTolerancePx = 24f),
            0.1f
        )
        // 中間から上フリックで最大へ
        assertEquals(
            portraitBounds.expandedHeightPx,
            resolveSheetTargetHeight(620f, -800f, portraitBounds, edgeSnapTolerancePx = 24f),
            0.1f
        )
        // 最大域から下フリックで中間高さへ
        assertEquals(
            portraitBounds.partialHeightPx,
            resolveSheetTargetHeight(820f, 800f, portraitBounds, edgeSnapTolerancePx = 24f),
            0.1f
        )
    }

    @Test
    fun `Dimアルファと閉鎖閾値判定が仕様通りに動作する`() {
        assertEquals(
            BASE_PARTIAL_DIM_ALPHA,
            resolvePartialSheetDimAlpha(portraitBounds.partialHeightPx, 0f, portraitBounds),
            0.001f
        )
        assertEquals(
            MAX_PARTIAL_DIM_ALPHA,
            resolvePartialSheetDimAlpha(portraitBounds.expandedHeightPx, 0f, portraitBounds),
            0.001f
        )
        assertTrue(shouldDismissSheetOnRelease(dismissOffsetPx = 110f, velocityY = 0f, dismissThresholdPx = 96f))
        assertTrue(shouldDismissSheetOnRelease(dismissOffsetPx = 20f, velocityY = 1300f, dismissThresholdPx = 96f))
        assertFalse(shouldDismissSheetOnRelease(dismissOffsetPx = 40f, velocityY = 200f, dismissThresholdPx = 96f))
    }
}
