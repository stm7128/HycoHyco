package com.github.stm7128.hycohyco.data.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OfflineDownloaderPathTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `許可された動画 ID は保存先直下のパスを返す`() {
        val baseDir = temporaryFolder.newFolder("downloads")
        for (videoId in listOf("sm9", "A-0_x", "1", "a".repeat(32))) {
            assertEquals(baseDir.canonicalFile.resolve(videoId), OfflineDownloader.getDownloadDir(baseDir, videoId))
        }
    }

    @Test
    fun `保存先を抜ける指定と許可形式外の動画 ID を拒否する`() {
        val baseDir = temporaryFolder.newFolder("downloads")
        val invalidIds = listOf("", ".", "..", "../sm9", "..\\sm9", "/sm9", "C:\\sm9", "a/b", "sm9\n", "あ", "a".repeat(33))
        for (videoId in invalidIds) {
            assertThrows(videoId, IllegalArgumentException::class.java) {
                OfflineDownloader.getDownloadDir(baseDir, videoId)
            }
        }
    }
}
