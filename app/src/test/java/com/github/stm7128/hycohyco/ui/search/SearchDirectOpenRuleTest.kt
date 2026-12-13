package com.github.stm7128.hycohyco.ui.search

import com.github.stm7128.hycohyco.domain.util.NicoParsedIntent
import com.github.stm7128.hycohyco.domain.util.NicoUrlParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchDirectOpenRuleTest {

    @Test
    fun `単独 ID と単独 URL のみ直開きし複合語は通常検索へ進める`() {
        assertEquals(NicoParsedIntent.PlayVideo("sm9"), NicoUrlParser.parseDirectSearchInput("sm9"))
        assertEquals(NicoParsedIntent.PlayVideo("sm9"), NicoUrlParser.parseDirectSearchInput("  sm9  "))
        assertEquals(NicoParsedIntent.PlayShort("ss46708330"), NicoUrlParser.parseDirectSearchInput("ss46708330"))
        assertEquals(NicoParsedIntent.OpenUser(12345L), NicoUrlParser.parseDirectSearchInput("user/12345"))
        assertEquals(NicoParsedIntent.OpenMylist(678L), NicoUrlParser.parseDirectSearchInput("mylist/678"))
        assertEquals(NicoParsedIntent.OpenSeries(901L), NicoUrlParser.parseDirectSearchInput("series/901"))
        assertEquals(
            NicoParsedIntent.PlayVideo("sm9", 30_000L),
            NicoUrlParser.parseDirectSearchInput("https://www.nicovideo.jp/watch/sm9?from=30"),
        )

        assertNull(NicoUrlParser.parseDirectSearchInput("sm9 解説"))
        assertNull(NicoUrlParser.parseDirectSearchInput("sm9のこと"))
        assertNull(NicoUrlParser.parseDirectSearchInput("山田太郎"))
        assertNull(NicoUrlParser.parseDirectSearchInput("おすすめ https://www.nicovideo.jp/watch/sm9"))
    }

    @Test
    fun `外部共有用の parse はキーワード混在共有文でも維持される`() {
        assertEquals(
            NicoParsedIntent.PlayVideo("sm9", 0L),
            NicoUrlParser.parse("この動画おすすめ https://www.nicovideo.jp/watch/sm9"),
        )
        assertEquals(NicoParsedIntent.PlayVideo("sm9", 0L), NicoUrlParser.parse("sm9 解説"))
    }
}
