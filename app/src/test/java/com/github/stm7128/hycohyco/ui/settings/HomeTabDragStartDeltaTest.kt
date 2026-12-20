package com.github.stm7128.hycohyco.ui.settings

import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.domain.model.HomeTabLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M72-F3-R01 回帰テスト: ドラッグ開始時の DOWN 座標基準の掴み位置計算、
 * 初回移動量保持、イベント分割数非依存、レイアウト変化時の安全中止を検証する。
 */
class HomeTabDragStartDeltaTest {

    private val defaultOrder = HomeTabLayout.DEFAULT_ORDER
    // コンテナ中心: RECOMMEND=50, RANKING=160, FOLLOW=270, SHORTS=380
    private val uniformLayout = fakeHomeTabLayoutInfo(defaultOrder, itemHeight = 100, spacing = 10)

    @Test
    fun `DOWN後の単発MOVEで隣項目および複数項目を越えてUPしても初回移動量を失わず確定する`() {
        val singleNeighborState = HomeTabDragState()
        val s1 = singleNeighborState.startDrag(
            mode = HomeMode.RECOMMEND,
            currentOrder = defaultOrder,
            layoutInfo = uniformLayout,
            downPointerYInContainer = 50f,
            currentPointerYInContainer = 180f, // 1回の移動で RANKING 中心(160)を越える
            downItemTopInContainerY = 0f,
            downItemHeightPx = 100f,
        )
        assertEquals(1, singleNeighborState.targetIndex)
        assertEquals(130f, singleNeighborState.overlayTopInContainerY, 0.001f)
        assertEquals(HomeMode.RECOMMEND to 1, singleNeighborState.finishDrag(s1))

        val singleMultiState = HomeTabDragState()
        val s2 = singleMultiState.startDrag(
            mode = HomeMode.RECOMMEND,
            currentOrder = defaultOrder,
            layoutInfo = uniformLayout,
            downPointerYInContainer = 50f,
            currentPointerYInContainer = 400f, // 1回の移動で末尾 SHORTS 中心(380)まで越える
            downItemTopInContainerY = 0f,
            downItemHeightPx = 100f,
        )
        assertEquals(3, singleMultiState.targetIndex)
        assertEquals(350f, singleMultiState.overlayTopInContainerY, 0.001f)
        assertEquals(HomeMode.RECOMMEND to 3, singleMultiState.finishDrag(s2))
    }

    @Test
    fun `同じ開始点と終了点なら上下両方向でイベント分割数に関わらず同じ最終位置と相対位置になる`() {
        val splitCounts = listOf(1, 2, 5, 20)
        // 下方向: RECOMMEND(50) → 290 (FOLLOW 中心270を越えて targetIndex=2)
        val downResults = splitCounts.map { steps ->
            runLinearDrag(HomeMode.RECOMMEND, startY = 50f, endY = 290f, steps = steps)
        }
        downResults.forEach { (result, finalOverlayTop) ->
            assertEquals(HomeMode.RECOMMEND to 2, result)
            assertEquals(240f, finalOverlayTop, 0.01f)
        }

        // 上方向: SHORTS(380) → 40 (RECOMMEND 中心50を越えて targetIndex=0)
        val upResults = splitCounts.map { steps ->
            runLinearDrag(HomeMode.SHORTS, startY = 380f, endY = 40f, steps = steps)
        }
        upResults.forEach { (result, finalOverlayTop) ->
            assertEquals(HomeMode.SHORTS to 0, result)
            assertEquals(-10f, finalOverlayTop, 0.01f)
        }
    }

    @Test
    fun `行の上部・中央・下部どこを掴んでも指とオーバーレイの相対位置が維持される`() {
        // RANKING は top=110, height=100, center=160
        val grabOffsets = listOf(10f, 50f, 90f)
        for (grabOffset in grabOffsets) {
            val downY = 110f + grabOffset
            val state = HomeTabDragState()
            val session = state.startDrag(
                mode = HomeMode.RANKING,
                currentOrder = defaultOrder,
                layoutInfo = uniformLayout,
                downPointerYInContainer = downY,
                currentPointerYInContainer = downY + 130f, // 中心が 160+130=290 → FOLLOW(270)を越え target=2
                downItemTopInContainerY = 110f,
                downItemHeightPx = 100f,
            )
            assertEquals(grabOffset, state.pointerInContainerY!! - state.overlayTopInContainerY, 0.001f)
            assertEquals(2, state.targetIndex)

            val movedY = downY - 120f // 中心が 160-120=40 → RECOMMEND(50)を越え target=0
            state.updatePointer(session, pointerYInContainer = movedY, layoutInfo = uniformLayout)
            assertEquals(grabOffset, state.pointerInContainerY!! - state.overlayTopInContainerY, 0.001f)
            assertEquals(0, state.targetIndex)
            assertEquals(HomeMode.RANKING to 0, state.finishDrag(session))
        }
    }

    @Test
    fun `DOWNから開始までに対象行が画面外へ消えた場合は誤った対象を動かさず開始しない`() {
        val scrolledLayout = customHomeTabLayoutInfo(
            items = listOf(
                fakeHomeTabItem(2, HomeMode.FOLLOW.name, offset = 0, size = 100),
                fakeHomeTabItem(3, HomeMode.SHORTS.name, offset = 110, size = 100),
            ),
            viewportEnd = 220,
            total = defaultOrder.size,
        )
        val state = HomeTabDragState()
        val session = state.startDrag(
            mode = HomeMode.RECOMMEND,
            currentOrder = defaultOrder,
            layoutInfo = scrolledLayout,
            downPointerYInContainer = 40f,
            currentPointerYInContainer = 100f,
            downItemTopInContainerY = 0f,
            downItemHeightPx = 100f,
        )
        assertEquals(HomeTabDragState.NO_SESSION_ID, session)
        assertFalse(state.isDragging)
    }

    @Test
    fun `DOWNから開始までに高さが変わっても掴み位置は現在高さへ安全にクランプされ開始直後キャンセルでも確定しない`() {
        val shrunkLayout = customHomeTabLayoutInfo(
            items = listOf(
                fakeHomeTabItem(0, HomeMode.RECOMMEND.name, offset = 0, size = 60),
                fakeHomeTabItem(1, HomeMode.RANKING.name, offset = 70, size = 100),
            ),
            viewportEnd = 220,
            total = defaultOrder.size,
        )
        val state = HomeTabDragState()
        val session = state.startDrag(
            mode = HomeMode.RECOMMEND,
            currentOrder = defaultOrder,
            layoutInfo = shrunkLayout,
            downPointerYInContainer = 90f, // 元高さ 100px の下部を掴んだ
            currentPointerYInContainer = 120f,
            downItemTopInContainerY = 0f,
            downItemHeightPx = 100f,
        )
        assertTrue(session != HomeTabDragState.NO_SESSION_ID)
        // 現在高さ 60px にクランプされたため pointer - overlayTop == 60f
        assertEquals(60f, state.pointerInContainerY!! - state.overlayTopInContainerY, 0.001f)

        // 開始直後のキャンセルは UP 相当の finishDrag でも再確定しない
        state.cancelDrag(session)
        assertFalse(state.isDragging)
        assertNull(state.finishDrag(session))
    }

    @Test
    fun `UP時の座標が直前MOVEと異なる場合でも最終座標を反映して確定できる`() {
        val state = HomeTabDragState()
        val session = state.startDrag(
            mode = HomeMode.RECOMMEND,
            currentOrder = defaultOrder,
            layoutInfo = uniformLayout,
            downPointerYInContainer = 50f,
            currentPointerYInContainer = 100f,
            downItemTopInContainerY = 0f,
            downItemHeightPx = 100f,
        )
        assertEquals(0, state.targetIndex)
        // UP 直前に別座標 300f へ移動してそのまま離上する経路
        state.updatePointer(session, pointerYInContainer = 300f, layoutInfo = uniformLayout)
        assertEquals(HomeMode.RECOMMEND to 2, state.finishDrag(session))
    }

    private fun runLinearDrag(
        mode: HomeMode,
        startY: Float,
        endY: Float,
        steps: Int,
    ): Pair<Pair<HomeMode, Int>?, Float> {
        val state = HomeTabDragState()
        val itemTop = uniformLayout.visibleItemsInfo.first { resolveHomeModeKey(it.key) == mode }.offset.toFloat()
        val firstMoveY = startY + (endY - startY) / steps
        val session = state.startDrag(
            mode = mode,
            currentOrder = defaultOrder,
            layoutInfo = uniformLayout,
            downPointerYInContainer = startY,
            currentPointerYInContainer = firstMoveY,
            downItemTopInContainerY = itemTop,
            downItemHeightPx = 100f,
        )
        for (i in 2..steps) {
            val y = startY + (endY - startY) * i / steps
            state.updatePointer(session, pointerYInContainer = y, layoutInfo = uniformLayout)
        }
        val overlayTop = state.overlayTopInContainerY
        return state.finishDrag(session) to overlayTop
    }
}
