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
    fun `F02_F03_NAKAは互換前1秒時間窓で負startMsを保持しstartMs昇順にソートされる`() {
        val items = DanmakuLayoutEngine.buildRenderItems(
            comments = listOf(
                comment("n0", vposMs = 0L, body = "冒頭"),
                comment("n1", vposMs = 500L, body = "前半"),
                comment("u1", vposMs = 100L, body = "固定上", position = CommentPosition.UE),
            ),
            settings = DanmakuDisplaySettings(speedScale = 1.0f),
        )
        val byId = items.associateBy { it.comment.id }
        assertEquals(-1000L, byId.getValue("n0").vStartMs)
        assertEquals(3000L, byId.getValue("n0").vEndMs)
        assertEquals(-2000L, byId.getValue("n0").startMs)
        assertEquals(4000L, byId.getValue("n0").endMs)
        assertEquals(-500L, byId.getValue("n1").vStartMs)
        assertEquals(-1500L, byId.getValue("n1").startMs)
        assertEquals(100L, byId.getValue("u1").startMs)
        assertEquals(items.map { it.startMs }.sorted(), items.map { it.startMs })

        // 標準1.0x: vpos + 1000ms で画面中央を通過する
        val n10 = DanmakuLayoutEngine.buildRenderItems(listOf(comment("c", 10_000L, "あ"))).single()
        val expectedCenterX = (n10.virtualCanvasWidth - n10.textWidth) / 2f
        assertEquals(expectedCenterX, n10.calculateVirtualX(11_000L), 0.1f)
    }

    @Test
    fun `F01_vpos0の同時複数NAKAが負startMsでも複数レーンに分散する`() {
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

    @Test
    fun `FR-24a_同時1000件のUEとSHITA固定コメントが決定的に安全領域内へ配置され非満杯時は重複しない`() {
        val comments = buildThousandFixedComments()
        val settings = DanmakuDisplaySettings(areaMode = DanmakuAreaMode.AVOID_SUBTITLE)
        val (_, usableBottom) = DanmakuScaleMetrics.resolveUsableBounds(isPortraitMode = false, settings.areaMode)
        val rendered = DanmakuLayoutEngine.buildRenderItems(comments, isPortraitMode = false, settings = settings)

        assertEquals(1000, rendered.size)
        for (item in rendered) {
            assertTrue(item.virtualY >= 0f)
            assertTrue(item.virtualY + item.totalHeight <= usableBottom + 0.01f)
        }
        // 非満杯（先頭数件）は重ならず連続非重複で配置されること
        val firstUe = rendered.filter { it.comment.position == CommentPosition.UE }.take(3)
        for (idx in 0 until firstUe.lastIndex) {
            assertTrue(firstUe[idx].virtualY + firstUe[idx].totalHeight <= firstUe[idx + 1].virtualY + 0.01f)
        }
    }

    @Test
    fun `FR-24b_同時1000件の固定コメントレイアウトはウォームアップ後の中央値で高速に完了する`() {
        val comments = buildThousandFixedComments()
        val settings = DanmakuDisplaySettings(areaMode = DanmakuAreaMode.AVOID_SUBTITLE)
        repeat(2) {
            DanmakuLayoutEngine.buildRenderItems(comments, isPortraitMode = false, settings = settings)
        }
        val durationsMs = LongArray(5) {
            val startNs = System.nanoTime()
            DanmakuLayoutEngine.buildRenderItems(comments, isPortraitMode = false, settings = settings)
            (System.nanoTime() - startNs) / 1_000_000L
        }.sorted()
        val medianMs = durationsMs[durationsMs.size / 2]
        assertTrue("1000件配置の中央値が遅すぎます: ${medianMs}ms (${durationsMs.joinToString()})", medianMs < 5_000L)
    }

    private fun buildThousandFixedComments(): List<CommentItem> = buildList(1000) {
        for (i in 0 until 500) {
            val size = CommentSize.entries[i % CommentSize.entries.size]
            add(comment("ue_$i", 1_000L, body = "上$i", position = CommentPosition.UE, size = size))
            add(comment("sh_$i", 1_000L, body = "下$i", position = CommentPosition.SHITA, size = size))
        }
    }

    @Test
    fun `FR-25_自動縮小された自コメントでeffectiveTextScaleが実縮小率と一致し0_5fで頭打ちにならない`() {
        // 複数行＋横長 CA の自コメント（臨界改行＋横幅超過または単行横幅超過で実効倍率が 0.5f 未満へ縮小）
        val multiLineBody = (1..25).joinToString("\n") { "あ".repeat(60) + it }
        val longWideBody = "あ".repeat(60)
        val myMulti = CommentItem("m1", 1L, 1_000L, multiLineBody, CommentPosition.UE, CommentSize.BIG, isMyComment = true)
        val myWide = CommentItem("m2", 2L, 5_000L, longWideBody, CommentPosition.UE, CommentSize.BIG, isMyComment = true)
        val rendered = DanmakuLayoutEngine.buildRenderItems(
            listOf(myMulti, myWide),
            settings = DanmakuDisplaySettings(scale = 1.0f),
        )
        val multiMetrics = DanmakuScaleMetrics.computeTextMetrics(
            lines = multiLineBody.split("\n"),
            size = CommentSize.BIG,
            position = CommentPosition.UE,
            isPortraitMode = false,
            textScale = 1.0f,
            virtualWidth = DanmakuConfig.VIRTUAL_WIDTH,
            usableHeight = DanmakuConfig.VIRTUAL_HEIGHT,
        )
        assertTrue("実効倍率が0.5f未満まで縮小されること: ${multiMetrics.effectiveTextScale}", multiMetrics.effectiveTextScale < 0.5f)
        val rMulti = rendered.first { it.comment.id == "m1" }
        val rWide = rendered.first { it.comment.id == "m2" }
        assertEquals(multiMetrics.effectiveTextScale, rMulti.effectiveTextScale, 0.001f)
        assertTrue(rWide.effectiveTextScale < 0.5f)
        // Canvas 枠線計算も 0.5f ではなく実効倍率に連動し、極端時のみ 0.15f で下限保証
        assertEquals(0.4f, DanmakuScaleMetrics.resolveMyCommentBorderScale(1.0f, 0.4f), 0.001f)
        assertEquals(0.15f, DanmakuScaleMetrics.resolveMyCommentBorderScale(1.0f, 0.05f), 0.001f)
    }
}
