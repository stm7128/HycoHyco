package com.github.stm7128.hycohyco.domain.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * [NicoUrlParser] の URL／ID 文字列解析および開始時刻パースの単体テスト。
 */
class NicoUrlParserTest {

    @Test
    fun `nullまたは空白文字列はnullを返す`() {
        assertNull(NicoUrlParser.parse(null))
        assertNull(NicoUrlParser.parse(""))
        assertNull(NicoUrlParser.parse("   \n\t "))
    }

    @Test
    fun `watchおよびshortsのURLとfromまたはstart時刻を解析する`() {
        assertEquals(
            NicoParsedIntent.PlayVideo("sm9", 120_000L),
            NicoUrlParser.parse("https://www.nicovideo.jp/watch/sm9?from=120")
        )
        assertEquals(
            NicoParsedIntent.PlayVideo("sm123", 90_000L),
            NicoUrlParser.parse("https://sp.nicovideo.jp/watch/sm123?start=1:30")
        )
        assertEquals(
            NicoParsedIntent.PlayVideo("so456", 3_723_000L),
            NicoUrlParser.parse("https://www.nicovideo.jp/watch/so456?from=01:02:03")
        )
        assertEquals(
            NicoParsedIntent.PlayShort("ss99", 0L),
            NicoUrlParser.parse("https://www.nicovideo.jp/shorts/ss99")
        )
        assertEquals(
            NicoParsedIntent.PlayShort("ss77", 0L),
            NicoUrlParser.parse("https://www.nicovideo.jp/watch/SS77")
        )
    }

    @Test
    fun `nico_ms短縮URLと各種エンティティURLを解析する`() {
        assertEquals(
            NicoParsedIntent.PlayVideo("nm100", 12_500L),
            NicoUrlParser.parse("https://nico.ms/nm100?from=12.5")
        )
        assertEquals(
            NicoParsedIntent.OpenUser(12345L),
            NicoUrlParser.parse("https://www.nicovideo.jp/user/12345")
        )
        assertEquals(
            NicoParsedIntent.OpenMylist(67890L),
            NicoUrlParser.parse("https://www.nicovideo.jp/mylist/67890")
        )
        assertEquals(
            NicoParsedIntent.OpenSeries(54321L),
            NicoUrlParser.parse("https://www.nicovideo.jp/series/54321")
        )
        assertEquals(NicoParsedIntent.OpenUser(111L), NicoUrlParser.parse("https://nico.ms/user/111"))
        assertEquals(NicoParsedIntent.OpenMylist(222L), NicoUrlParser.parse("https://nico.ms/mylist/222"))
        assertEquals(NicoParsedIntent.OpenSeries(333L), NicoUrlParser.parse("https://nico.ms/series/333"))
    }

    @Test
    fun `nicovideo_gayや共有テキスト混在および直打ちIDを解析する`() {
        assertEquals(
            NicoParsedIntent.PlayVideo("sm42", 10_000L),
            NicoUrlParser.parse("https://www.nicovideo.gay/watch/sm42?from=10")
        )
        assertNull(NicoUrlParser.parse("https://www.nicovideo.gay/user/123"))

        assertEquals(
            NicoParsedIntent.PlayVideo("sm100", 5_000L),
            NicoUrlParser.parse("見てください https://nico.ms/sm100?from=5 おもしろい")
        )
        assertEquals(NicoParsedIntent.PlayVideo("sm9", 0L), NicoUrlParser.parse("sm9"))
        assertEquals(NicoParsedIntent.PlayShort("ss55", 0L), NicoUrlParser.parse("SS55"))
        assertEquals(NicoParsedIntent.OpenUser(777L), NicoUrlParser.parse("user/777"))
        assertEquals(NicoParsedIntent.OpenMylist(888L), NicoUrlParser.parse("mylist/888"))
        assertEquals(NicoParsedIntent.OpenSeries(999L), NicoUrlParser.parse("series/999"))
    }

    @Test
    fun `偽装ホストのURLやその共有テキストからIDを抽出しない`() {
        val urls = listOf(
            "https://nicovideo.jp.example.com/watch/sm9",
            "https://fakenicovideo.jp/user/42",
            "https://nicovideo.gay.example.com/watch/sm9",
            "https://fakenicovideo.gay/watch/sm9",
            "https://nicovideo.jp@example.com/mylist/42",
            "https://nico.ms.example.com/sm9",
            "https://example.com/watch/sm9",
            "ftp://www.nicovideo.jp/watch/sm9"
        )
        for (url in urls) {
            assertNull(url, NicoUrlParser.parseUrlString(url))
            assertNull(url, NicoUrlParser.parse(url))
            assertNull(url, NicoUrlParser.parse("共有されたURL $url です"))
        }
    }

    @Test
    fun `正規のドメインとサブドメインでは既存の共有形式を受理する`() {
        for (host in listOf("nicovideo.jp", "SP.nicovideo.jp", "nicovideo.gay", "www.nicovideo.gay")) {
            val url = "https://$host/watch/sm9?start=10"
            assertEquals(NicoParsedIntent.PlayVideo("sm9", 10_000L), NicoUrlParser.parse("共有 $url"))
        }
        assertEquals(
            NicoParsedIntent.OpenUser(42L),
            NicoUrlParser.parse("https://example.com/user/99 https://nicovideo.jp/user/42")
        )
        assertEquals(NicoParsedIntent.PlayVideo("sm9"), NicoUrlParser.parse("sm9 https://example.com/watch"))
        assertNull(NicoUrlParser.parse("共有 https://nicovideo.gay/mylist/42"))
    }
}
