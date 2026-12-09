package com.github.stm7128.hycohyco.data.download

import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.DownloadType
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineBatchEnqueueTest {
    @Test
    fun `保存済みと進行中を除外し失敗は再試行できる`() {
        val downloads = listOf(
            download("sm1", DownloadStatus.COMPLETED),
            download("sm2", DownloadStatus.QUEUED),
            download("sm3", DownloadStatus.DOWNLOADING),
            download("sm4", DownloadStatus.FAILED)
        )
        val videos = (1..5).map { video("sm$it") }

        assertEquals(listOf("sm4", "sm5"), filterEnqueueableVideos(videos, downloads).map { it.contentId })
    }

    @Test
    fun `ショートと空 ID を除き重複は最初の項目だけを採用する`() {
        val first = video("sm1", title = "先頭")
        val videos = listOf(
            video("SS1"), video("sm2", contentType = "short"), video("sm2"),
            first, video("sm1", title = "重複"), video(" ")
        )

        assertEquals(listOf(first), filterEnqueueableVideos(videos, emptyList()))
    }

    @Test
    fun `キュー同期は実行中や待機中と重複せず保存種別と中止状態を反映する`() {
        val audio = OfflineDownloadTask("sm3", "新規", DownloadType.AUDIO_ONLY_AND_DANMAKU)
        val waiting = OfflineDownloadTask("sm2", "待機中", DownloadType.VIDEO_AND_DANMAKU)
        val running = OfflineDownloadTask("sm1", "実行中", DownloadType.VIDEO_AND_DANMAKU)
        val queue = ArrayDeque(listOf(waiting))
        val candidates = listOf(running, waiting, audio, audio)
        queue.appendUnqueued(candidates, running.videoId, cancelledIds = setOf(audio.videoId))
        queue.appendUnqueued(candidates, running.videoId)

        assertEquals(listOf("sm2", "sm3"), queue.map { it.videoId })
        assertEquals(DownloadType.AUDIO_ONLY_AND_DANMAKU, queue.last().downloadType)
        assertTrue(queue.last().isCancelled)
    }

    private fun download(id: String, status: DownloadStatus) =
        DownloadedVideoItem(videoId = id, title = id, durationMs = 0, status = status)

    private fun video(id: String, title: String = id, contentType: String = "long") = VideoSummary(
        contentId = id, title = title, viewCounter = 0, commentCounter = 0, likeCounter = 0,
        mylistCounter = 0, lengthSeconds = 10, thumbnailUrl = "", startTime = "", contentType = contentType
    )
}
