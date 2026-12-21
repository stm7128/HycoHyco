package com.github.stm7128.hycohyco.domain.usecase

import com.github.stm7128.hycohyco.data.repository.loadSanitizedLocalCommentsFileResult
import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.DownloadType
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem
import com.github.stm7128.hycohyco.domain.repository.DownloadRepository
import com.github.stm7128.hycohyco.domain.repository.LocalCommentsLoadResult
import java.io.File
import java.lang.reflect.Proxy
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [OfflinePlaybackResolver] およびローカルコメント読込契約の欠損・破損・状態境界回帰テスト。
 */
class OfflinePlaybackResolverEdgeCasesTest {

    private fun fakeRepo(
        item: DownloadedVideoItem?,
        commentsLoader: (String?) -> LocalCommentsLoadResult = { loadSanitizedLocalCommentsFileResult(it) },
    ): DownloadRepository = Proxy.newProxyInstance(
        DownloadRepository::class.java.classLoader,
        arrayOf(DownloadRepository::class.java),
    ) { _, method, args ->
        when (method.name) {
            "getDownload" -> item
            "loadLocalCommentsResult" -> commentsLoader(args?.getOrNull(0) as? String)
            else -> error("想定外の呼び出し: ${method.name}")
        }
    } as DownloadRepository

    private fun withTempDir(block: suspend (File) -> Unit) = runBlocking {
        val dir = Files.createTempDirectory("offline-resolver-edge").toFile()
        try {
            block(dir)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `未登録や未完了やメディアパス欠損や0バイトやディレクトリ欠損はnullを返す`() = withTempDir { dir ->
        val resolverMissing = OfflinePlaybackResolver(fakeRepo(null))
        assertNull(resolverMissing.resolve("sm0"))

        File(dir, "video.mp4").writeBytes(byteArrayOf(1, 2))
        for (status in listOf(DownloadStatus.QUEUED, DownloadStatus.DOWNLOADING, DownloadStatus.PAUSED, DownloadStatus.FAILED)) {
            val item = DownloadedVideoItem("sm1", "t", 1000L, status = status, mediaFilePath = File(dir, "video.mp4").absolutePath)
            assertNull("status=$status は null", OfflinePlaybackResolver(fakeRepo(item)).resolve("sm1"))
        }

        val nullPath = DownloadedVideoItem("sm2", "t", 1000L, status = DownloadStatus.COMPLETED, mediaFilePath = null)
        assertNull(OfflinePlaybackResolver(fakeRepo(nullPath)).resolve("sm2"))

        val missingDir = File(dir, "deleted_dir")
        val deletedItem = DownloadedVideoItem("sm3", "t", 1000L, status = DownloadStatus.COMPLETED, mediaFilePath = File(missingDir, "video.mp4").absolutePath)
        assertNull(OfflinePlaybackResolver(fakeRepo(deletedItem)).resolve("sm3"))

        val emptyDir = File(dir, "empty").apply { mkdirs() }
        File(emptyDir, "video.mp4").writeBytes(ByteArray(0))
        File(emptyDir, "audio.m4a").writeBytes(ByteArray(0))
        File(emptyDir, "master.m3u8").writeBytes(ByteArray(0))
        val zeroByteItem = DownloadedVideoItem("sm4", "t", 1000L, status = DownloadStatus.COMPLETED, mediaFilePath = File(emptyDir, "video.mp4").absolutePath)
        assertNull(OfflinePlaybackResolver(fakeRepo(zeroByteItem)).resolve("sm4"))
    }

    @Test
    fun `音声のみ設定と動画ファイル欠損と全ファイル揃いの各パス判定が正しい`() = withTempDir { dir ->
        val video = File(dir, "video.mp4").apply { writeBytes(byteArrayOf(1)) }
        val audio = File(dir, "audio.m4a").apply { writeBytes(byteArrayOf(2)) }
        val master = File(dir, "master.m3u8").apply { writeBytes(byteArrayOf(3)) }
        val comments = File(dir, "comments.json").apply {
            writeText("""{"meta":{"status":200},"data":{"threads":[]}}""")
        }

        val fullItem = DownloadedVideoItem(
            "smFull", "全揃い", 60_000L, ownerName = "投稿者",
            downloadType = DownloadType.VIDEO_AND_DANMAKU,
            status = DownloadStatus.COMPLETED,
            mediaFilePath = master.absolutePath,
            commentsFilePath = comments.absolutePath,
        )
        val full = OfflinePlaybackResolver(fakeRepo(fullItem)).resolve("smFull")
        assertNotNull(full)
        assertEquals(video.absolutePath, full?.videoFilePath)
        assertEquals(audio.absolutePath, full?.audioFilePath)
        assertEquals(master.absolutePath, full?.masterPlaylistPath)
        assertFalse(full!!.isAudioOnly)
        assertTrue(full.commentsAvailable)
        assertTrue(full.comments.isEmpty())

        val audioOnlyItem = fullItem.copy(videoId = "smAudio", downloadType = DownloadType.AUDIO_ONLY_AND_DANMAKU)
        assertTrue(OfflinePlaybackResolver(fakeRepo(audioOnlyItem)).resolve("smAudio")!!.isAudioOnly)

        assertTrue(video.delete())
        val fallback = OfflinePlaybackResolver(fakeRepo(fullItem)).resolve("smFull")
        assertNotNull(fallback)
        assertNull(fallback?.videoFilePath)
        assertEquals(audio.absolutePath, fallback?.audioFilePath)
        assertTrue(fallback!!.isAudioOnly)
    }

    @Test
    fun `コメントファイル欠損や破損JSONやエラーステータスはavailable_falseを保持し再生可能とする`() = withTempDir { dir ->
        val audio = File(dir, "audio.m4a").apply { writeBytes(byteArrayOf(1)) }
        val badFiles = listOf(
            null,
            File(dir, "absent.json").absolutePath,
            File(dir, "corrupt.json").apply { writeText("{broken json") }.absolutePath,
            File(dir, "empty_obj.json").apply { writeText("{}") }.absolutePath,
            File(dir, "error_status.json").apply { writeText("""{"meta":{"status":500},"data":{"threads":[]}}""") }.absolutePath,
        )
        for (path in badFiles) {
            val item = DownloadedVideoItem(
                "smBad", "コメント不良", 10_000L,
                status = DownloadStatus.COMPLETED,
                mediaFilePath = audio.absolutePath,
                commentsFilePath = path,
            )
            val resolved = OfflinePlaybackResolver(fakeRepo(item)).resolve("smBad")
            assertNotNull("path=$path", resolved)
            assertFalse("path=$path は available=false", resolved!!.commentsAvailable)
            assertTrue(resolved.comments.isEmpty())
        }
    }
}
