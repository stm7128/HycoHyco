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
    fun `CommentFork別に衝突判定レイヤーが分離され固定と移動が相互に押し出し合わない`() {
        val comments = listOf(
            CommentItem("easy_ue", 1L, 1_000L, "簡単上", CommentPosition.UE, CommentSize.BIG, fork = CommentFork.EASY),
            CommentItem("main_ue", 2L, 1_000L, "通常上", CommentPosition.UE, CommentSize.BIG, fork = CommentFork.MAIN),
            CommentItem("owner_ue", 3L, 1_000L, "投コメ上", CommentPosition.UE, CommentSize.BIG, fork = CommentFork.OWNER),
            CommentItem("easy_naka", 4L, 1_000L, "簡単流", CommentPosition.NAKA, CommentSize.MEDIUM, fork = CommentFork.EASY),
            CommentItem("main_naka", 5L, 1_000L, "通常流", CommentPosition.NAKA, CommentSize.MEDIUM, fork = CommentFork.MAIN),
            CommentItem("owner_naka", 6L, 1_000L, "投コメ流", CommentPosition.NAKA, CommentSize.MEDIUM, fork = CommentFork.OWNER),
            CommentItem("main_ue_2", 7L, 1_000L, "通常上2", CommentPosition.UE, CommentSize.BIG, fork = CommentFork.MAIN),
        )
        val byId = DanmakuLayoutEngine.buildRenderItems(comments).associateBy { it.comment.id }

        // 別 fork の固定・移動はすべて先頭位置に重なって独立配置される
        assertEquals(0f, byId.getValue("easy_ue").virtualY, 0.001f)
        assertEquals(0f, byId.getValue("main_ue").virtualY, 0.001f)
        assertEquals(0f, byId.getValue("owner_ue").virtualY, 0.001f)
        assertEquals(0f, byId.getValue("easy_naka").virtualY, 0.001f)
        assertEquals(0f, byId.getValue("main_naka").virtualY, 0.001f)
        assertEquals(0f, byId.getValue("owner_naka").virtualY, 0.001f)

        // 同一 fork (MAIN) 同士は通常通り衝突回避される
        assertEquals(byId.getValue("main_ue").totalHeight, byId.getValue("main_ue_2").virtualY, 0.001f)
    }

    @Test
    fun `同一startMsではEASYからMAINそしてOWNERのZ順および同一レイヤー内no昇順で整列される`() {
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
            listOf("easy_1", "easy_2", "main_1", "owner_1", "owner_2"),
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
        )
        // 最速終了区間 (40..60, endMs=4_000) の topY=40f にフォールバックし、既存区間は一切書き換えられない
        assertEquals(40f, overflowY, 0.001f)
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
}
