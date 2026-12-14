package com.github.stm7128.hycohyco.player.service

import androidx.media3.common.MediaMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M68-F2 の HyperOS スーパー島メタデータ解決および JSON 生成の回帰テスト（FR-12）。
 */
class HyperOsNotificationMetadataTest {

    @Test
    fun `FR-12_切替中は旧currentMediaItemを参照せず切替先のタイトルと共有URLを生成する`() {
        val targetMetadata = MediaMetadata.Builder()
            .setTitle("読み込み中...")
            .setArtist("")
            .build()

        val resolved = resolveHyperOsSuperIslandMetadata(
            sessionMetadata = targetMetadata,
            sessionVideoIdOverride = "smB",
            currentItemMediaId = "smA",
            currentItemTitle = "旧動画A",
            currentItemArtist = "旧投稿者A",
        )!!

        assertEquals("smB", resolved.videoId)
        assertEquals("読み込み中...", resolved.title)
        assertEquals("", resolved.artist)

        val json = buildHyperOsSuperIslandJson(resolved)
        assertTrue(json.contains("\"shareContent\":\"https://www.nicovideo.jp/watch/smB\""))
        assertTrue(json.contains("\"title\":\"読み込み中...\""))
        assertTrue(json.contains("\"content\":\"ニコニコ動画\""))
        assertFalse(json.contains("smA"))
        assertFalse(json.contains("旧動画A"))
        assertFalse(json.contains("旧投稿者A"))
    }

    @Test
    fun `通常時はcurrentMediaItemから補完しメディア不在時はnullを返す`() {
        val normal = resolveHyperOsSuperIslandMetadata(
            sessionMetadata = MediaMetadata.EMPTY,
            sessionVideoIdOverride = null,
            currentItemMediaId = "sm10",
            currentItemTitle = "通常動画\"テスト\"",
            currentItemArtist = "投稿者X",
        )!!
        assertEquals("sm10", normal.videoId)
        val json = buildHyperOsSuperIslandJson(normal)
        assertTrue(json.contains("\\\"テスト\\\""))
        assertTrue(json.contains("\"shareContent\":\"https://www.nicovideo.jp/watch/sm10\""))

        assertNull(
            resolveHyperOsSuperIslandMetadata(
                sessionMetadata = MediaMetadata.EMPTY,
                sessionVideoIdOverride = null,
                currentItemMediaId = null,
            ),
        )
    }
}
