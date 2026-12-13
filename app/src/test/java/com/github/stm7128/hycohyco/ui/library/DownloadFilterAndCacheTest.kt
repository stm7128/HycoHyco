package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.data.local.scanCacheDirectory
import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.DownloadType
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem
import java.io.File
import java.io.IOException
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeNoException
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DownloadFilterAndCacheTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun `タイトルと投稿者と ID を大小文字を区別せず検索する`() {
        val items = listOf(
            item("sm1", title = "Hyco 動画"),
            item("sm2", owner = "HYCO 投稿者"),
            item("SM-HYCO"),
            item("sm4", title = "別の動画")
        )

        assertEquals(items.take(3), filterDownloadedVideos(items, "　 HyCo  ", DownloadFilterType.ALL))
        assertEquals(items, filterDownloadedVideos(items, "　 ", DownloadFilterType.ALL))
        assertTrue(filterDownloadedVideos(items, "該当なし", DownloadFilterType.ALL).isEmpty())
    }

    @Test
    fun `保存種別や進行状態を検索語と組み合わせる`() {
        val video = item("sm1", title = "共通")
        val audio = item("sm2", title = "共通", type = DownloadType.AUDIO_ONLY_AND_DANMAKU)
        val queued = item("sm3", title = "共通", status = DownloadStatus.QUEUED)
        val downloading = item("sm4", title = "別", status = DownloadStatus.DOWNLOADING)
        val failed = item("sm5", title = "共通", status = DownloadStatus.FAILED)
        val paused = item("sm6", title = "共通", status = DownloadStatus.PAUSED)
        val items = listOf(video, audio, queued, downloading, failed, paused)

        assertEquals(listOf(audio), filterDownloadedVideos(items, "共通", DownloadFilterType.AUDIO_ONLY))
        assertEquals(listOf(video, queued, failed, paused), filterDownloadedVideos(items, "共通", DownloadFilterType.VIDEO_ONLY))
        assertEquals(listOf(queued, failed), filterDownloadedVideos(items, "共通", DownloadFilterType.IN_PROGRESS_OR_FAILED))
        assertEquals(listOf(queued, downloading, failed), filterDownloadedVideos(items, "", DownloadFilterType.IN_PROGRESS_OR_FAILED))
        // L01: ダウンロード済み絞り込みは COMPLETED のみを返し、検索語と AND 結合・PAUSED は既存互換で除外する
        assertEquals(listOf(video, audio), filterDownloadedVideos(items, "共通", DownloadFilterType.COMPLETED))
        assertEquals(listOf(video, audio), filterDownloadedVideos(items, "", DownloadFilterType.COMPLETED))
        assertEquals(emptyList<DownloadedVideoItem>(), filterDownloadedVideos(listOf(paused), "", DownloadFilterType.COMPLETED))
    }

    @Test
    fun `キャッシュの容量を再帰計測し保護データを残す`() {
        val cache = temporary.newFolder("cache")
        val externalCache = temporary.newFolder("externalCache")
        val cachedFiles = listOf(
            file(cache, "web/cache.bin", 17),
            file(cache, "updates/old.apk", 29),
            file(externalCache, "tmp/temp.bin", 41)
        )
        val protectedFiles = listOf(
            file(temporary.root, "files/datastore/hycohyco_auth.preferences_pb", 11),
            file(temporary.root, "files/datastore/hycohyco_preferences.preferences_pb", 13),
            file(temporary.root, "databases/hycohyco_library.db", 19),
            file(temporary.root, "files/downloads/sm1/video.mp4", 23),
            file(temporary.root, "externalFiles/downloads/sm2/video.mp4", 31)
        )
        val originalSizes = protectedFiles.map { it.length() }

        assertEquals(46L, scanCacheDirectory(cache).bytes)
        assertEquals(41L, scanCacheDirectory(externalCache).bytes)
        assertTrue(scanCacheDirectory(cache, deleteContents = true).complete)
        assertTrue(scanCacheDirectory(externalCache, deleteContents = true).complete)
        assertTrue(cache.isDirectory && externalCache.isDirectory)
        assertTrue(cachedFiles.none { it.exists() })
        assertEquals(0L, scanCacheDirectory(cache).bytes)
        assertEquals(originalSizes, protectedFiles.map { it.length() })
    }

    @Test
    fun `利用中の更新ファイルを残して他のキャッシュを削除する`() {
        val cache = temporary.newFolder("cache")
        val update = file(cache, "updates/current.apk.part", 23)
        val stale = file(cache, "normal.tmp", 13)

        assertTrue(scanCacheDirectory(cache, deleteContents = true, keepUpdateFiles = true).complete)
        assertEquals(23L, update.length())
        assertFalse(stale.exists())
        assertEquals(23L, scanCacheDirectory(cache).bytes)
    }

    @Test
    fun `キャッシュ内のリンクは外部の保存データをたどらない`() {
        val cache = temporary.newFolder("cache")
        val saved = file(temporary.root, "files/downloads/sm1/video.mp4", 17)
        val shortcut = File(cache, "redirect").toPath()
        try {
            Files.createSymbolicLink(shortcut, saved.parentFile!!.toPath())
        } catch (error: IOException) {
            assumeNoException("リンクを作成できる環境で検証する", error)
        } catch (error: UnsupportedOperationException) {
            assumeNoException("リンクを作成できる環境で検証する", error)
        }

        assertEquals(0L, scanCacheDirectory(cache).bytes)
        assertTrue(scanCacheDirectory(cache, deleteContents = true).complete)
        assertFalse(Files.isSymbolicLink(shortcut))
        assertEquals(17L, saved.length())
    }

    private fun file(directory: File, path: String, bytes: Int): File =
        File(directory, path).apply {
            parentFile!!.mkdirs()
            writeBytes(ByteArray(bytes) { 1 })
        }

    private fun item(
        id: String,
        title: String = "",
        owner: String = "",
        type: DownloadType = DownloadType.VIDEO_AND_DANMAKU,
        status: DownloadStatus = DownloadStatus.COMPLETED
    ): DownloadedVideoItem = DownloadedVideoItem(id, title, 0, ownerName = owner, downloadType = type, status = status)
}
