package com.github.stm7128.hycohyco.ui.player

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import org.junit.Assert.assertEquals
import org.junit.Test

class DescriptionLinkParserTest {
    @Test
    fun seriesLinkUsesOneInternalAction() {
        val input = "https://www.nicovideo.jp/series/345"
        val result = DescriptionLinkParser.parseDescription(input, DescriptionLinkHandlers(), Color.Blue)
        assertEquals(listOf("series:345"), result.getLinkAnnotations(0, result.length).map {
            (it.item as LinkAnnotation.Clickable).tag
        })
    }

    @Test
    fun otherHostSeriesPathRemainsAnExternalLink() {
        val input = "https://example.org/series/345"
        val result = DescriptionLinkParser.parseDescription(input, DescriptionLinkHandlers(), Color.Blue)
        assertEquals(listOf("url:$input"), result.getLinkAnnotations(0, result.length).map {
            (it.item as LinkAnnotation.Clickable).tag
        })
    }
}
