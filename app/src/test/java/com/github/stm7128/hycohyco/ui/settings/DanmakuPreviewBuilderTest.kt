package com.github.stm7128.hycohyco.ui.settings

import com.github.stm7128.hycohyco.domain.model.CommentFont
import com.github.stm7128.hycohyco.domain.model.CommentFork
import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.domain.model.CommentPosition
import com.github.stm7128.hycohyco.domain.model.CommentSize
import com.github.stm7128.hycohyco.player.danmaku.DanmakuDisplaySettings
import com.github.stm7128.hycohyco.player.danmaku.DanmakuRenderItem
import com.github.stm7128.hycohyco.player.danmaku.DanmakuRenderPipeline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [DanmakuPreviewBuilder] および [DanmakuPreviewPresets] の JVM 単体テスト。
 */
class DanmakuPreviewBuilderTest {

    @Test
    fun `parseCommandTokensは半角と全角空白とタブと改行を分割して空トークンを除外する`() {
        val tokens = DanmakuPreviewBuilder.parseCommandTokens(
            "  ue\u3000\u3000big\tfull\n#ff66cc\r\n  ender  ",
        )
        assertEquals(listOf("ue", "big", "full", "#ff66cc", "ender"), tokens)
        assertTrue(DanmakuPreviewBuilder.parseCommandTokens(" \u3000\t\n ").isEmpty())
    }

    @Test
    fun `toCommentItemはCommentCommandParser経由で主要属性を反映する`() {
        val entry = DanmakuPreviewEntry(
            id = 42L,
            body = "テスト本文",
            commandsText = "ue big\u3000full ender invisible @7.5 #ff66cc mincho _live 184",
            vposMs = 2_500L,
        )
        val item = DanmakuPreviewBuilder.toCommentItem(entry, index = 3)

        assertEquals("preview_42", item.id)
        assertEquals(4L, item.no)
        assertEquals(2_500L, item.vposMs)
        assertEquals("テスト本文", item.body)
        assertEquals(CommentPosition.UE, item.position)
        assertEquals(CommentSize.BIG, item.size)
        assertEquals(CommentFont.MINCHO, item.font)
        assertEquals(0xFFFF66CC.toInt(), item.colorInt)
        assertTrue(item.isFull)
        assertTrue(item.isEnder)
        assertTrue(item.isInvisible)
        assertTrue(item.isTranslucent)
        assertTrue(item.is184)
        assertEquals(7_500L, item.customDurationMs)
        assertEquals(CommentFork.MAIN, item.fork)
        assertFalse(item.isMyComment)
    }

    @Test
    fun `toCommentItemはvposMsをクランプしisOwnerとisMyCommentを反映する`() {
        val negative = DanmakuPreviewBuilder.toCommentItem(
            DanmakuPreviewEntry(
                id = 1L,
                body = "負値",
                commandsText = "",
                vposMs = -500L,
                isOwner = true,
            ),
            index = 0,
        )
        assertEquals(0L, negative.vposMs)
        assertEquals(CommentFork.OWNER, negative.fork)
        assertFalse(negative.isMyComment)

        val overflow = DanmakuPreviewBuilder.toCommentItem(
            DanmakuPreviewEntry(
                id = 2L,
                body = "上限超過",
                commandsText = "",
                vposMs = DanmakuPreviewBuilder.MAX_PREVIEW_VPOS_MS + 10_000L,
                isMyComment = true,
            ),
            index = 1,
        )
        assertEquals(DanmakuPreviewBuilder.MAX_PREVIEW_VPOS_MS, overflow.vposMs)
        assertEquals(CommentFork.MAIN, overflow.fork)
        assertTrue(overflow.isMyComment)
    }

    @Test
    fun `toCommentItemsは空文字と空白のみのエントリを除外して連番を振る`() {
        val entries = listOf(
            DanmakuPreviewEntry(id = 1L, body = "", commandsText = "", vposMs = 0L),
            DanmakuPreviewEntry(id = 2L, body = "  \u3000\n\t ", commandsText = "", vposMs = 100L),
            DanmakuPreviewEntry(id = 3L, body = "有効1", commandsText = "naka", vposMs = 200L),
            DanmakuPreviewEntry(id = 4L, body = "  前後の空白は維持  ", commandsText = "ue", vposMs = 300L),
        )
        val items = DanmakuPreviewBuilder.toCommentItems(entries)

        assertEquals(listOf("preview_3", "preview_4"), items.map { it.id })
        assertEquals(listOf(1L, 2L), items.map { it.no })
        assertEquals("  前後の空白は維持  ", items[1].body)
    }

    @Test
    fun `calculateTimelineDurationMsは空リストと長時間コメントで期待値を返す`() {
        assertEquals(
            DanmakuPreviewBuilder.DEFAULT_MIN_TIMELINE_DURATION_MS,
            DanmakuPreviewBuilder.calculateTimelineDurationMs(emptyList()),
        )
        assertEquals(
            4_000L,
            DanmakuPreviewBuilder.calculateTimelineDurationMs(emptyList(), minDurationMs = 4_000L),
        )

        val shortItem = DanmakuRenderItem(
            comment = CommentItem(id = "s", no = 1L, vposMs = 0L, body = "短"),
            lines = listOf("短"),
            startMs = 0L,
            endMs = 3_000L,
            fontSize = 20f,
            lineHeight = 24f,
            textWidth = 20f,
            totalHeight = 24f,
            virtualY = 0f,
        )
        assertEquals(6_000L, DanmakuPreviewBuilder.calculateTimelineDurationMs(listOf(shortItem)))

        val longComment = DanmakuPreviewBuilder.toCommentItem(
            DanmakuPreviewEntry(
                id = 99L,
                body = "長時間",
                commandsText = "ue @10",
                vposMs = 1_000L,
            ),
            index = 0,
        )
        val renderedLong = DanmakuRenderPipeline.buildFromFiltered(
            filteredComments = listOf(longComment),
            settings = DanmakuDisplaySettings(speedScale = 1.0f),
        )
        assertEquals(
            11_500L,
            DanmakuPreviewBuilder.calculateTimelineDurationMs(renderedLong),
        )
    }

    @Test
    fun `全4プリセットは16対9と9対16の両方で有効な描画アイテムを生成しinvisibleを除外する`() {
        assertEquals(
            listOf("basic_ca", "critical_lines", "command_showcase", "high_density"),
            DanmakuPreviewPresets.all.map { it.id },
        )

        for (preset in DanmakuPreviewPresets.all) {
            val comments = DanmakuPreviewBuilder.toCommentItems(preset.entries)
            val expectedVisibleCount = comments.count { !it.isInvisible }
            assertTrue("${preset.id} には表示対象コメントが含まれること", expectedVisibleCount > 0)

            for (isPortrait in listOf(false, true)) {
                val rendered = DanmakuRenderPipeline.buildFromFiltered(
                    filteredComments = comments,
                    settings = DanmakuDisplaySettings(),
                    isPortraitMode = isPortrait,
                )
                assertEquals(
                    "${preset.id} (portrait=$isPortrait) の描画件数が invisible 除外件数と一致すること",
                    expectedVisibleCount,
                    rendered.size,
                )
                assertTrue(rendered.none { it.comment.isInvisible })
                assertTrue(rendered.all { it.lines.isNotEmpty() && it.endMs > it.startMs })
                assertTrue(rendered.all { it.fontSize > 0f && it.lineHeight > 0f && it.totalHeight > 0f })
                val totalDurationMs = DanmakuPreviewBuilder.calculateTimelineDurationMs(rendered)
                assertTrue(totalDurationMs >= DanmakuPreviewBuilder.DEFAULT_MIN_TIMELINE_DURATION_MS)
            }
        }
    }

    @Test
    fun `command_showcaseとhigh_densityは予定された属性を含む`() {
        val showcase = DanmakuPreviewPresets.all.first { it.id == "command_showcase" }
        val showcaseComments = DanmakuPreviewBuilder.toCommentItems(showcase.entries)
        assertTrue(showcaseComments.any { it.isInvisible })
        assertTrue(showcaseComments.any { it.font == CommentFont.MINCHO })
        assertTrue(showcaseComments.any { it.customDurationMs == 6_000L })

        val density = DanmakuPreviewPresets.all.first { it.id == "high_density" }
        val densityComments = DanmakuPreviewBuilder.toCommentItems(density.entries)
        assertTrue(densityComments.any { it.fork == CommentFork.OWNER })
        assertTrue(densityComments.any { it.isMyComment })
        assertTrue(densityComments.count { it.position == CommentPosition.NAKA } >= 10)
    }
}
