package com.github.stm7128.hycohyco.data.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class NicoTrustedUrlsTest {
    @Test
    fun `正式な配信・画像・コメントのドメインを許可する`() {
        listOf(
            "https://delivery.domand.nicovideo.jp/hlsbid/example/master.m3u8",
            "https://asset.domand.nicovideo.jp/segment.m4s",
            "https://PUBLIC.NVCOMMENT.NICOVIDEO.JP:443/",
            "https://dmc.nico/",
            "https://api.dmc.nico/",
            "https://dcdn.cdn.nimg.jp/image.jpg",
            "https://nicovideo.jp/",
        ).forEach { assertNotNull(it, parseNicoServiceUrl(it)) }
    }

    @Test
    fun `公式ホストの境界と HTTPS の接続条件を検証する`() {
        listOf(
            "http://nicovideo.jp/",
            "//nicovideo.jp/",
            "https://othernicovideo.jp/",
            "https://nimg.jp.example.test/",
            "https://nicovideo.jp@example.test/",
            "https://someone@nicovideo.jp/",
            "https://@nicovideo.jp/",
            "https://nicovideo.jp:8443/",
            "https://127.0.0.1/",
            "https://delivery.domand.nicovideo.jp\\bad",
        ).forEach { assertNull(it, parseNicoServiceUrl(it)) }
    }

    @Test
    fun `動画 ID と不透明なパス ID からパス区切りを拒否する`() {
        listOf("sm9", "nm123", "so456", "ss789").forEach { assertEquals(it, requireNicoVideoId(it)) }
        listOf("../sm9", "sm9/extra", "sm9?x=1", "", "動画").forEach {
            assertThrows(IllegalArgumentException::class.java) { requireNicoVideoId(it) }
        }
        assertEquals("abc_123-xy", requireSafePathSegment("abc_123-xy"))
        listOf("../abc", "abc/def", "abc%2fdef", "", "x".repeat(129)).forEach {
            assertThrows(IllegalArgumentException::class.java) { requireSafePathSegment(it) }
        }
    }

    @Test
    fun `domand_bid は Domand 配信先にだけ送る`() {
        val cookie = "user_session=secret; domand_bid=bid-value"
        assertEquals("domand_bid=bid-value", domandBidCookieForHost(cookie, "delivery.domand.nicovideo.jp"))
        assertEquals("domand_bid=bid-value", domandBidCookieForHost(cookie, "domand.nicovideo.jp"))
        listOf("nicovideo.jp", "www.nicovideo.jp", "dcdn.cdn.nimg.jp", "api.dmc.nico", "evildomand.nicovideo.jp.example.test")
            .forEach { assertNull(it, domandBidCookieForHost(cookie, it)) }
        assertNull(domandBidCookieForHost("user_session=secret", "delivery.domand.nicovideo.jp"))
        assertNull(domandBidCookieForHost("", "delivery.domand.nicovideo.jp"))
    }

    @Test
    fun `検証済みのコメントサーバーにスレッド取得パスを追加する`() {
        assertEquals(
            "https://public.nvcomment.nicovideo.jp/v1/threads",
            nicoCommentThreadsUrl("https://public.nvcomment.nicovideo.jp/"),
        )
        assertThrows(IOException::class.java) { nicoCommentThreadsUrl("https://comment.example.test") }
        assertThrows(IOException::class.java) { nicoCommentThreadsUrl("https://nicovideo.jp/?q=1") }
    }
}
