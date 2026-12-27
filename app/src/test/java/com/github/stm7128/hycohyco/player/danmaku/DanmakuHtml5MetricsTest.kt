package com.github.stm7128.hycohyco.player.danmaku

import com.github.stm7128.hycohyco.domain.model.CommentFont
import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.domain.model.CommentPosition
import com.github.stm7128.hycohyco.domain.model.CommentSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 公式 Web プレイヤー本体（`nvpc_next`）準拠の 16:9・縦型ショート行高・臨界改行縮小・`ender`・`full`・表示時間・移動軌跡テスト。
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
    fun `16対9極小フォントは10px強制拡大せず安全下限1pxのみ保護しmeasureHeightで総高さを算出する`() {
        val longLine = "あ".repeat(100)
        val smallMetrics = DanmakuScaleMetrics.computeTextMetrics(
            lines = listOf(longLine),
            size = CommentSize.MEDIUM,
            position = CommentPosition.UE,
            isPortraitMode = false,
            textScale = 1.0f,
            virtualWidth = DanmakuConfig.VIRTUAL_WIDTH,
            usableHeight = DanmakuConfig.VIRTUAL_HEIGHT,
        )
        assertEquals(5.12f, smallMetrics.fontSize, 0.01f)
        assertEquals(DanmakuConfig.NORMAL_FIXED_WIDTH_LIMIT, smallMetrics.textWidth, 0.05f)
        assertEquals(smallMetrics.fontSize / DanmakuConfig.CHAR_TO_FONT_SIZE_RATIO, smallMetrics.totalHeight, 0.01f)

        val extremeLine = "あ".repeat(1000)
        val floorMetrics = DanmakuScaleMetrics.computeTextMetrics(
            lines = listOf(extremeLine),
            size = CommentSize.MEDIUM,
            position = CommentPosition.UE,
            isPortraitMode = false,
            textScale = 1.0f,
            virtualWidth = DanmakuConfig.VIRTUAL_WIDTH,
            usableHeight = DanmakuConfig.VIRTUAL_HEIGHT,
        )
        assertEquals(DanmakuConfig.MIN_FONT_SIZE, floorMetrics.fontSize, 0.001f)
        assertTrue(floorMetrics.lineHeight >= floorMetrics.fontSize)
    }

    @Test
    fun `縦型ショート仮想座標と公式G_一次式の基準サイズ・行高・表示時間が一致する`() {
        assertEquals(360.0f, DanmakuConfig.PORTRAIT_VIRTUAL_WIDTH, 0.001f)
        assertEquals(640.0f, DanmakuConfig.PORTRAIT_VIRTUAL_HEIGHT, 0.001f)
        assertEquals(480.0f, DanmakuConfig.PORTRAIT_BASE_WIDTH, 0.001f)
        assertEquals(5_000L, DanmakuConfig.PORTRAIT_FLOW_DURATION_MS)
        assertEquals(4_000L, DanmakuConfig.PORTRAIT_FIXED_DURATION_MS)

        assertEquals(46.5455f, DanmakuConfig.PORTRAIT_FONT_SIZE_BIG, 0.001f)
        assertEquals(32.0f, DanmakuConfig.PORTRAIT_FONT_SIZE_MEDIUM, 0.001f)
        assertEquals(21.7872f, DanmakuConfig.PORTRAIT_FONT_SIZE_SMALL, 0.001f)

        assertEquals(53.3778f, DanmakuConfig.PORTRAIT_LINE_HEIGHT_BIG, 0.001f)
        assertEquals(34.2857f, DanmakuConfig.PORTRAIT_LINE_HEIGHT_MEDIUM, 0.001f)
        assertEquals(21.3507f, DanmakuConfig.PORTRAIT_LINE_HEIGHT_SMALL, 0.001f)

        assertEquals(640.0f / 16.0f, DanmakuConfig.getCharSize(CommentSize.MEDIUM, isPortraitMode = true), 0.001f)
        assertTrue(
            DanmakuConfig.getResizedLineHeight(CommentSize.MEDIUM, isPortraitMode = true) <
                DanmakuConfig.PORTRAIT_LINE_HEIGHT_MEDIUM,
        )
        assertTrue(
            DanmakuConfig.getResizedFontSize(CommentSize.MEDIUM, isPortraitMode = true) <
                DanmakuConfig.PORTRAIT_FONT_SIZE_MEDIUM,
        )
    }

    @Test
    fun `縦型ショートでも臨界改行縮小・ender無効化・最小フォント保護が適用される`() {
        val cases = listOf(
            Triple(CommentSize.BIG, 2, 3),
            Triple(CommentSize.MEDIUM, 4, 5),
            Triple(CommentSize.SMALL, 6, 7),
        )
        for ((size, belowCount, atCount) in cases) {
            val below = portraitMetrics(List(belowCount) { "あ" }, size)
            val atCritical = portraitMetrics(List(atCount) { "あ" }, size)
            assertEquals(DanmakuConfig.getFontSize(size, isPortraitMode = true), below.fontSize, 0.001f)
            assertEquals(DanmakuConfig.getLineHeight(size, isPortraitMode = true), below.lineHeight, 0.001f)
            assertEquals(DanmakuConfig.getResizedFontSize(size, isPortraitMode = true), atCritical.fontSize, 0.001f)
            assertEquals(DanmakuConfig.getResizedLineHeight(size, isPortraitMode = true), atCritical.lineHeight, 0.001f)
            assertTrue("縦型 size=$size は臨界改行で縮小すること", atCritical.fontSize < below.fontSize)
        }

        val withEnder = portraitMetrics(List(3) { "あ" }, CommentSize.BIG, isEnder = true)
        assertEquals(DanmakuConfig.PORTRAIT_FONT_SIZE_BIG, withEnder.fontSize, 0.001f)
        assertEquals(DanmakuConfig.PORTRAIT_LINE_HEIGHT_BIG, withEnder.lineHeight, 0.001f)

        val denseLines = List(45) { "あ" }
        val denseMetrics = portraitMetrics(denseLines, CommentSize.MEDIUM, usableHeight = 400.0f)
        assertEquals(DanmakuConfig.getResizedFontSize(CommentSize.MEDIUM, isPortraitMode = true), denseMetrics.fontSize, 0.001f)
        val expectedCharSize = denseMetrics.fontSize / DanmakuConfig.CHAR_TO_FONT_SIZE_RATIO
        assertEquals(
            denseMetrics.lineHeight * (denseLines.size - 1) + expectedCharSize,
            denseMetrics.totalHeight,
            0.01f,
        )
    }

    @Test
    fun `縦型ショートのfull幅上限・表示時間・移動X軌跡が公式準拠である`() {
        val longLine = "あ".repeat(30)
        val normal = portraitMetrics(listOf(longLine), CommentSize.MEDIUM, CommentPosition.SHITA, isFull = false)
        val full = portraitMetrics(listOf(longLine), CommentSize.MEDIUM, CommentPosition.SHITA, isFull = true)
        assertEquals(338.4f, normal.textWidth, 0.05f)
        assertEquals(360.0f, full.textWidth, 0.05f)
        assertTrue(full.fontSize > normal.fontSize)

        assertEquals(5_000L, DanmakuScaleMetrics.resolveDurationMs(CommentPosition.NAKA, 1.0f, isPortraitMode = true))
        assertEquals(4_000L, DanmakuScaleMetrics.resolveDurationMs(CommentPosition.NAKA, 1.25f, isPortraitMode = true))
        assertEquals(11_000L, DanmakuScaleMetrics.resolveDurationMs(CommentPosition.NAKA, 1.0f, 10_000L, isPortraitMode = true))
        assertEquals(4_000L, DanmakuScaleMetrics.resolveDurationMs(CommentPosition.UE, 1.0f, isPortraitMode = true))
        assertEquals(10_000L, DanmakuScaleMetrics.resolveDurationMs(CommentPosition.SHITA, 1.0f, 10_000L, isPortraitMode = true))

        val item = CommentItem("pn", 1L, 1_000L, "縦移動", CommentPosition.NAKA, CommentSize.MEDIUM)
        val rendered = DanmakuLayoutEngine.buildRenderItems(listOf(item), isPortraitMode = true).single()
        assertEquals(0L, rendered.startMs)
        assertEquals(5_000L, rendered.endMs)
        assertEquals(420.0f, rendered.moveStartX, 0.001f)
        assertEquals(480.0f, rendered.moveTravelWidth, 0.001f)
        assertEquals(420.0f, rendered.calculateVirtualX(0L), 0.01f)
        assertEquals((360.0f - rendered.textWidth) / 2f, rendered.calculateVirtualX(2_500L), 0.01f)
        assertEquals(-60.0f - rendered.textWidth, rendered.calculateVirtualX(5_000L), 0.01f)
    }

    private fun portraitMetrics(
        lines: List<String>,
        size: CommentSize,
        position: CommentPosition = CommentPosition.UE,
        usableHeight: Float = DanmakuConfig.PORTRAIT_VIRTUAL_HEIGHT,
        isFull: Boolean = false,
        isEnder: Boolean = false,
    ): ScaledTextMetrics = DanmakuScaleMetrics.computeTextMetrics(
        lines = lines,
        size = size,
        position = position,
        isPortraitMode = true,
        textScale = 1.0f,
        virtualWidth = DanmakuConfig.PORTRAIT_VIRTUAL_WIDTH,
        usableHeight = usableHeight,
        isFull = isFull,
        isEnder = isEnder,
    )
}
