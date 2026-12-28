package com.github.stm7128.hycohyco.player.danmaku

import com.github.stm7128.hycohyco.domain.model.CommentFont
import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.domain.model.CommentPosition
import com.github.stm7128.hycohyco.domain.model.CommentSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M89: 公式 `nvpc_next` コメントレンダラー準拠の職人コメント（CA）7 項目単体テスト。
 */
class DanmakuOfficialCompatTest {

    @Test
    fun `画面100パーセント相当の複数行CAは95パーセント強制縮小されず元の寸法を維持する`() {
        // MEDIUM 13 行 + ender: lineHeight * 12 + charSize ≒ 381.11f (> 384 * 0.95 = 364.8f)
        val lines = List(13) { "あいう" }
        val metrics = DanmakuScaleMetrics.computeTextMetrics(
            lines = lines,
            size = CommentSize.MEDIUM,
            position = CommentPosition.UE,
            isPortraitMode = false,
            textScale = 1.0f,
            virtualWidth = DanmakuConfig.VIRTUAL_WIDTH,
            usableHeight = DanmakuConfig.VIRTUAL_HEIGHT,
            isEnder = true,
        )
        assertEquals(DanmakuConfig.FONT_SIZE_MEDIUM, metrics.fontSize, 0.001f)
        assertEquals(DanmakuConfig.LINE_HEIGHT_MEDIUM, metrics.lineHeight, 0.001f)
        assertTrue(
            "95% 縮小されず 364.8f を超えること: ${metrics.totalHeight}",
            metrics.totalHeight > DanmakuConfig.VIRTUAL_HEIGHT * 0.95f,
        )
    }

    @Test
    fun `臨界改行縮小後も幅超過する固定コメントは公式d補正で元サイズへratioを掛け直す`() {
        val longLines = List(5) { "あ".repeat(40) }
        val metrics = DanmakuScaleMetrics.computeTextMetrics(
            lines = longLines,
            size = CommentSize.MEDIUM,
            position = CommentPosition.UE,
            isPortraitMode = false,
            textScale = 1.0f,
            virtualWidth = DanmakuConfig.VIRTUAL_WIDTH,
            usableHeight = DanmakuConfig.VIRTUAL_HEIGHT,
            isFull = false,
            isEnder = false,
        )
        val rawTextWidth = DanmakuScaleMetrics.calculateMaxLineWidth(longLines, DanmakuConfig.FONT_SIZE_MEDIUM)
        val step1Font = DanmakuConfig.getResizedFontSize(CommentSize.MEDIUM)
        val step1Width = DanmakuScaleMetrics.calculateMaxLineWidth(longLines, step1Font)
        assertTrue("前提: 臨界改行後も幅上限 512f を超えること", step1Width > DanmakuConfig.NORMAL_FIXED_WIDTH_LIMIT)

        val expectedRatio = DanmakuConfig.NORMAL_FIXED_WIDTH_LIMIT / rawTextWidth
        assertEquals(DanmakuConfig.FONT_SIZE_MEDIUM * expectedRatio, metrics.fontSize, 0.001f)
        assertEquals(DanmakuConfig.LINE_HEIGHT_MEDIUM * expectedRatio, metrics.lineHeight, 0.001f)
        assertTrue(
            "縮小後幅が安全上限内であること: ${metrics.textWidth}",
            metrics.textWidth <= DanmakuConfig.NORMAL_FIXED_WIDTH_LIMIT + 0.1f,
        )
    }

    @Test
    fun `ender付き幅超過や臨界未満幅超過ではd補正せず幅上限へ収める`() {
        val longLines = List(5) { "あ".repeat(40) }
        val withEnder = DanmakuScaleMetrics.computeTextMetrics(
            lines = longLines,
            size = CommentSize.MEDIUM,
            position = CommentPosition.SHITA,
            isPortraitMode = false,
            textScale = 1.0f,
            virtualWidth = DanmakuConfig.VIRTUAL_WIDTH,
            usableHeight = DanmakuConfig.VIRTUAL_HEIGHT,
            isFull = false,
            isEnder = true,
        )
        assertEquals(DanmakuConfig.NORMAL_FIXED_WIDTH_LIMIT, withEnder.textWidth, 0.05f)

        val naka = DanmakuScaleMetrics.computeTextMetrics(
            lines = longLines,
            size = CommentSize.MEDIUM,
            position = CommentPosition.NAKA,
            isPortraitMode = false,
            textScale = 1.0f,
            virtualWidth = DanmakuConfig.VIRTUAL_WIDTH,
            usableHeight = DanmakuConfig.VIRTUAL_HEIGHT,
        )
        assertEquals(DanmakuConfig.getResizedFontSize(CommentSize.MEDIUM), naka.fontSize, 0.001f)
    }

    @Test
    fun `極小CAは10pxへ強制拡大されず幅上限内へ収まる`() {
        val metrics = DanmakuScaleMetrics.computeTextMetrics(
            lines = listOf("あ".repeat(80)),
            size = CommentSize.SMALL,
            position = CommentPosition.UE,
            isPortraitMode = false,
            textScale = 1.0f,
            virtualWidth = DanmakuConfig.VIRTUAL_WIDTH,
            usableHeight = DanmakuConfig.VIRTUAL_HEIGHT,
            isFull = false,
        )
        assertEquals(512.0f / 80f, metrics.fontSize, 0.01f)
        assertTrue(metrics.fontSize < 10.0f)
        assertEquals(DanmakuConfig.NORMAL_FIXED_WIDTH_LIMIT, metrics.textWidth, 0.05f)
    }

    @Test
    fun `総高さtotalHeightは単行charSize複数行lineHeight乗数加算の公式measureHeight式と一致する`() {
        val single = DanmakuScaleMetrics.computeTextMetrics(
            lines = listOf("単行"),
            size = CommentSize.MEDIUM,
            position = CommentPosition.NAKA,
            isPortraitMode = false,
            textScale = 1.0f,
            virtualWidth = DanmakuConfig.VIRTUAL_WIDTH,
            usableHeight = DanmakuConfig.VIRTUAL_HEIGHT,
        )
        assertEquals(DanmakuConfig.getCharSize(CommentSize.MEDIUM), single.totalHeight, 0.001f)

        val multi = DanmakuScaleMetrics.computeTextMetrics(
            lines = listOf("1", "2", "3", "4"),
            size = CommentSize.MEDIUM,
            position = CommentPosition.UE,
            isPortraitMode = false,
            textScale = 1.0f,
            virtualWidth = DanmakuConfig.VIRTUAL_WIDTH,
            usableHeight = DanmakuConfig.VIRTUAL_HEIGHT,
        )
        val expectedMulti = DanmakuConfig.LINE_HEIGHT_MEDIUM * 3 + DanmakuConfig.getCharSize(CommentSize.MEDIUM)
        assertEquals(expectedMulti, multi.totalHeight, 0.001f)
    }

    @Test
    fun `タブ文字は全角emスペース2文字へ置換されて幅計測と描画行に一貫反映される`() {
        val item = CommentItem(
            id = "tab1",
            no = 1L,
            vposMs = 1_000L,
            body = "A\tB\n\tC",
            position = CommentPosition.NAKA,
            size = CommentSize.MEDIUM,
        )
        val rendered = DanmakuLayoutEngine.buildRenderItems(listOf(item)).single()
        assertEquals(listOf("A\u2003\u2003B", "\u2003\u2003C"), rendered.lines)
        val expectedWidth = DanmakuScaleMetrics.estimateLineWidth("A\u2003\u2003B", rendered.fontSize)
        assertEquals(expectedWidth, rendered.textWidth, 0.001f)
    }

    @Test
    fun `defontとgothicとminchoが別フォントとして計測器へ渡される`() {
        val recorded = mutableListOf<CommentFont>()
        val measurer: (String, Float, CommentFont) -> Float = { line, fontSize, font ->
            recorded.add(font)
            DanmakuScaleMetrics.estimateLineWidth(line, fontSize, font)
        }
        val comments = listOf(
            CommentItem("f1", 1L, 1_000L, "標準", font = CommentFont.DEFONT),
            CommentItem("f2", 2L, 1_000L, "ゴシック", font = CommentFont.GOTHIC),
            CommentItem("f3", 3L, 1_000L, "明朝", font = CommentFont.MINCHO),
        )
        DanmakuLayoutEngine.buildRenderItems(comments, measureLineWidth = measurer)
        assertTrue(recorded.contains(CommentFont.DEFONT))
        assertTrue(recorded.contains(CommentFont.GOTHIC))
        assertTrue(recorded.contains(CommentFont.MINCHO))

        val fallback = DanmakuTextMeasurer.createPaintLineWidthMeasurer()
        for (font in CommentFont.entries) {
            assertEquals(
                DanmakuScaleMetrics.estimateLineWidth("あ", 20f, font),
                fallback("あ", 20f, font),
                0.001f,
            )
        }
    }

    @Test
    fun `画面高超過コメントはUE上端_SHITA下端_NAKA上下中央へ配置される`() {
        val tallBody = (1..20).joinToString("\n") { "高$it" }
        val comments = listOf(
            CommentItem("ue_tall", 1L, 1_000L, tallBody, CommentPosition.UE, CommentSize.BIG),
            CommentItem("shita_tall", 2L, 1_000L, tallBody, CommentPosition.SHITA, CommentSize.BIG),
            CommentItem("naka_tall", 3L, 1_000L, tallBody, CommentPosition.NAKA, CommentSize.BIG),
        )
        val rendered = DanmakuLayoutEngine.buildRenderItems(comments)
        val byId = rendered.associateBy { it.comment.id }

        val ue = byId.getValue("ue_tall")
        val shita = byId.getValue("shita_tall")
        val naka = byId.getValue("naka_tall")
        val usableHeight = DanmakuConfig.VIRTUAL_HEIGHT
        assertTrue("前提: totalHeight >= usableHeight", ue.totalHeight >= usableHeight)

        assertEquals(0f, ue.virtualY, 0.01f)
        assertEquals(usableHeight - shita.totalHeight, shita.virtualY, 0.01f)
        assertEquals(-(naka.totalHeight - usableHeight) / 2f, naka.virtualY, 0.01f)
    }
}
