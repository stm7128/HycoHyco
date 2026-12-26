package com.github.stm7128.hycohyco.data.download

import org.junit.Assert.assertEquals
import org.junit.Test

class HlsPlaylistParserTest {

    @Test
    fun `同一ディレクトリの相対パスは親クエリを引き継いで解決する`() {
        val base = "https://delivery.domand.nicovideo.jp/hls/abc/video/playlist.m3u8?policy=xyz"
        assertEquals(
            "https://delivery.domand.nicovideo.jp/hls/abc/video/seg_001.m4s?policy=xyz",
            HlsPlaylistParser.resolveUrl(base, "seg_001.m4s"),
        )
    }

    @Test
    fun `ルート相対パスはオリジン基準で解決し親クエリを引き継ぐ`() {
        val base = "https://delivery.domand.nicovideo.jp/hls/abc/video/playlist.m3u8?policy=xyz&sig=1"
        assertEquals(
            "https://delivery.domand.nicovideo.jp/key/aes.key?policy=xyz&sig=1",
            HlsPlaylistParser.resolveUrl(base, "/key/aes.key"),
        )
    }

    @Test
    fun `親ディレクトリ参照を含む相対パスを正規化して解決する`() {
        val base = "https://delivery.domand.nicovideo.jp/hls/abc/video/playlist.m3u8?policy=xyz"
        assertEquals(
            "https://delivery.domand.nicovideo.jp/hls/abc/audio/init.mp4?policy=xyz",
            HlsPlaylistParser.resolveUrl(base, "../audio/init.mp4"),
        )
    }

    @Test
    fun `相対URL側にクエリがある場合は親クエリで上書きせずそのまま保持する`() {
        val base = "https://delivery.domand.nicovideo.jp/hls/abc/video/playlist.m3u8?policy=parent"
        assertEquals(
            "https://delivery.domand.nicovideo.jp/hls/abc/video/seg_002.m4s?token=child",
            HlsPlaylistParser.resolveUrl(base, "seg_002.m4s?token=child"),
        )
        assertEquals(
            "https://delivery.domand.nicovideo.jp/shared/key?token=child",
            HlsPlaylistParser.resolveUrl(base, "/shared/key?token=child"),
        )
    }

    @Test
    fun `絶対URLおよび別オリジンのプロトコル相対URLには親クエリを付与しない`() {
        val base = "https://delivery.domand.nicovideo.jp/hls/abc/playlist.m3u8?policy=secret"
        assertEquals(
            "https://other.example.test/seg.m4s",
            HlsPlaylistParser.resolveUrl(base, "https://other.example.test/seg.m4s"),
        )
        assertEquals(
            "https://other.example.test/seg.m4s",
            HlsPlaylistParser.resolveUrl(base, "//other.example.test/seg.m4s"),
        )
    }
}
