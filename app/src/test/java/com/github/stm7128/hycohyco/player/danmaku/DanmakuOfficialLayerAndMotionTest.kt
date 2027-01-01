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
 * M89 追加分: 公式 `nvpc_next` 1:1 準拠（レイヤー分離・Z 順・固定満杯非破壊・改行分割・16:9 移動 512px 外挿）の単体テスト。
 */
class DanmakuOfficialLayerAndMotionTest {

    @Test
    fun `公式layers準拠でOWNERと通常_簡単レイヤーの衝突判定が分離される`() {
        val comments = listOf(
            CommentItem("owner_ue", 1L, 1_000L, "投コメ上", CommentPosition.UE, CommentSize.BIG, fork = CommentFork.OWNER),
            CommentItem("main_ue", 2L, 1_000L, "通常上", CommentPosition.UE, CommentSize.BIG, fork = CommentFork.MAIN),
            CommentItem("easy_ue", 3L, 1_000L, "簡単上", CommentPosition.UE, CommentSize.BIG, fork = CommentFork.EASY),
            CommentItem("owner_naka", 4L, 1_000L, "投コメ流", CommentPosition.NAKA, CommentSize.MEDIUM, fork = CommentFork.OWNER),
            CommentItem("main_naka", 5L, 1_000L, "通常流", CommentPosition.NAKA, CommentSize.MEDIUM, fork = CommentFork.MAIN),
        )
        val byId = DanmakuLayoutEngine.buildRenderItems(comments).associateBy { it.comment.id }

        // index 0 (OWNER) と index 1 (MAIN/EASY) は独立レイヤーのため互いに先頭へ配置される
        assertEquals(0f, byId.getValue("owner_ue").virtualY, 0.001f)
        assertEquals(0f, byId.getValue("main_ue").virtualY, 0.001f)
        assertEquals(0f, byId.getValue("owner_naka").virtualY, 0.001f)
        assertEquals(0f, byId.getValue("main_naka").virtualY, 0.001f)

        // 同一レイヤー (index 1) 内の MAIN と EASY は衝突回避される
        assertEquals(byId.getValue("main_ue").totalHeight, byId.getValue("easy_ue").virtualY, 0.001f)
    }

    @Test
    fun `同一startMsではOWNER背面からMAIN_EASY前面のZ順およびレイヤー内no昇順で整列される`() {
        val comments = listOf(
            CommentItem("owner_2", 20L, 1_000L, "投2", CommentPosition.NAKA, fork = CommentFork.OWNER),
            CommentItem("main_2", 15L, 1_000L, "通2", CommentPosition.UE, fork = CommentFork.MAIN),
            CommentItem("easy_2", 12L, 1_000L, "簡2", CommentPosition.NAKA, fork = CommentFork.EASY),
            CommentItem("owner_1", 10L, 1_000L, "投1", CommentPosition.NAKA, fork = CommentFork.OWNER),
            CommentItem("main_1", 5L, 1_000L, "通1", CommentPosition.NAKA, fork = CommentFork.MAIN),
            CommentItem("easy_1", 2L, 1_000L, "簡1", CommentPosition.NAKA, fork = CommentFork.EASY),
        )
        val sameStart = DanmakuLayoutEngine.buildRenderItems(comments).filter { it.comment.position == CommentPosition.NAKA }
        assertEquals(
            listOf("owner_1", "owner_2", "easy_1", "main_1", "easy_2"),
            sameStart.map { it.comment.id },
        )
    }

    @Test
    fun `固定コメントのdo_while探索と満杯フォールバックは既存区間を破壊融合延長しない`() {
        val occupancies = mutableListOf(
            DanmakuCollisionPlacer.FixedOccupancy(topY = 0f, bottomY = 40f, endMs = 5_000L),
            DanmakuCollisionPlacer.FixedOccupancy(topY = 60f, bottomY = 100f, endMs = 6_000L),
        )
        // UE: 0..40 に衝突後 40..60(高さ20) に隙間があるため 40f に収まる
        val gapY = DanmakuCollisionPlacer.assignContinuousFixedY(
            startMs = 1_000L,
            endMs = 4_000L,
            totalHeight = 20f,
            occupancies = occupancies,
            isBottomUp = false,
            usableTop = 0f,
            usableBottom = 100f,
        )
        assertEquals(40f, gapY, 0.001f)

        // 0..40, 60..100, 40..60 で満杯。さらに大きい高さ 50f を追加しても既存 3 区間の topY/bottomY/endMs は不変
        val snapshot = occupancies.map { Triple(it.topY, it.bottomY, it.endMs) }
        val overflowY = DanmakuCollisionPlacer.assignContinuousFixedY(
            startMs = 1_000L,
            endMs = 9_000L,
            totalHeight = 50f,
            occupancies = occupancies,
            isBottomUp = false,
            usableTop = 0f,
            usableBottom = 100f,
            overflowSeed = 42L,
        )
        // 公式 F_ 準拠の決定論的一様分散で [0, 50] に収まり、既存区間は一切書き換えられない
        val expectedOverflowY = DanmakuCollisionPlacer.resolveOverflowY(0f, 50f, 42L)
        assertEquals(expectedOverflowY, overflowY, 0.001f)
        assertTrue(overflowY in 0f..50f)
        assertEquals(snapshot, occupancies.take(3).map { Triple(it.topY, it.bottomY, it.endMs) })
        assertEquals(4, occupancies.size)

        // 期限切れ (endMs <= 5_000) が圧縮除去され、残り区間だけで再配置される
        val afterExpireY = DanmakuCollisionPlacer.assignContinuousFixedY(
            startMs = 5_000L,
            endMs = 8_000L,
            totalHeight = 30f,
            occupancies = occupancies,
            isBottomUp = false,
            usableTop = 0f,
            usableBottom = 100f,
        )
        assertEquals(0f, afterExpireY, 0.001f)
        assertTrue(occupancies.none { it.endMs <= 5_000L })
    }

    @Test
    fun `改行コードCRLF_CR_LFの混在が公式i_準拠で分割され行末にCRが残らない`() {
        val comment = CommentItem(
            id = "eol",
            no = 1L,
            vposMs = 1_000L,
            body = "一行目\r\n二行目\r三行目\n四行目",
            position = CommentPosition.NAKA,
            size = CommentSize.MEDIUM,
        )
        val rendered = DanmakuLayoutEngine.buildRenderItems(listOf(comment)).single()
        assertEquals(listOf("一行目", "二行目", "三行目", "四行目"), rendered.lines)
        assertTrue(rendered.lines.none { '\r' in it || '\n' in it })
        val expectedWidth = DanmakuScaleMetrics.estimateLineWidth("一行目", rendered.fontSize)
        assertEquals(expectedWidth, rendered.textWidth, 0.001f)
    }

    @Test
    fun `16対9移動コメントは512px基準幅とクランプなし等速外挿および公式u衝突判定を用いる`() {
        val item = CommentItem("m16", 1L, 10_000L, "あいうえお", CommentPosition.NAKA, CommentSize.MEDIUM)
        val rendered = DanmakuLayoutEngine.buildRenderItems(listOf(item)).single()

        assertEquals(DanmakuConfig.BASE_WIDTH, rendered.moveTravelWidth, 0.001f)
        assertEquals(597.5f, rendered.moveStartX, 0.001f)
        assertEquals(9_000L, rendered.vStartMs)
        assertEquals(13_000L, rendered.vEndMs)
        assertEquals(8_000L, rendered.startMs)
        assertEquals(14_000L, rendered.endMs)

        // クランプなし外挿: 右端外(startMs) -> 基準開始(vStartMs) -> 中央(vpos+1000) -> 基準終了(vEndMs) -> 左端外(endMs)
        assertEquals(597.5f, rendered.calculateVirtualX(9_000L), 0.01f)
        assertEquals((683f - rendered.textWidth) / 2f, rendered.calculateVirtualX(11_000L), 0.01f)
        assertEquals(85.5f - rendered.textWidth, rendered.calculateVirtualX(13_000L), 0.01f)
        assertTrue(rendered.calculateVirtualX(8_000L) > DanmakuConfig.VIRTUAL_WIDTH)
        assertTrue(rendered.calculateVirtualX(14_000L) < -rendered.textWidth)

        // 公式 u(e, f) 衝突判定: 十分な間隔があれば同一 Y=0 を再利用し、短文直後の長文は別 Y へ退避
        val spaced = listOf(
            CommentItem("a", 1L, 1_000L, "短", CommentPosition.NAKA, CommentSize.MEDIUM),
            CommentItem("b", 2L, 3_000L, "短", CommentPosition.NAKA, CommentSize.MEDIUM),
        )
        val spacedItems = DanmakuLayoutEngine.buildRenderItems(spaced)
        assertEquals(0f, spacedItems[0].virtualY, 0.001f)
        assertEquals(0f, spacedItems[1].virtualY, 0.001f)

        val overtaking = listOf(
            CommentItem("short", 1L, 1_000L, "あ", CommentPosition.NAKA, CommentSize.MEDIUM),
            CommentItem("long", 2L, 1_200L, "あ".repeat(35), CommentPosition.NAKA, CommentSize.MEDIUM),
        )
        val overtakeById = DanmakuLayoutEngine.buildRenderItems(overtaking).associateBy { it.comment.id }
        assertFalse(overtakeById.getValue("short").virtualY == overtakeById.getValue("long").virtualY)
    }

    @Test
    fun `速度倍率2倍時の16対9余白時間も同比率で縮み開始終了位置が一定である`() {
        val normal = DanmakuLayoutEngine.buildRenderItems(
            listOf(CommentItem("n1", 1L, 10_000L, "速度確認")),
            settings = DanmakuDisplaySettings(speedScale = 1.0f),
        ).single()
        val fast = DanmakuLayoutEngine.buildRenderItems(
            listOf(CommentItem("n2", 2L, 10_000L, "速度確認")),
            settings = DanmakuDisplaySettings(speedScale = 2.0f),
        ).single()

        assertEquals(1_000L, normal.vStartMs - normal.startMs)
        assertEquals(1_000L, normal.endMs - normal.vEndMs)
        assertEquals(500L, fast.vStartMs - fast.startMs)
        assertEquals(500L, fast.endMs - fast.vEndMs)
        assertEquals(normal.calculateVirtualX(normal.startMs), fast.calculateVirtualX(fast.startMs), 0.05f)
        assertEquals(normal.calculateVirtualX(normal.endMs), fast.calculateVirtualX(fast.endMs), 0.05f)
    }

    @Test
    fun `満杯時は1レーン集中せず画面縦方向へ決定論的一様分散される`() {
        val burst = (1..30).map { i ->
            CommentItem("b$i", i.toLong(), 5_000L, "コメント$i", CommentPosition.NAKA, CommentSize.MEDIUM)
        }
        val firstRun = DanmakuLayoutEngine.buildRenderItems(burst)
        val secondRun = DanmakuLayoutEngine.buildRenderItems(burst)

        // 決定論的再現性
        assertEquals(firstRun.map { it.virtualY }, secondRun.map { it.virtualY })

        // 後半の溢れコメント群が 1 レーンへ集中せず複数 Y へ分散すること
        val overflowYs = firstRun.drop(13).map { it.virtualY.toInt() }.toSet()
        assertTrue("溢れコメントが複数 Y へ分散すること: $overflowYs", overflowYs.size >= 5)
    }

    @Test
    fun `動画終盤のコメントはcontentLengthMsに収まるよう前倒しされる`() {
        val nakaEnd = CommentItem("end_naka", 1L, 59_500L, "終盤流れ", CommentPosition.NAKA, CommentSize.MEDIUM)
        val ueEnd = CommentItem("end_ue", 2L, 59_000L, "終盤上固定", CommentPosition.UE, CommentSize.MEDIUM)
        val byId = DanmakuLayoutEngine.buildRenderItems(
            comments = listOf(nakaEnd, ueEnd),
            contentLengthMs = 60_000L,
        ).associateBy { it.comment.id }

        val naka = byId.getValue("end_naka")
        assertEquals(56_000L, naka.vStartMs)
        assertEquals(60_000L, naka.vEndMs)
        assertEquals(55_000L, naka.startMs)
        assertEquals(61_000L, naka.endMs)

        val ue = byId.getValue("end_ue")
        assertEquals(57_000L, ue.vStartMs)
        assertEquals(60_000L, ue.vEndMs)
        assertEquals(57_000L, ue.startMs)
        assertEquals(60_000L, ue.endMs)
    }
}
