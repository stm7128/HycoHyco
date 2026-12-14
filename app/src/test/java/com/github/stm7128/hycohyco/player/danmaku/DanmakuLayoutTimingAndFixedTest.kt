package com.github.stm7128.hycohyco.player.danmaku

import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.domain.model.CommentPosition
import com.github.stm7128.hycohyco.domain.model.CommentSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M68-4 の弾幕レイアウト（連続 Y 区間・`areaMode` 統合・互換前 1 秒時間窓・負時刻・`startMs` ソート）検証（F01〜F14）。
 */
class DanmakuLayoutTimingAndFixedTest {

    private fun comment(
        id: String,
        vposMs: Long,
        body: String = "テスト",
        position: CommentPosition = CommentPosition.NAKA,
        size: CommentSize = CommentSize.MEDIUM,
    ) = CommentItem(id = id, no = 1L, vposMs = vposMs, body = body, position = position, size = size)

    @Test
    fun `F01_F02_F03_NAKAは互換前1秒時間窓で負startMsを保持しstartMs昇順にソートされる`() {
        val items = DanmakuLayoutEngine.buildRenderItems(
            comments = listOf(
                comment("n0", vposMs = 0L, body = "冒頭"),
                comment("n1", vposMs = 500L, body = "前半"),
                comment("u1", vposMs = 100L, body = "固定上", position = CommentPosition.UE),
            ),
            settings = DanmakuDisplaySettings(speedScale = 1.0f),
        )
        val byId = items.associateBy { it.comment.id }
        assertEquals(-1000L, byId.getValue("n0").startMs)
        assertEquals(3000L, byId.getValue("n0").endMs)
        assertEquals(-500L, byId.getValue("n1").startMs)
        assertEquals(100L, byId.getValue("u1").startMs)
        assertEquals(items.map { it.startMs }.sorted(), items.map { it.startMs })

        // 標準1.0x: vpos + 1000ms で画面中央を通過する
        val n10 = DanmakuLayoutEngine.buildRenderItems(listOf(comment("c", 10_000L, "あ"))).single()
        val expectedCenterX = (n10.virtualCanvasWidth - n10.textWidth) / 2f
        assertEquals(expectedCenterX, n10.calculateVirtualX(11_000L), 0.1f)
    }

    @Test
    fun `F04_F05_vpos0の同時複数NAKAが負startMsでも複数レーンに分散する`() {
        val comments = (1..5).map { comment("n$it", vposMs = 0L, body = "コメント$it") }
        val items = DanmakuLayoutEngine.buildRenderItems(comments)
        assertEquals(5, items.map { it.virtualY }.toSet().size)
    }

    @Test
    fun `F07_F10_F14_UE同士とSHITA同士は連続Yで非重複となり期限境界で即再利用されUEとSHITAは独立に積む`() {
        val items = DanmakuLayoutEngine.buildRenderItems(
            comments = listOf(
                comment("u_big", 1_000L, position = CommentPosition.UE, size = CommentSize.BIG),
                comment("u_small", 1_000L, position = CommentPosition.UE, size = CommentSize.SMALL),
                comment("u_next", 4_000L, position = CommentPosition.UE, size = CommentSize.BIG),
                comment("s_med", 1_000L, position = CommentPosition.SHITA, size = CommentSize.MEDIUM),
                comment("s_big", 1_000L, position = CommentPosition.SHITA, size = CommentSize.BIG),
            ),
        )
        val byId = items.associateBy { it.comment.id }
        val uBig = byId.getValue("u_big")
        val uSmall = byId.getValue("u_small")
        val uNext = byId.getValue("u_next")
        assertEquals(0f, uBig.virtualY, 0.01f)
        assertEquals(uBig.totalHeight, uSmall.virtualY, 0.01f)
        // endMs(4000) == startMs(4000) で即再利用
        assertEquals(0f, uNext.virtualY, 0.01f)

        val sMed = byId.getValue("s_med")
        val sBig = byId.getValue("s_big")
        assertEquals(DanmakuConfig.VIRTUAL_HEIGHT - sMed.totalHeight, sMed.virtualY, 0.01f)
        assertEquals(sMed.virtualY - sBig.totalHeight, sBig.virtualY, 0.01f)
    }

    @Test
    fun `F11_F12_areaMode変更がlayoutKeyChangedで検知され配置境界へ統合される`() {
        val all = DanmakuDisplaySettings(areaMode = DanmakuAreaMode.ALL)
        val topHalf = DanmakuDisplaySettings(areaMode = DanmakuAreaMode.TOP_HALF)
        assertTrue(DanmakuScaleMetrics.layoutKeyChanged(all, topHalf))

        val items = DanmakuLayoutEngine.buildRenderItems(
            comments = listOf(comment("s1", 1_000L, position = CommentPosition.SHITA)),
            settings = topHalf,
        )
        val item = items.single()
        assertTrue(item.virtualY + item.totalHeight <= DanmakuConfig.VIRTUAL_HEIGHT * 0.5f + 0.01f)
    }
}
