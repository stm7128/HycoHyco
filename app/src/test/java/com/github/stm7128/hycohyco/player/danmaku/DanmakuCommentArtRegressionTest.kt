package com.github.stm7128.hycohyco.player.danmaku

import com.github.stm7128.hycohyco.domain.model.CommentFork
import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.domain.model.CommentPosition
import com.github.stm7128.hycohyco.domain.model.CommentSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M80 第 3 段階: コメントアート（CA）および公式互換挙動の総合回帰テスト。
 */
class DanmakuCommentArtRegressionTest {

    @Test
    fun `full指定のueとshita複数行CAは同一vposMsでもno昇順で段組み配置される`() {
        // 入力順をあえて逆順にして安定整列（vposMs -> no）を検証する
        val ue2 = CommentItem(
            id = "ue2",
            no = 20L,
            vposMs = 1_000L,
            body = "二段目あいう\n二段目かきく",
            position = CommentPosition.UE,
            size = CommentSize.MEDIUM,
            isFull = true,
        )
        val ue1 = CommentItem(
            id = "ue1",
            no = 10L,
            vposMs = 1_000L,
            body = "一段目あいう\n一段目かきく",
            position = CommentPosition.UE,
            size = CommentSize.MEDIUM,
            isFull = true,
        )
        val sh2 = CommentItem(
            id = "sh2",
            no = 21L,
            vposMs = 1_000L,
            body = "下二段目\n下二段目",
            position = CommentPosition.SHITA,
            size = CommentSize.MEDIUM,
            isFull = true,
        )
        val sh1 = CommentItem(
            id = "sh1",
            no = 11L,
            vposMs = 1_000L,
            body = "下段目\n下段目",
            position = CommentPosition.SHITA,
            size = CommentSize.MEDIUM,
            isFull = true,
        )

        val rendered = DanmakuLayoutEngine.buildRenderItems(listOf(ue2, sh2, ue1, sh1))
        val byId = rendered.associateBy { it.comment.id }

        val rUe1 = byId.getValue("ue1")
        val rUe2 = byId.getValue("ue2")
        assertEquals(0f, rUe1.virtualY, 0.01f)
        assertEquals(rUe1.totalHeight, rUe2.virtualY, 0.01f)

        val rSh1 = byId.getValue("sh1")
        val rSh2 = byId.getValue("sh2")
        assertEquals(DanmakuConfig.VIRTUAL_HEIGHT - rSh1.totalHeight, rSh1.virtualY, 0.01f)
        assertEquals(rSh1.virtualY - rSh2.totalHeight, rSh2.virtualY, 0.01f)
    }

    @Test
    fun `臨界改行縮小ありとenderありで高さとフォントサイズが切り替わる`() {
        val body = (1..5).joinToString("\n") { "臨界行$it" }
        val resized = CommentItem(
            id = "resized",
            no = 1L,
            vposMs = 1_000L,
            body = body,
            position = CommentPosition.UE,
            size = CommentSize.MEDIUM,
            isEnder = false,
        )
        val ender = resized.copy(id = "ender", no = 2L, vposMs = 5_000L, isEnder = true)

        val byId = DanmakuLayoutEngine.buildRenderItems(listOf(resized, ender)).associateBy { it.comment.id }
        val rResized = byId.getValue("resized")
        val rEnder = byId.getValue("ender")

        assertTrue("臨界改行時は ender 時よりフォントが縮小されること", rResized.fontSize < rEnder.fontSize)
        assertTrue("臨界改行時は ender 時より合計高さが小さいこと", rResized.totalHeight < rEnder.totalHeight)
        assertEquals(DanmakuConfig.getResizedFontSize(CommentSize.MEDIUM), rResized.fontSize, 0.01f)
        assertEquals(DanmakuConfig.FONT_SIZE_MEDIUM, rEnder.fontSize, 0.01f)
    }

    @Test
    fun `bigとmediumとsmall混在のNAKAは連続Yで非衝突かつ追い越し回避される`() {
        val comments = listOf(
            CommentItem("n_small_short", 1L, 1_000L, "あ", CommentPosition.NAKA, CommentSize.SMALL),
            CommentItem("n_big_long", 2L, 1_100L, "あ".repeat(35), CommentPosition.NAKA, CommentSize.BIG),
            CommentItem("n_med", 3L, 1_100L, "中サイズ弾幕テスト", CommentPosition.NAKA, CommentSize.MEDIUM),
            CommentItem("n_small_2", 4L, 1_150L, "小サイズ弾幕テスト", CommentPosition.NAKA, CommentSize.SMALL),
        )
        val rendered = DanmakuLayoutEngine.buildRenderItems(comments)
        assertEquals(4, rendered.size)

        for (i in rendered.indices) {
            val a = rendered[i]
            assertTrue(a.virtualY >= 0f && a.virtualY + a.totalHeight <= DanmakuConfig.VIRTUAL_HEIGHT + 0.01f)
            for (j in i + 1 until rendered.size) {
                val b = rendered[j]
                val overlapsY = a.virtualY < b.virtualY + b.totalHeight - 1e-4f &&
                    b.virtualY < a.virtualY + a.totalHeight - 1e-4f
                assertFalse("${a.comment.id} と ${b.comment.id} の連続 Y が重複しないこと", overlapsY)
            }
        }
    }

    @Test
    fun `固定コメントは残存200ms以下で再利用され201ms以上で別Yへ退避する`() {
        val first = CommentItem("first", 1L, 1_000L, "先頭", CommentPosition.UE, CommentSize.MEDIUM)
        // first の endMs = 4_000L。200ms 前 = 3_800L、201ms 前 = 3_799L
        val reuseAt200 = CommentItem("reuse", 2L, 3_800L, "再利用", CommentPosition.UE, CommentSize.MEDIUM)
        val byIdReuse = DanmakuLayoutEngine.buildRenderItems(listOf(first, reuseAt200)).associateBy { it.comment.id }
        assertEquals(byIdReuse.getValue("first").virtualY, byIdReuse.getValue("reuse").virtualY, 0.01f)

        val avoidAt201 = CommentItem("avoid", 3L, 3_799L, "退避", CommentPosition.UE, CommentSize.MEDIUM)
        val byIdAvoid = DanmakuLayoutEngine.buildRenderItems(listOf(first, avoidAt201)).associateBy { it.comment.id }
        assertEquals(
            byIdAvoid.getValue("first").virtualY + byIdAvoid.getValue("first").totalHeight,
            byIdAvoid.getValue("avoid").virtualY,
            0.01f,
        )
    }

    @Test
    fun `invisibleコメントはレイアウト対象から除外される`() {
        val visible = CommentItem("vis", 1L, 1_000L, "表示")
        val invisible = CommentItem("inv", 2L, 1_000L, "非表示", isInvisible = true)

        val rendered = DanmakuLayoutEngine.buildRenderItems(listOf(visible, invisible))
        assertEquals(listOf("vis"), rendered.map { it.comment.id })
    }

    @Test
    fun `長時間コメントの表示区間と描画ソート順_startMs_forkレイヤー_noを検証する`() {
        val longNaka = CommentItem("long_naka", 10L, 1_000L, "長流", CommentPosition.NAKA, customDurationMs = 10_000L)
        val longUe = CommentItem("long_ue", 5L, 0L, "長上", CommentPosition.UE, customDurationMs = 10_000L)
        val owner = CommentItem("owner", 1L, 0L, "投稿者", CommentPosition.NAKA, fork = CommentFork.OWNER)
        val nakaNo2 = CommentItem("naka2", 2L, 1_000L, "二番", CommentPosition.NAKA)
        val nakaNo1 = CommentItem("naka1", 1L, 1_000L, "一番", CommentPosition.NAKA)
        val easyAtMinus1000 = CommentItem("easy_m1", 999L, 1_000L, "簡単", CommentPosition.NAKA, fork = CommentFork.EASY)
        val ownerAtMinus1000 = CommentItem("owner_m1", 99L, 1_000L, "投稿者同時", CommentPosition.NAKA, fork = CommentFork.OWNER)

        val rendered = DanmakuLayoutEngine.buildRenderItems(
            listOf(longUe, owner, ownerAtMinus1000, easyAtMinus1000, nakaNo2, nakaNo1, longNaka),
            settings = DanmakuDisplaySettings(speedScale = 1.0f),
        )
        val byId = rendered.associateBy { it.comment.id }

        // 16:9 NAKA @10s -> vStart=0, vEnd=11000, vStaging=-1000, vRemove=12000
        assertEquals(0L, byId.getValue("long_naka").vStartMs)
        assertEquals(11_000L, byId.getValue("long_naka").vEndMs)
        assertEquals(-1_000L, byId.getValue("long_naka").startMs)
        assertEquals(12_000L, byId.getValue("long_naka").endMs)
        // UE @10s -> 10000ms
        assertEquals(0L, byId.getValue("long_ue").startMs)
        assertEquals(10_000L, byId.getValue("long_ue").endMs)

        // startMs == -1000: OWNER (index 0 背面) -> MAIN/EASY (index 1 前面・no 昇順)
        val atMinus1000Ids = rendered.filter { it.startMs == -1_000L }.map { it.comment.id }
        assertEquals(listOf("owner_m1", "naka1", "naka2", "long_naka", "easy_m1"), atMinus1000Ids)

        // owner (vpos=0) は vStart=-1000, startMs=-2000 で先頭
        assertEquals("owner", rendered.first().comment.id)
    }

    @Test
    fun `縦型ショートモードは公式移動幅と表示時間を反映しつつ安全領域を維持する`() {
        val (top, bottom) = DanmakuScaleMetrics.resolveUsableBounds(isPortraitMode = true, DanmakuAreaMode.ALL)
        val comments = listOf(
            CommentItem("p_naka", 1L, 1_000L, "縦流れ", CommentPosition.NAKA),
            CommentItem("p_ue", 2L, 1_000L, "縦上", CommentPosition.UE),
            CommentItem("p_shita", 3L, 1_000L, "縦下", CommentPosition.SHITA),
        )
        val rendered = DanmakuLayoutEngine.buildRenderItems(comments, isPortraitMode = true)
        assertEquals(3, rendered.size)
        val byId = rendered.associateBy { it.comment.id }
        val pNaka = byId.getValue("p_naka")
        assertEquals(DanmakuConfig.PORTRAIT_FLOW_DURATION_MS, pNaka.endMs - pNaka.startMs)
        assertEquals(420.0f, pNaka.moveStartX, 0.01f)
        assertEquals(DanmakuConfig.PORTRAIT_BASE_WIDTH, pNaka.moveTravelWidth, 0.01f)
        assertEquals(DanmakuConfig.PORTRAIT_FIXED_DURATION_MS, byId.getValue("p_ue").endMs - byId.getValue("p_ue").startMs)
        assertEquals(DanmakuConfig.PORTRAIT_FIXED_DURATION_MS, byId.getValue("p_shita").endMs - byId.getValue("p_shita").startMs)
        for (item in rendered) {
            assertEquals(DanmakuConfig.PORTRAIT_VIRTUAL_WIDTH, item.virtualCanvasWidth, 0.01f)
            assertTrue(item.virtualY >= top - 0.01f)
            assertTrue(item.virtualY + item.totalHeight <= bottom + 0.01f)
        }
    }
}
