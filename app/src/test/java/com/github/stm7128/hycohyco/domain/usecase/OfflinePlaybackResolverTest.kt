package com.github.stm7128.hycohyco.domain.usecase

import com.github.stm7128.hycohyco.domain.model.DownloadStatus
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
import org.junit.Test

class OfflinePlaybackResolverTest {
    @Test
    fun `コメント読み込み失敗時もローカルメディアを解決し失敗状態を保持する`() = runBlocking {
        val directory = Files.createTempDirectory("offline-playback").toFile()
        try {
            File(directory, "audio.m4a").writeBytes(byteArrayOf(1))
            val item = DownloadedVideoItem(
                videoId = "sm123",
                title = "保存動画",
                durationMs = 10_000L,
                status = DownloadStatus.COMPLETED,
                mediaFilePath = File(directory, "master.m3u8").absolutePath,
            )
            val repository = Proxy.newProxyInstance(
                DownloadRepository::class.java.classLoader,
                arrayOf(DownloadRepository::class.java),
            ) { _, method, _ ->
                when (method.name) {
                    "getDownload" -> item
                    // 実装側が読込失敗を available=false として返す契約を再現する。
                    "loadLocalCommentsResult" -> LocalCommentsLoadResult(emptyList(), false)
                    else -> error("想定外の呼び出し: ${method.name}")
                }
            } as DownloadRepository

            val result = OfflinePlaybackResolver(repository).resolve("sm123")

            assertNotNull(result)
            assertEquals(File(directory, "audio.m4a").absolutePath, result?.audioFilePath)
            assertEquals(emptyList<Nothing>(), result?.comments)
            assertFalse(result?.commentsAvailable ?: true)
        } finally {
            directory.deleteRecursively()
        }
    }
}
