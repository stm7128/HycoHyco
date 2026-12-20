package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.domain.model.HomeTabLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeTabDragStateTest {

    @Test
    fun `他行の中心を越えた距離に応じて挿入位置が更新され複数行移動と上下移動一致が成り立つ`() {
        val order = listOf(HomeMode.RECOMMEND, HomeMode.RANKING, HomeMode.FOLLOW, HomeMode.SHORTS)
        val layoutInfo = fakeLayoutInfo(order, itemHeight = 100, spacing = 10)
        // 各中心: RECOMMEND=50, RANKING=160, FOLLOW=270, SHORTS=380

        val dragState = HomeTabDragState()
        dragState.startDrag(HomeMode.RECOMMEND, order, layoutInfo)
        assertTrue(dragState.isDragging)
        assertEquals(0, dragState.targetIndex)

        // RANKING の中心(160)未満の移動では 0 のまま
        dragState.updateDrag(100f, layoutInfo) // center=150
        assertEquals(0, dragState.targetIndex)

        // RANKING(160) と FOLLOW(270) の中心を一気に越える高速移動 → 2番目へ
        dragState.updateDrag(140f, layoutInfo) // center=290
        assertEquals(2, dragState.targetIndex)
        assertEquals(-110f, dragState.previewDisplacementFor(HomeMode.RANKING, 110f), 0.01f)
        assertEquals(-110f, dragState.previewDisplacementFor(HomeMode.FOLLOW, 110f), 0.01f)
        assertEquals(0f, dragState.previewDisplacementFor(HomeMode.SHORTS, 110f), 0.01f)

        val result = dragState.finishDrag()
        assertFalse(dragState.isDragging)
        assertEquals(HomeMode.RECOMMEND to 2, result)

        // ドラッグ確定と「下へ」2回の移動結果が完全一致すること
        val viaDrag = HomeTabLayout.reorderModes(order, result!!.first, result.second)
        val viaButtons = HomeTabLayout.resolve(orderedModes = order)
            .moveDown(HomeMode.RECOMMEND)
            .moveDown(HomeMode.RECOMMEND)
            .orderedModes
        assertEquals(viaButtons, viaDrag)
    }

    @Test
    fun `ドラッグキャンセル時は直前の順序へ戻り端の自動スクロール方向を正しく算出する`() {
        val order = listOf(HomeMode.RECOMMEND, HomeMode.RANKING, HomeMode.FOLLOW, HomeMode.SHORTS)
        val layoutInfo = fakeLayoutInfo(order, itemHeight = 100, spacing = 10)

        val dragState = HomeTabDragState()
        dragState.startDrag(HomeMode.SHORTS, order, layoutInfo)
        dragState.updateDrag(-350f, layoutInfo) // 先頭側へ移動
        assertEquals(0, dragState.targetIndex)

        dragState.cancelDrag()
        assertFalse(dragState.isDragging)
        assertNull(dragState.finishDrag())

        // 端スクロール：上端ゾーンでは負、下端ゾーンでは正、中央では 0
        assertTrue(
            computeHomeTabEdgeScrollDelta(
                draggedCenterY = 10f,
                viewportStart = 0,
                viewportEnd = 400,
                edgeZonePx = 48f,
                maxStepPx = 12f,
            ) < 0f
        )
        assertTrue(
            computeHomeTabEdgeScrollDelta(
                draggedCenterY = 390f,
                viewportStart = 0,
                viewportEnd = 400,
                edgeZonePx = 48f,
                maxStepPx = 12f,
            ) > 0f
        )
        assertEquals(
            0f,
            computeHomeTabEdgeScrollDelta(
                draggedCenterY = 200f,
                viewportStart = 0,
                viewportEnd = 400,
                edgeZonePx = 48f,
                maxStepPx = 12f,
            ),
            0.001f,
        )
    }

    @Test
    fun `スクロールアウトした先頭行を正しく通過済みとして扱う`() {
        val order = listOf(HomeMode.RECOMMEND, HomeMode.RANKING, HomeMode.FOLLOW, HomeMode.SHORTS)
        // 先頭行 RECOMMEND がスクロールアウトし、RANKING(0..100), FOLLOW(110..210), SHORTS(220..320) が見える状態
        val visibleOnly = listOf(
            fakeItem(1, HomeMode.RANKING.name, offset = 0, size = 100),
            fakeItem(2, HomeMode.FOLLOW.name, offset = 110, size = 100),
            fakeItem(3, HomeMode.SHORTS.name, offset = 220, size = 100),
        )
        // SHORTS を上に引っ張り、RANKING(中心50) より上、ただしスクロールアウトした RECOMMEND より手前ではなく先頭候補になる境界
        val index = resolveDropTargetIndex(
            startOrder = order,
            draggedMode = HomeMode.SHORTS,
            draggedCenterY = 20f, // RANKING(50) より上 → 非可視の先頭 RECOMMEND の1つ分だけ通過済み扱いで index 1
            visibleItems = visibleOnly,
        )
        assertEquals(1, index)
    }

    private fun fakeLayoutInfo(order: List<HomeMode>, itemHeight: Int, spacing: Int): LazyListLayoutInfo {
        val items = order.mapIndexed { index, mode ->
            fakeItem(index, mode.name, offset = index * (itemHeight + spacing), size = itemHeight)
        }
        return object : LazyListLayoutInfo {
            override val visibleItemsInfo: List<LazyListItemInfo> = items
            override val viewportStartOffset: Int = 0
            override val viewportEndOffset: Int = order.size * (itemHeight + spacing)
            override val totalItemsCount: Int = order.size
        }
    }

    private fun fakeItem(index: Int, key: Any, offset: Int, size: Int): LazyListItemInfo {
        return object : LazyListItemInfo {
            override val index: Int = index
            override val key: Any = key
            override val offset: Int = offset
            override val size: Int = size
            override val contentType: Any? = null
        }
    }
}
