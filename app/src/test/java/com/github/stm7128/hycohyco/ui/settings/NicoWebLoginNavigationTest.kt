package com.github.stm7128.hycohyco.ui.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NicoWebLoginNavigationTest {
    @Test
    fun `公式ログインと既知の外部 ID の HTTPS 認証先を許可する`() {
        listOf(
            "https://account.nicovideo.jp/login?site=niconico",
            "https://www.nicovideo.jp/",
            "https://accounts.google.com/",
            "https://appleid.apple.com/",
            "https://x.com/",
            "https://api.twitter.com/",
            "https://access.line.me/",
            "https://auth.login.yahoo.co.jp/",
            "https://www.facebook.com/",
            "https://accounts.nintendo.com/",
            "https://ca.account.sony.com/",
        ).forEach { assertTrue(it, isNicoLoginNavigationAllowed(it)) }
    }

    @Test
    fun `平文と未登録ホストはトップレベル遷移に使用できない`() {
        listOf(
            "http://account.nicovideo.jp/",
            "https://accounts.google.com.example.test/",
            "https://accounts.google.com@example.test/",
            "https://name@x.com/",
            "https://example.test/",
            "https://access.line.me:8443/",
            "about:blank",
            "intent://accounts.google.com/",
        ).forEach { assertFalse(it, isNicoLoginNavigationAllowed(it)) }
    }

    @Test
    fun `サブリソースは HTTPS と内部 URL を使えて平文とファイルは使えない`() {
        assertTrue(isNicoLoginResourceAllowed("https", "https://www.gstatic.com/recaptcha/demo.js"))
        assertTrue(isNicoLoginResourceAllowed("HTTPS", "https://www.gstatic.com/recaptcha/demo.js"))
        assertTrue(isNicoLoginResourceAllowed("blob", "blob:https://account.nicovideo.jp/id"))
        assertTrue(isNicoLoginResourceAllowed("data", "data:image/png;base64,AAAA"))
        assertTrue(isNicoLoginResourceAllowed("about", "about:blank"))
        assertTrue(isNicoLoginResourceAllowed("about", "about:srcdoc"))
        assertFalse(isNicoLoginResourceAllowed("about", "about:config"))
        assertFalse(isNicoLoginResourceAllowed("http", "http://example.test/frame"))
        assertFalse(isNicoLoginResourceAllowed("file", "file:///local"))
        assertFalse(isNicoLoginResourceAllowed("content", "content://media/external/file"))
        assertFalse(isNicoLoginResourceAllowed("javascript", "javascript:alert(1)"))
        assertFalse(isNicoLoginResourceAllowed(null, "https://example.test/frame"))
    }
}
