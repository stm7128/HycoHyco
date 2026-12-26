package com.github.stm7128.hycohyco.player.danmaku

import com.github.stm7128.hycohyco.domain.model.CommentFont
import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.domain.model.CommentPosition
import com.github.stm7128.hycohyco.domain.model.CommentSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 公式 Web プレイヤー本体（`nvpc_next`）準拠の 16:9 行高・臨界改行縮小・`ender`・`full`・計測注入テスト。
 */
class DanmakuHtml5MetricsTest {

    @Test
    fun `16対9仮想座標と公式一次式の基準サイズ・行高が一致する`() {
        assertEquals(683.0f, DanmakuConfig.VIRTUAL_WIDTH, 0.001f)
        assertEquals(384.0f, DanmakuConfig.VIRTUAL_HEIGHT, 0.001f)
        assertEquals(512.0f, DanmakuConfig.NORMAL_FIXED_WIDTH_LIMIT, 0.001f)

        assertEquals(39.3846f, DanmakuConfig.FONT_SIZE_BIG, 0.001f)
        assertEquals(27.1858f, DanmakuConfig.FONT_SIZE_MEDIUM, 0.001f)
        assertEquals(18.5060f, DanmakuConfig.FONT_SIZE_SMALL, 0.001f)

        assertEquals(45.2391f, DanmakuConfig.LINE_HEIGHT_BIG, 0.001f)
        assertEquals(28.9271f, DanmakuConfig.LINE_HEIGHT_MEDIUM, 0.001f)
        assertEquals(18.0434f, DanmakuConfig.LINE_HEIGHT_SMALL, 0.001f)
    }

    @Test
    fun `臨界改行未満は通常寸法で臨界改行以上は公式縮小寸法へ切り替わる`() {
        val cases = listOf(
            Triple(CommentSize.BIG, 2, 3),
            Triple(CommentSize.MEDIUM, 4, 5),
            Triple(CommentSize.SMALL, 6, 7),
        )
        for ((size, belowCount, atCount) in cases) {
            val below = DanmakuScaleMetrics.computeTextMetrics(
                lines = List(belowCount) { "あ" },
                size = size,
                position = CommentPosition.UE,
                isPortraitMode = false,
                textScale = 1.0f,
                virtualWidth = DanmakuConfig.VIRTUAL_WIDTH,
                usableHeight = DanmakuConfig.VIRTUAL_HEIGHT,
            )
            val atCritical = DanmakuScaleMetrics.computeTextMetrics(
                lines = List(atCount) { "あ" },
                size = size,
                position = CommentPosition.UE,
                isPortraitMode = false,
                textScale = 1.0f,
                virtualWidth = DanmakuConfig.VIRTUAL_WIDTH,
                usableHeight = DanmakuConfig.VIRTUAL_HEIGHT,
            )

            assertEquals(DanmakuConfig.getFontSize(size), below.fontSize, 0.001f)
            assertEquals(DanmakuConfig.getLineHeight(size), below.lineHeight, 0.001f)
            assertEquals(DanmakuConfig.getResizedFontSize(size), atCritical.fontSize, 0.001f)
            assertEquals(DanmakuConfig.getResizedLineHeight(size), atCritical.lineHeight, 0.001f)
            assertTrue("size=$size は臨界改行で縮小すること", atCritical.fontSize < below.fontSize)
        }
    }

    @Test
    fun `ender指定時は臨界改行縮小を無効化する`() {
        val withoutEnder = DanmakuScaleMetrics.computeTextMetrics(
            lines = List(3) { "あ" },
            size = CommentSize.BIG,
            position = CommentPosition.UE,
            isPortraitMode = false,
            textScale = 1.0f,
            virtualWidth = DanmakuConfig.VIRTUAL_WIDTH,
            usableHeight = DanmakuConfig.VIRTUAL_HEIGHT,
            isEnder = false,
        )
        val withEnder = DanmakuScaleMetrics.computeTextMetrics(
            lines = List(3) { "あ" },
            size = CommentSize.BIG,
            position = CommentPosition.UE,
            isPortraitMode = false,
            textScale = 1.0f,
            virtualWidth = DanmakuConfig.VIRTUAL_WIDTH,
            usableHeight = DanmakuConfig.VIRTUAL_HEIGHT,
            isEnder = true,
        )

        assertEquals(DanmakuConfig.getResizedFontSize(CommentSize.BIG), withoutEnder.fontSize, 0.001f)
        assertEquals(DanmakuConfig.FONT_SIZE_BIG, withEnder.fontSize, 0.001f)
        assertEquals(DanmakuConfig.LINE_HEIGHT_BIG, withEnder.lineHeight, 0.001f)
    }

    @Test
    fun `16対9固定コメントの横幅上限はfull有無で512fと683fに切り替わる`() {
        val longLine = "あ".repeat(30)
        val normal = DanmakuScaleMetrics.computeTextMetrics(
            lines = listOf(longLine),
            size = CommentSize.MEDIUM,
            position = CommentPosition.SHITA,
            isPortraitMode = false,
            textScale = 1.0f,
            virtualWidth = DanmakuConfig.VIRTUAL_WIDTH,
            usableHeight = DanmakuConfig.VIRTUAL_HEIGHT,
            isFull = false,
        )
        val full = DanmakuScaleMetrics.computeTextMetrics(
            lines = listOf(longLine),
            size = CommentSize.MEDIUM,
            position = CommentPosition.SHITA,
            isPortraitMode = false,
            textScale = 1.0f,
            virtualWidth = DanmakuConfig.VIRTUAL_WIDTH,
            usableHeight = DanmakuConfig.VIRTUAL_HEIGHT,
            isFull = true,
        )

        assertEquals(DanmakuConfig.NORMAL_FIXED_WIDTH_LIMIT, normal.textWidth, 0.05f)
        assertEquals(DanmakuConfig.VIRTUAL_WIDTH, full.textWidth, 0.05f)
        assertTrue(full.fontSize > normal.fontSize)
    }

    @Test
    fun `カスタムmeasureLineWidth注入がレイアウト計算へ反映されJVM既定Paint計測も安全にフォールバックする`() {
        val recordedFonts = mutableListOf<CommentFont>()
        val customMeasurer: (String, Float, CommentFont) -> Float = { line, fontSize, font ->
            recordedFonts.add(font)
            line.length * fontSize * 1.25f
        }
        val item = CommentItem(
            id = "c1",
            no = 1L,
            vposMs = 1_000L,
            body = "AB",
            position = CommentPosition.NAKA,
            size = CommentSize.MEDIUM,
            font = CommentFont.MINCHO,
        )
        val rendered = DanmakuLayoutEngine.buildRenderItems(
            comments = listOf(item),
            measureLineWidth = customMeasurer,
        ).single()

        assertEquals(DanmakuConfig.FONT_SIZE_MEDIUM * 2 * 1.25f, rendered.textWidth, 0.001f)
        assertTrue(recordedFonts.contains(CommentFont.MINCHO))

        val fallbackMeasurer = DanmakuTextMeasurer.createPaintLineWidthMeasurer()
        val expectedFallback = DanmakuScaleMetrics.estimateLineWidth("あA", DanmakuConfig.FONT_SIZE_MEDIUM, CommentFont.DEFONT)
        assertEquals(expectedFallback, fallbackMeasurer("あA", DanmakuConfig.FONT_SIZE_MEDIUM, CommentFont.DEFONT), 0.001f)
    }

    @Test
    fun `16対9最小フォント保護発動時はlineHeightとtotalHeightが保護後fontSizeに連動する`() {
        val lines = List(40) { "あ" }
        val metrics = DanmakuScaleMetrics.computeTextMetrics(
            lines = lines,
            size = CommentSize.MEDIUM,
            position = CommentPosition.UE,
            isPortraitMode = false,
            textScale = 1.0f,
            virtualWidth = DanmakuConfig.VIRTUAL_WIDTH,
            usableHeight = DanmakuConfig.VIRTUAL_HEIGHT,
        )

        assertEquals(DanmakuConfig.MIN_FONT_SIZE, metrics.fontSize, 0.001f)
        assertTrue(
            "最小フォント保護時も lineHeight (${metrics.lineHeight}) >= fontSize (${metrics.fontSize})",
            metrics.lineHeight >= metrics.fontSize,
        )
        assertEquals(metrics.lineHeight * lines.size, metrics.totalHeight, 0.01f)
    }
}
