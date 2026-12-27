package com.github.stm7128.hycohyco.ui.settings

import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.domain.model.HomeTabLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M72-F3-R02 回帰テスト: 4座標（指・自動スクロール・描画・非クランプ挿入判定）の分離と
 * 境界条件（端・リスト外・大行・比較対象一時ゼロ・方向反転・プレビュー一致）を検証する。
 */
class HomeTabDragCoordinatesTest {

    private val defaultOrder = HomeTabLayout.DEFAULT_ORDER

    @Test
    fun `リスト外へ移動しても描画座標はクランプされ非クランプ中心判定で先頭・末尾へ確定し中央へ戻せる`() {
        // ビューポート高さ 200px、末尾 SHORTS は offset=110..210（一部見切れ、中心160）
        val bottomLayout = customHomeTabLayoutInfo(
            items = listOf(
                fakeHomeTabItem(2, HomeMode.FOLLOW.name, offset = 0, size = 100),
                fakeHomeTabItem(3, HomeMode.SHORTS.name, offset = 110, size = 100),
            ),
            viewportEnd = 200,
            total = defaultOrder.size,
        )
        val state = HomeTabDragState()
        val session = state.startDrag(
            mode = HomeMode.FOLLOW,
            currentOrder = defaultOrder,
            layoutInfo = bottomLayout,
            downPointerYInContainer = 50f,
            downItemTopInContainerY = 0f,
            downItemHeightPx = 100f,
        )
        // 指をリスト下端外 240px へ移動
        state.updatePointer(session, pointerYInContainer = 240f, layoutInfo = bottomLayout)
        assertEquals(240f, state.pointerInContainerY!!, 0.001f)
        // 描画上端は [0, 200 - 100 = 100] にクランプ
        assertEquals(100f, state.clampedOverlayTopY(200f), 0.001f)
        // 挿入判定中心は非クランプ (190 + 50 = 240 > SHORTS中心160) で末尾 3
        assertEquals(3, state.targetIndex)
        // 自動スクロール量は下方向最大速度で正値
        assertTrue(computeHomeTabEdgeScrollDelta(state.pointerInContainerY, 200f, 48f, 480f, 1f / 60f) > 0f)

        // 中央へ戻す（pointerY=100 → center=100 < SHORTS中心160）
        state.updatePointer(session, pointerYInContainer = 100f, layoutInfo = bottomLayout)
        assertEquals(2, state.targetIndex)

        // 上端外 -60px へ移動（描画上端は 0f、判定中心は -60f で先頭側）
        state.updatePointer(session, pointerYInContainer = -60f, layoutInfo = bottomLayout)
        assertEquals(0f, state.clampedOverlayTopY(200f), 0.001f)
        assertEquals(2, state.targetIndex) // RANKING/RECOMMEND が非可視先頭側
        assertTrue(computeHomeTabEdgeScrollDelta(state.pointerInContainerY, 200f, 48f, 480f, 1f / 60f) < 0f)

        val topLayout = customHomeTabLayoutInfo(
            items = listOf(
                fakeHomeTabItem(0, HomeMode.RECOMMEND.name, offset = 0, size = 100),
                fakeHomeTabItem(1, HomeMode.RANKING.name, offset = 110, size = 100),
            ),
            viewportEnd = 200,
            total = defaultOrder.size,
        )
        state.onViewportLayoutChanged(session, topLayout)
        assertEquals(0, state.targetIndex)
        assertEquals(HomeMode.FOLLOW to 0, state.finishDrag(session))
    }

    @Test
    fun `ドラッグ対象行がビューポートより大きい場合も破綻せず描画上端0固定で挿入先を更新できる`() {
        val giantRowLayout = customHomeTabLayoutInfo(
            items = listOf(
                fakeHomeTabItem(0, HomeMode.RECOMMEND.name, offset = 0, size = 220), // ビューポート150px超
                fakeHomeTabItem(1, HomeMode.RANKING.name, offset = 230, size = 80),
            ),
            viewportEnd = 150,
            total = defaultOrder.size,
        )
        val state = HomeTabDragState()
        val session = state.startDrag(
            mode = HomeMode.RECOMMEND,
            currentOrder = defaultOrder,
            layoutInfo = giantRowLayout,
            downPointerYInContainer = 110f,
            downItemTopInContainerY = 0f,
            downItemHeightPx = 220f,
        )
        assertEquals(0f, state.clampedOverlayTopY(150f), 0.001f)

        // 自動スクロールで RANKING が可視上部(center=40)へ来た状態でも、非クランプ中心で更新可能
        val scrolledLayout = customHomeTabLayoutInfo(
            items = listOf(
                fakeHomeTabItem(1, HomeMode.RANKING.name, offset = 0, size = 80),
                fakeHomeTabItem(2, HomeMode.FOLLOW.name, offset = 90, size = 80),
            ),
            viewportEnd = 150,
            total = defaultOrder.size,
        )
        state.updatePointer(session, pointerYInContainer = 140f, layoutInfo = scrolledLayout)
        assertEquals(0f, state.clampedOverlayTopY(150f), 0.001f)
        assertEquals(2, state.targetIndex) // RANKING(40)・FOLLOW(130) を通過
        assertEquals(HomeMode.RECOMMEND to 2, state.finishDrag(session))
    }

    @Test
    fun `可視項目が一時的にドラッグ元だけになっても元位置へジャンプせず直前の挿入先を維持する`() {
        val initialLayout = fakeHomeTabLayoutInfo(defaultOrder, itemHeight = 100, spacing = 10)
        val state = HomeTabDragState()
        val session = state.startDrag(
            mode = HomeMode.RECOMMEND,
            currentOrder = defaultOrder,
            layoutInfo = initialLayout,
            downPointerYInContainer = 50f,
            downItemTopInContainerY = 0f,
            downItemHeightPx = 100f,
        )
        state.updatePointer(session, pointerYInContainer = 290f, layoutInfo = initialLayout)
        assertEquals(2, state.targetIndex)

        // 一時的にドラッグ元 RECOMMEND のみ可視
        val onlyDraggedLayout = customHomeTabLayoutInfo(
            items = listOf(fakeHomeTabItem(0, HomeMode.RECOMMEND.name, offset = 0, size = 100)),
            viewportEnd = 100,
            total = defaultOrder.size,
        )
        state.onViewportLayoutChanged(session, onlyDraggedLayout)
        assertEquals(2, state.targetIndex)

        // 一時的に可視項目ゼロでも直前の 2 を維持
        val emptyLayout = customHomeTabLayoutInfo(emptyList(), viewportEnd = 100, total = defaultOrder.size)
        state.updatePointer(session, pointerYInContainer = 310f, layoutInfo = emptyLayout)
        assertEquals(2, state.targetIndex)
        assertEquals(HomeMode.RECOMMEND to 2, state.finishDrag(session))
    }

    @Test
    fun `可変行高とプレビュー順序と確定後順序が高速方向反転を含めて一致する`() {
        val variableLayout = customHomeTabLayoutInfo(
            items = listOf(
                fakeHomeTabItem(0, HomeMode.RECOMMEND.name, offset = 0, size = 60),   // center=30
                fakeHomeTabItem(1, HomeMode.RANKING.name, offset = 70, size = 150),   // center=145
                fakeHomeTabItem(2, HomeMode.FOLLOW.name, offset = 230, size = 70),    // center=265
                fakeHomeTabItem(3, HomeMode.SHORTS.name, offset = 310, size = 130),   // center=375
            ),
            viewportEnd = 460,
            total = defaultOrder.size,
        )
        val state = HomeTabDragState()
        val session = state.startDrag(
            mode = HomeMode.RECOMMEND,
            currentOrder = defaultOrder,
            layoutInfo = variableLayout,
            downPointerYInContainer = 30f,
            downItemTopInContainerY = 0f,
            downItemHeightPx = 60f,
        )

        // 下端へ高速移動 → 上端付近へ高速反転 → 再度中段へ移動
        state.updatePointer(session, pointerYInContainer = 400f, layoutInfo = variableLayout)
        assertEquals(3, state.targetIndex)
        state.updatePointer(session, pointerYInContainer = 10f, layoutInfo = variableLayout)
        assertEquals(0, state.targetIndex)
        state.updatePointer(session, pointerYInContainer = 200f, layoutInfo = variableLayout)
        assertEquals(1, state.targetIndex)

        val previewOrder = HomeTabLayout.reorderModes(state.startOrder, state.draggedMode!!, state.targetIndex)
        val committed = state.finishDrag(session)!!
        val committedOrder = HomeTabLayout.reorderModes(defaultOrder, committed.first, committed.second)
        assertEquals(previewOrder, committedOrder)
        assertEquals(
            listOf(HomeMode.RANKING, HomeMode.RECOMMEND, HomeMode.FOLLOW, HomeMode.SHORTS, HomeMode.TAG_WATCH),
            committedOrder,
        )
    }

    @Test
    fun `contentPaddingありのviewportStartOffset下でも自動スクロール中に指静止で挿入位置が更新される`() {
        val startOffset = -8
        val initialLayout = fakeHomeTabLayoutInfo(defaultOrder, itemHeight = 100, spacing = 10, viewportStartOffset = startOffset)
        // コンテナ座標中心: RECOMMEND=58, RANKING=168, FOLLOW=278, SHORTS=388
        val state = HomeTabDragState()
        val session = state.startDrag(
            mode = HomeMode.RECOMMEND,
            currentOrder = defaultOrder,
            layoutInfo = initialLayout,
            downPointerYInContainer = 58f,
            downItemTopInContainerY = 8f,
            downItemHeightPx = 100f,
        )
        // 指をコンテナ内 200px に固定したままリストが 100px スクロール
        state.updatePointer(session, pointerYInContainer = 200f, layoutInfo = initialLayout)
        assertEquals(1, state.targetIndex) // RANKING(168)のみ通過

        val scrolledLayout = customHomeTabLayoutInfo(
            items = listOf(
                fakeHomeTabItem(1, HomeMode.RANKING.name, offset = 10, size = 100),  // top=18, center=68
                fakeHomeTabItem(2, HomeMode.FOLLOW.name, offset = 120, size = 100),  // top=128, center=178
                fakeHomeTabItem(3, HomeMode.SHORTS.name, offset = 230, size = 100),  // top=238, center=288
            ),
            viewportStart = startOffset,
            viewportEnd = 300,
            total = defaultOrder.size,
        )
        state.onViewportLayoutChanged(session, scrolledLayout)
        // 指は 200px のまま FOLLOW(178) が通過済みになり 2 へ更新
        assertEquals(2, state.targetIndex)
        assertEquals(200f, state.pointerInContainerY!!, 0.001f)
        assertEquals(HomeMode.RECOMMEND to 2, state.finishDrag(session))
    }
}
