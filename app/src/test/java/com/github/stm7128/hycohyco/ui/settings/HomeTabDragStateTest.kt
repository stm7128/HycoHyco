package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListLayoutInfo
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
        val layoutInfo = fakeLayoutInfo(order, itemHeight = 100, spacing = 10, viewportStartOffset = -6)
        // コンテナ座標系中心: RECOMMEND=56, RANKING=166, FOLLOW=276, SHORTS=386

        val dragState = HomeTabDragState()
        val session = dragState.startDrag(HomeMode.RECOMMEND, order, layoutInfo, pointerYInContainer = 56f)
        assertTrue(session != HomeTabDragState.NO_SESSION_ID)
        assertTrue(dragState.isDragging)
        assertEquals(0, dragState.targetIndex)

        // RANKING 中心(166)未満なら 0 のまま
        dragState.updatePointer(session, pointerYInContainer = 156f, layoutInfo = layoutInfo)
        assertEquals(0, dragState.targetIndex)

        // 一気に FOLLOW(276) を越えて 296f へ高速移動 → targetIndex=2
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
        val initialLayout = customLayoutInfo(
            items = listOf(
                fakeItem(0, HomeMode.RECOMMEND.name, offset = 0, size = 100),
                fakeItem(1, HomeMode.RANKING.name, offset = 110, size = 100),
            ),
            viewportEnd = 220,
            total = order.size,
        )
        // 指を RECOMMEND 上端から 40px の位置で掴み、下端付近(190px)へ運ぶ
        val session = dragState.startDrag(HomeMode.RECOMMEND, order, initialLayout, pointerYInContainer = 40f)
        dragState.updatePointer(session, pointerYInContainer = 190f, layoutInfo = initialLayout)
        val overlayTopBeforeScroll = dragState.overlayTopInContainerY
        val centerBeforeScroll = dragState.draggedCenterInContainerY

        // 自動スクロールで RECOMMEND が visibleItemsInfo から消え、FOLLOW・SHORTS のみ表示される
        val scrolledBottomLayout = customLayoutInfo(
            items = listOf(
                fakeItem(2, HomeMode.FOLLOW.name, offset = 0, size = 100),
                fakeItem(3, HomeMode.SHORTS.name, offset = 110, size = 100),
            ),
            viewportEnd = 220,
            total = order.size,
        )
        dragState.onViewportLayoutChanged(session, scrolledBottomLayout)

        // スクロール量を指座標に加算しないため、表示位置と中心座標は一切ドリフトしない
        assertEquals(overlayTopBeforeScroll, dragState.overlayTopInContainerY, 0.001f)
        assertEquals(centerBeforeScroll!!, dragState.draggedCenterInContainerY!!, 0.001f)
        // FOLLOW(50)・SHORTS(160) を超えた先頭〜末尾 → targetIndex = 3（末尾）
        assertEquals(3, dragState.targetIndex)
        // 自動スクロール計算も破綻せず正のスクロール量を継続する
        assertTrue(
            computeHomeTabEdgeScrollDelta(
                pointerYInContainer = dragState.pointerInContainerY,
                viewportHeightPx = 220f,
                edgeZonePx = 48f,
                maxSpeedPxPerSec = 480f,
                frameDeltaSeconds = 1f / 60f,
            ) > 0f
        )

        // 方向反転して上端(20px)へ戻し、上方向スクロールで RANKING・RECOMMEND が復帰する
        dragState.updatePointer(session, pointerYInContainer = 20f, layoutInfo = scrolledBottomLayout)
        assertEquals(1, dragState.targetIndex) // RANKING はまだ非可視で先頭側のため 1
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
        val variableLayout = customLayoutInfo(
            items = listOf(
                fakeItem(0, HomeMode.RECOMMEND.name, offset = 0, size = 140), // center=70
                fakeItem(1, HomeMode.RANKING.name, offset = 150, size = 80),   // center=190
                fakeItem(2, HomeMode.FOLLOW.name, offset = 240, size = 160),   // center=320
                fakeItem(3, HomeMode.SHORTS.name, offset = 410, size = 90),    // center=455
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
        val session = dragState.startDrag(HomeMode.SHORTS, hiddenLayout.orderedModes, variableLayout, pointerYInContainer = 455f)
        // 非表示の FOLLOW(320)・RANKING(190)・RECOMMEND(70) をまたいで先頭へ
        dragState.updatePointer(session, pointerYInContainer = 40f, layoutInfo = variableLayout)
        assertEquals(0, dragState.targetIndex)
        assertEquals(HomeMode.SHORTS to 0, dragState.finishDrag(session))
    }

    @Test
    fun `取消競合・二重終了・古いセッショントークンは無視され取消直後の再ドラッグが正常に動く`() {
        val order = HomeTabLayout.DEFAULT_ORDER
        val layoutInfo = fakeLayoutInfo(order, itemHeight = 100, spacing = 10)
        val dragState = HomeTabDragState()

        val firstSession = dragState.startDrag(HomeMode.RECOMMEND, order, layoutInfo, pointerYInContainer = 50f)
        dragState.updatePointer(firstSession, pointerYInContainer = 350f, layoutInfo = layoutInfo)
        assertEquals(2, dragState.targetIndex)

        // 戻る操作による取消後は、同じ指の移動・離上では再確定されない
        dragState.cancelDrag()
        assertFalse(dragState.isDragging)
        dragState.updatePointer(firstSession, pointerYInContainer = 380f, layoutInfo = layoutInfo)
        assertFalse(dragState.isDragging)
        assertNull(dragState.finishDrag(firstSession))

        // 取消直後の再ドラッグは新トークンで開始し、古い取消通知に破壊されない
        val secondSession = dragState.startDrag(HomeMode.SHORTS, order, layoutInfo, pointerYInContainer = 380f)
        assertNotEquals(firstSession, secondSession)
        dragState.updatePointer(secondSession, pointerYInContainer = 40f, layoutInfo = layoutInfo)
        dragState.cancelDrag(firstSession) // 古い終了通知は無視される
        assertTrue(dragState.isDragging)
        assertEquals(HomeMode.SHORTS to 0, dragState.finishDrag(secondSession))
        assertNull(dragState.finishDrag(secondSession)) // 二重終了も null
    }

    @Test
    fun `自動スクロールは経過時間ベースでリフレッシュレート非依存かつ低ビューポートでも中立帯を保つ`() {
        val step60Hz = computeHomeTabEdgeScrollDelta(
            pointerYInContainer = 400f,
            viewportHeightPx = 400f,
            edgeZonePx = 48f,
            maxSpeedPxPerSec = 480f,
            frameDeltaSeconds = 1f / 60f,
        )
        val step120Hz = computeHomeTabEdgeScrollDelta(
            pointerYInContainer = 400f,
            viewportHeightPx = 400f,
            edgeZonePx = 48f,
            maxSpeedPxPerSec = 480f,
            frameDeltaSeconds = 1f / 120f,
        )
        assertEquals(step60Hz, step120Hz * 2f, 0.01f)

        // 低い横画面相当ビューポート(120px)でも中央(60px)は中立帯で 0f
        assertEquals(
            0f,
            computeHomeTabEdgeScrollDelta(
                pointerYInContainer = 60f,
                viewportHeightPx = 120f,
                edgeZonePx = 48f,
                maxSpeedPxPerSec = 480f,
                frameDeltaSeconds = 1f / 60f,
            ),
            0.001f,
        )
        // スクロールアウト済みの上側非可視行は通過済み扱い
        val visibleOnly = listOf(
            fakeItem(1, HomeMode.RANKING.name, offset = 0, size = 100),
            fakeItem(2, HomeMode.FOLLOW.name, offset = 110, size = 100),
            fakeItem(3, HomeMode.SHORTS.name, offset = 220, size = 100),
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

    private fun fakeLayoutInfo(
        order: List<HomeMode>,
        itemHeight: Int,
        spacing: Int,
        viewportStartOffset: Int = 0,
    ): LazyListLayoutInfo {
        val items = order.mapIndexed { index, mode ->
            fakeItem(index, mode.name, offset = index * (itemHeight + spacing), size = itemHeight)
        }
        return customLayoutInfo(
            items = items,
            viewportStart = viewportStartOffset,
            viewportEnd = order.size * (itemHeight + spacing) + viewportStartOffset,
            total = order.size,
        )
    }

    private fun customLayoutInfo(
        items: List<LazyListItemInfo>,
        viewportStart: Int = 0,
        viewportEnd: Int,
        total: Int,
    ): LazyListLayoutInfo {
        return object : LazyListLayoutInfo {
            override val visibleItemsInfo: List<LazyListItemInfo> = items
            override val viewportStartOffset: Int = viewportStart
            override val viewportEndOffset: Int = viewportEnd
            override val totalItemsCount: Int = total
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
