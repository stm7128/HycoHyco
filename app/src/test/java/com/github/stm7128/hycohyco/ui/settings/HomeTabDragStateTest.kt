package com.github.stm7128.hycohyco.ui.settings

import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.domain.model.HomeTabLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeTabDragStateTest {

    @Test
    fun `絶対座標で高速複数行移動できドラッグ確定と上下移動結果が一致する`() {
        val order = listOf(HomeMode.RECOMMEND, HomeMode.RANKING, HomeMode.FOLLOW, HomeMode.SHORTS)
        val layoutInfo = fakeHomeTabLayoutInfo(order, itemHeight = 100, spacing = 10, viewportStartOffset = -6)
        // コンテナ座標系中心: RECOMMEND=56, RANKING=166, FOLLOW=276, SHORTS=386

        val dragState = HomeTabDragState()
        val session = dragState.startDrag(HomeMode.RECOMMEND, order, layoutInfo, downPointerYInContainer = 56f)
        assertTrue(session != HomeTabDragState.NO_SESSION_ID)
        assertTrue(dragState.isDragging)
        assertEquals(0, dragState.targetIndex)

        dragState.updatePointer(session, pointerYInContainer = 156f, layoutInfo = layoutInfo)
        assertEquals(0, dragState.targetIndex)

        dragState.updatePointer(session, pointerYInContainer = 296f, layoutInfo = layoutInfo)
        assertEquals(2, dragState.targetIndex)
        assertEquals(-110f, dragState.previewDisplacementFor(HomeMode.RANKING, 110f), 0.01f)
        assertEquals(-110f, dragState.previewDisplacementFor(HomeMode.FOLLOW, 110f), 0.01f)
        assertEquals(0f, dragState.previewDisplacementFor(HomeMode.SHORTS, 110f), 0.01f)

        val result = dragState.finishDrag(session)
        assertFalse(dragState.isDragging)
        assertEquals(HomeMode.RECOMMEND to 2, result)

        val viaDrag = HomeTabLayout.reorderModes(order, result!!.first, result.second)
        val viaButtons = HomeTabLayout.resolve(orderedModes = order)
            .moveDown(HomeMode.RECOMMEND)
            .moveDown(HomeMode.RECOMMEND)
            .orderedModes
        assertEquals(viaButtons, viaDrag)
    }

    @Test
    fun `元の行が画面外へ消えて指位置が固定されたままスクロールしても位置が乖離せず方向反転と先頭末尾移動が動く`() {
        val order = listOf(HomeMode.RECOMMEND, HomeMode.RANKING, HomeMode.FOLLOW, HomeMode.SHORTS)
        val dragState = HomeTabDragState()
        val initialLayout = customHomeTabLayoutInfo(
            items = listOf(
                fakeHomeTabItem(0, HomeMode.RECOMMEND.name, offset = 0, size = 100),
                fakeHomeTabItem(1, HomeMode.RANKING.name, offset = 110, size = 100),
            ),
            viewportEnd = 220,
            total = order.size,
        )
        val session = dragState.startDrag(HomeMode.RECOMMEND, order, initialLayout, downPointerYInContainer = 40f)
        dragState.updatePointer(session, pointerYInContainer = 190f, layoutInfo = initialLayout)
        val overlayTopBeforeScroll = dragState.overlayTopInContainerY
        val centerBeforeScroll = dragState.draggedCenterInContainerY

        val scrolledBottomLayout = customHomeTabLayoutInfo(
            items = listOf(
                fakeHomeTabItem(2, HomeMode.FOLLOW.name, offset = 0, size = 100),
                fakeHomeTabItem(3, HomeMode.SHORTS.name, offset = 110, size = 100),
            ),
            viewportEnd = 220,
            total = order.size,
        )
        dragState.onViewportLayoutChanged(session, scrolledBottomLayout)

        assertEquals(overlayTopBeforeScroll, dragState.overlayTopInContainerY, 0.001f)
        assertEquals(centerBeforeScroll!!, dragState.draggedCenterInContainerY!!, 0.001f)
        assertEquals(3, dragState.targetIndex)
        assertTrue(
            computeHomeTabEdgeScrollDelta(
                pointerYInContainer = dragState.pointerInContainerY,
                viewportHeightPx = 220f,
                edgeZonePx = 48f,
                maxSpeedPxPerSec = 480f,
                frameDeltaSeconds = 1f / 60f,
            ) > 0f
        )

        dragState.updatePointer(session, pointerYInContainer = 20f, layoutInfo = scrolledBottomLayout)
        assertEquals(1, dragState.targetIndex)
        assertTrue(
            computeHomeTabEdgeScrollDelta(
                pointerYInContainer = dragState.pointerInContainerY,
                viewportHeightPx = 220f,
                edgeZonePx = 48f,
                maxSpeedPxPerSec = 480f,
                frameDeltaSeconds = 1f / 60f,
            ) < 0f
        )
        dragState.onViewportLayoutChanged(session, initialLayout)
        assertEquals(0, dragState.targetIndex)
        assertEquals(HomeMode.RECOMMEND to 0, dragState.finishDrag(session))
    }

    @Test
    fun `可変行高と非表示行またぎと末尾から先頭移動が正しく計算される`() {
        val order = listOf(HomeMode.RECOMMEND, HomeMode.RANKING, HomeMode.FOLLOW, HomeMode.SHORTS)
        val variableLayout = customHomeTabLayoutInfo(
            items = listOf(
                fakeHomeTabItem(0, HomeMode.RECOMMEND.name, offset = 0, size = 140),
                fakeHomeTabItem(1, HomeMode.RANKING.name, offset = 150, size = 80),
                fakeHomeTabItem(2, HomeMode.FOLLOW.name, offset = 240, size = 160),
                fakeHomeTabItem(3, HomeMode.SHORTS.name, offset = 410, size = 90),
            ),
            viewportEnd = 520,
            total = order.size,
        )
        val hiddenLayout = HomeTabLayout.resolve(
            orderedModes = order,
            hiddenModes = setOf(HomeMode.RANKING, HomeMode.FOLLOW),
            defaultHomeMode = HomeMode.RECOMMEND,
        )
        val dragState = HomeTabDragState()
        val session = dragState.startDrag(HomeMode.SHORTS, hiddenLayout.orderedModes, variableLayout, downPointerYInContainer = 455f)
        dragState.updatePointer(session, pointerYInContainer = 40f, layoutInfo = variableLayout)
        assertEquals(0, dragState.targetIndex)
        assertEquals(HomeMode.SHORTS to 0, dragState.finishDrag(session))
    }

    @Test
    fun `取消競合・二重終了・古いセッショントークンは無視され取消直後の再ドラッグが正常に動く`() {
        val order = HomeTabLayout.DEFAULT_ORDER
        val layoutInfo = fakeHomeTabLayoutInfo(order, itemHeight = 100, spacing = 10)
        val dragState = HomeTabDragState()

        val firstSession = dragState.startDrag(HomeMode.RECOMMEND, order, layoutInfo, downPointerYInContainer = 50f)
        dragState.updatePointer(firstSession, pointerYInContainer = 350f, layoutInfo = layoutInfo)
        assertEquals(2, dragState.targetIndex)

        dragState.cancelDrag()
        assertFalse(dragState.isDragging)
        dragState.updatePointer(firstSession, pointerYInContainer = 380f, layoutInfo = layoutInfo)
        assertFalse(dragState.isDragging)
        assertNull(dragState.finishDrag(firstSession))

        val secondSession = dragState.startDrag(HomeMode.SHORTS, order, layoutInfo, downPointerYInContainer = 380f)
        assertNotEquals(firstSession, secondSession)
        dragState.updatePointer(secondSession, pointerYInContainer = 40f, layoutInfo = layoutInfo)
        dragState.cancelDrag(firstSession)
        assertTrue(dragState.isDragging)
        assertEquals(HomeMode.SHORTS to 0, dragState.finishDrag(secondSession))
        assertNull(dragState.finishDrag(secondSession))
    }

    @Test
    fun `自動スクロールは経過時間ベースでリフレッシュレート非依存かつ低ビューポートでも中立帯を保つ`() {
        val step60Hz = computeHomeTabEdgeScrollDelta(400f, 400f, 48f, 480f, 1f / 60f)
        val step120Hz = computeHomeTabEdgeScrollDelta(400f, 400f, 48f, 480f, 1f / 120f)
        assertEquals(step60Hz, step120Hz * 2f, 0.01f)

        assertEquals(0f, computeHomeTabEdgeScrollDelta(60f, 120f, 48f, 480f, 1f / 60f), 0.001f)

        val visibleOnly = listOf(
            fakeHomeTabItem(1, HomeMode.RANKING.name, offset = 0, size = 100),
            fakeHomeTabItem(2, HomeMode.FOLLOW.name, offset = 110, size = 100),
            fakeHomeTabItem(3, HomeMode.SHORTS.name, offset = 220, size = 100),
        )
        assertEquals(
            1,
            resolveDropTargetIndex(
                startOrder = HomeTabLayout.DEFAULT_ORDER,
                draggedMode = HomeMode.SHORTS,
                draggedCenterY = 20f,
                visibleItems = visibleOnly,
            ),
        )
    }
}
