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

    @Test
    fun `VIEWとSENDで解析経路を分離し非URLのVIEW入力を拒否する`() {
        val viewAction = "android.intent.action.VIEW"
        val sendAction = "android.intent.action.SEND"

        assertEquals(
            NicoParsedIntent.PlayVideo("sm9", 15_000L),
            resolveExternalNicoIntent(viewAction, "https://www.nicovideo.jp/watch/sm9?from=15", null),
        )
        assertNull(resolveExternalNicoIntent(viewAction, "sm9", null))
        assertNull(resolveExternalNicoIntent(viewAction, "https://example.com/watch/sm9", null))
        assertNull(resolveExternalNicoIntent(viewAction, "user/12345", null))
        assertNull(resolveExternalNicoIntent(viewAction, null, "https://www.nicovideo.jp/watch/sm9"))

        assertEquals(
            NicoParsedIntent.PlayVideo("sm9", 5_000L),
            resolveExternalNicoIntent(sendAction, null, "おすすめ https://nico.ms/sm9?from=5"),
        )
        assertNull(resolveExternalNicoIntent(sendAction, "https://www.nicovideo.jp/watch/sm9", null))
        assertNull(resolveExternalNicoIntent("android.intent.action.MAIN", "https://www.nicovideo.jp/watch/sm9", "sm9"))
    }

    @Test
    fun `非対応パスと非標準ポートおよび不正IDと不正開始時刻を安全に扱う`() {
        listOf(
            "https://www.nicovideo.jp/search/sm9",
            "https://www.nicovideo.jp/tag/sm9",
            "https://www.nicovideo.jp/my/watch/sm9",
            "https://www.nicovideo.gay/other/sm9",
            "https://nico.ms/a/b/sm9",
            "https://www.nicovideo.jp:8443/watch/sm9",
            "http://www.nicovideo.jp:8080/watch/sm9",
            "https://www.nicovideo.jp/watch/sm9-extra",
            "https://www.nicovideo.jp/user/0",
            "https://www.nicovideo.jp/mylist/-1",
            "https://www.nicovideo.jp/series/0",
        ).forEach { assertNull(it, NicoUrlParser.parseUrlString(it)) }

        assertEquals(
            NicoParsedIntent.PlayVideo("sm9", 0L),
            NicoUrlParser.parseUrlString("https://www.nicovideo.jp:443/watch/sm9"),
        )
        assertEquals(
            NicoParsedIntent.PlayVideo("sm9", 0L),
            NicoUrlParser.parseUrlString("http://www.nicovideo.jp:80/watch/sm9"),
        )
        assertEquals(
            NicoParsedIntent.PlayVideo("sm9", 83_000L),
            NicoUrlParser.parseUrlString("https://www.nicovideo.jp/watch/sm9?from=01%3A23"),
        )
        for (bad in listOf("-10", "-1:30", "1:-30", "NaN", "Infinity", "999999999999")) {
            assertEquals(
                bad,
                NicoParsedIntent.PlayVideo("sm9", 0L),
                NicoUrlParser.parseUrlString("https://www.nicovideo.jp/watch/sm9?from=$bad"),
            )
        }
        assertEquals(
            NicoParsedIntent.PlayVideo("sm9", 30_000L),
            NicoUrlParser.parseUrlString("https://www.nicovideo.jp/watch/sm9?from=30&from=999"),
        )
    }

    @Test
    fun `許可外サブドメインと余分な末尾パスを拒否し単一末尾スラッシュの正規リンクは受理する`() {
        listOf(
            "https://evil.nicovideo.jp/watch/sm9",
            "https://account.nicovideo.jp/watch/sm9",
            "https://a.b.nicovideo.jp/watch/sm9",
            "https://evil.nicovideo.gay/watch/sm9",
            "https://www.nicovideo.jp/watch/sm9/extra",
            "https://www.nicovideo.jp/shorts/ss9/extra",
            "https://www.nicovideo.jp/watch/sm9//",
            "https://www.nicovideo.jp/user/12345/extra",
            "https://www.nicovideo.jp/mylist/67890/extra",
            "https://www.nicovideo.jp/series/54321/extra",
            "https://nico.ms/sm9/extra",
            "https://nico.ms/user/12345/extra",
            "https://nico.ms/sm9//",
        ).forEach { assertNull(it, NicoUrlParser.parseUrlString(it)) }

        assertEquals(
            NicoParsedIntent.PlayVideo("sm9", 10_000L),
            NicoUrlParser.parseUrlString("https://www.nicovideo.jp/watch/sm9/?from=10"),
        )
        assertEquals(
            NicoParsedIntent.PlayShort("ss9", 0L),
            NicoUrlParser.parseUrlString("https://sp.nicovideo.gay/shorts/ss9/"),
        )
        assertEquals(
            NicoParsedIntent.OpenUser(12345L),
            NicoUrlParser.parseUrlString("https://www.nicovideo.jp/user/12345/"),
        )
        assertEquals(
            NicoParsedIntent.OpenMylist(67890L),
            NicoUrlParser.parseUrlString("https://www.nicovideo.jp/mylist/67890/"),
        )
        assertEquals(
            NicoParsedIntent.OpenSeries(54321L),
            NicoUrlParser.parseUrlString("https://www.nicovideo.jp/series/54321/"),
        )
        assertEquals(
            NicoParsedIntent.PlayVideo("sm9", 0L),
            NicoUrlParser.parseUrlString("https://nico.ms/sm9/"),
        )
    }

    @Test
    fun `共有文と直接検索入力の非正数IDを拒否する`() {
        listOf(
            "user/0",
            "user/00",
            "mylist/0",
            "series/0",
            "共有 user/0 です",
            "共有 mylist/0 です",
            "共有 series/0 です",
        ).forEach {
            assertNull(it, NicoUrlParser.parse(it))
            assertNull(it, NicoUrlParser.parseDirectSearchInput(it))
        }

        assertEquals(
            NicoParsedIntent.OpenUser(42L),
            NicoUrlParser.parse("user/0 と user/42"),
        )
        assertEquals(
            NicoParsedIntent.OpenMylist(77L),
            NicoUrlParser.parseDirectSearchInput("mylist/77"),
        )
        assertEquals(
            NicoParsedIntent.OpenSeries(88L),
            NicoUrlParser.parseDirectSearchInput("series/88"),
        )
    }
}
