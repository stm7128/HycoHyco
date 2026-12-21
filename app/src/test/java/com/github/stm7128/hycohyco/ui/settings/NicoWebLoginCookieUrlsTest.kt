package com.github.stm7128.hycohyco.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NicoWebLoginCookieUrlsTest {
    @Test
    fun `公式のHTTPSページで現在のパスと公式オリジンを調べる`() {
        val destination = "https://Account.nicovideo.jp:443/login/complete"
        val urls = nicoLoginCookieUrls(destination)

        assertTrue(urls.contains(destination))
        assertTrue(urls.contains("https://www.nicovideo.jp"))
        assertTrue(nicoLoginCookieUrls("https://nicovideo.jp").isNotEmpty())
        assertEquals(1, nicoLoginCookieUrls("https://nicovideo.jp").count { it == "https://nicovideo.jp" })
    }

    @Test
    fun `外部ID連携ページや公式HTTPSオリジン以外ではCookieを調べない`() {
        val pages = listOf(
            null,
            "",
            "about:blank",
            "https://accounts.google.com/o/oauth2/auth",
            "https://x.com/i/flow/login",
            "https://auth.login.yahoo.co.jp/yconnect/v2/authorization",
            "https://login.example.com/oauth",
            "https://nicovideo.jp.example.com/",
            "https://fakenicovideo.jp/",
            "https://nicovideo.jp@example.com/",
            "https://someone@nicovideo.jp/",
            "https://nicovideo.jp:8443/",
            "http://nicovideo.jp/"
        )
        for (page in pages) assertTrue(page, nicoLoginCookieUrls(page).isEmpty())
    }
}
