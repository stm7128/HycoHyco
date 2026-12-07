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

    @Test
    fun `横画面時は初期中間高さ64パーセント・調整範囲42から94パーセントで算出される`() {
        val landscapeBounds = resolveSheetHeightBounds(maxHeightPx = 450f, maxWidthPx = 900f)
        assertEquals(450f * 0.42f, landscapeBounds.minHeightPx, 0.1f)
        assertEquals(450f * 0.64f, landscapeBounds.partialHeightPx, 0.1f)
        assertEquals(450f * 0.94f, landscapeBounds.expandedHeightPx, 0.1f)
    }

    @Test
    fun `画面回転時は直前の高さ比率を引き継ぎつつ新境界へクランプされる`() {
        val landscapeBounds = resolveSheetHeightBounds(maxHeightPx = 500f, maxWidthPx = 1000f)
        // 縦 1000px の 80% (800px) -> 横 500px では 400px (80%)
        val rescaled = rescaleSheetHeightOnBoundsChange(
            currentHeightPx = 800f,
            previousMaxHeightPx = 1000f,
            newMaxHeightPx = 500f,
            bounds = landscapeBounds
        )
        assertEquals(400f, rescaled, 0.1f)

        // maxHeight 不変時は比率再計算せずクランプのみ行う
        val unchanged = rescaleSheetHeightOnBoundsChange(
            currentHeightPx = 735f,
            previousMaxHeightPx = 1000f,
            newMaxHeightPx = 1000f,
            bounds = portraitBounds
        )
        assertEquals(735f, unchanged, 0.1f)
    }

    @Test
    fun `短尺シートの実高さが上限未満なら追加膨張を抑止し閉じドラッグ時はDimが減衰する`() {
        assertFalse(hasReachedIntrinsicMaxHeight(sheetHeightPx = 600f, renderedSheetHeightPx = 0f))
        assertFalse(hasReachedIntrinsicMaxHeight(sheetHeightPx = 600f, renderedSheetHeightPx = 600f))
        assertTrue(hasReachedIntrinsicMaxHeight(sheetHeightPx = 600f, renderedSheetHeightPx = 320f))

        val halfDismissedDim = resolvePartialSheetDimAlpha(
            currentHeightPx = portraitBounds.minHeightPx,
            dismissOffsetPx = portraitBounds.minHeightPx * 0.5f,
            bounds = portraitBounds
        )
        assertEquals(BASE_PARTIAL_DIM_ALPHA * 0.5f, halfDismissedDim, 0.001f)
    }

    @Test
    fun `中間域下フリック・0px境界・超過閉じオフセットが安全にクランプされる`() {
        // 中間付近 (partialHeight + tolerance 未満) から下フリックすると minHeight へスナップする
        assertEquals(
            portraitBounds.minHeightPx,
            resolveSheetTargetHeight(
                currentHeightPx = portraitBounds.partialHeightPx - 10f,
                velocityY = 800f,
                bounds = portraitBounds,
                edgeSnapTolerancePx = 24f
            ),
            0.1f
        )

        // dismissOffsetPx が minHeightPx を超過しても Dim アルファは 0f 未満にならない
        assertEquals(
            0f,
            resolvePartialSheetDimAlpha(
                currentHeightPx = portraitBounds.minHeightPx,
                dismissOffsetPx = portraitBounds.minHeightPx * 2f,
                bounds = portraitBounds
            ),
            0.001f
        )

        // maxHeight = 0f 境界でも NaN にならず minHeight 以上へ安全にクランプされる
        val zeroRescaled = rescaleSheetHeightOnBoundsChange(
            currentHeightPx = 100f,
            previousMaxHeightPx = 0f,
            newMaxHeightPx = 1000f,
            bounds = portraitBounds
        )
        assertEquals(portraitBounds.minHeightPx, zeroRescaled, 0.1f)
    }
}
