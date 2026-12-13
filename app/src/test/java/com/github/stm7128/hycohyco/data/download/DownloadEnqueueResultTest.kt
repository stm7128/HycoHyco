package com.github.stm7128.hycohyco.data.download

import com.github.stm7128.hycohyco.domain.model.DownloadEnqueueResult
import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.DownloadType
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.model.feedbackMessage
import com.github.stm7128.hycohyco.domain.repository.DownloadRepository
import java.lang.reflect.Proxy
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadEnqueueResultTest {

    @Test
    fun `feedbackMessageとisEnqueuedは全5状態を区別する`() {
        assertTrue(DownloadEnqueueResult.Enqueued.isEnqueued)
        assertFalse(DownloadEnqueueResult.AlreadyRegistered.isEnqueued)
        assertFalse(DownloadEnqueueResult.DeletingInProgress.isEnqueued)
        assertFalse(DownloadEnqueueResult.ServiceStartFailed("FGS").isEnqueued)
        assertFalse(DownloadEnqueueResult.Failed("DB").isEnqueued)

        assertEquals("開始しました", DownloadEnqueueResult.Enqueued.feedbackMessage("開始しました"))
        assertEquals("すでに保存済みまたは保存待機中です", DownloadEnqueueResult.AlreadyRegistered.feedbackMessage("開始しました"))
        assertEquals("削除処理中のため保存を開始できませんでした", DownloadEnqueueResult.DeletingInProgress.feedbackMessage("開始しました"))
        assertEquals("保存サービスを開始できませんでした", DownloadEnqueueResult.ServiceStartFailed().feedbackMessage("開始しました"))
        assertEquals("保存を予約できませんでした", DownloadEnqueueResult.Failed().feedbackMessage("開始しました"))
    }

    @Test
    fun `OfflineDownloadManagerのenqueueDownloadとenqueueBatchは全結果と集計を返す`() = runBlocking {
        var throwOnServiceStart = false
        val failedUpdates = mutableListOf<Pair<String, String?>>()
        val startedIds = mutableListOf<String>()
        val results = mutableMapOf<String, DownloadEnqueueResult>()

        val reservedItems = mutableMapOf<String, DownloadedVideoItem>()
        val fakeRepo = object : DownloadRepository by unusedProxy() {
            override fun getAllDownloads() = flowOf(emptyList<DownloadedVideoItem>())
            override fun getDownload(videoId: String): DownloadedVideoItem? =
                reservedItems[videoId] ?: if (results[videoId] == DownloadEnqueueResult.Enqueued) {
                    DownloadedVideoItem(videoId = videoId, title = videoId, durationMs = 1_000L, status = DownloadStatus.QUEUED)
                } else null
            override fun reserveDownload(item: DownloadedVideoItem): DownloadEnqueueResult {
                val res = results[item.videoId] ?: DownloadEnqueueResult.Failed("未設定")
                if (res.isEnqueued) reservedItems[item.videoId] = item
                return res
            }
            override fun updateStatus(videoId: String, status: DownloadStatus, progressPercent: Int, errorMessage: String?) {
                if (status == DownloadStatus.FAILED) failedUpdates += videoId to errorMessage
                reservedItems[videoId]?.let { reservedItems[videoId] = it.copy(status = status, progressPercent = progressPercent, errorMessage = errorMessage) }
            }
            override fun updateStatusIfCurrent(
                videoId: String,
                expectedStatus: DownloadStatus,
                newStatus: DownloadStatus,
                progressPercent: Int,
                errorMessage: String?,
                expectedReservationId: String?,
            ): Boolean {
                val cur = getDownload(videoId) ?: return false
                if (cur.status != expectedStatus) return false
                if (expectedReservationId != null && cur.reservationId != expectedReservationId) return false
                updateStatus(videoId, newStatus, progressPercent, errorMessage)
                return true
            }
        }
        val manager = OfflineDownloadManager(
            downloadRepository = fakeRepo,
            offlineDownloader = null,
            startService = { id, _, _ ->
                if (throwOnServiceStart) error("FGS起動拒否")
                startedIds += id
            },
            syncQueuedAndAwait = { keys ->
                if (throwOnServiceStart) Result.failure(IllegalStateException("一括FGS拒否"))
                else Result.success(keys.toSet())
            },
        )

        assertTrue(manager.enqueueDownload("ss123", "ショート", 10_000L, allowShort = false) is DownloadEnqueueResult.Failed)

        results["sm0"] = DownloadEnqueueResult.Enqueued
        assertEquals(DownloadEnqueueResult.Enqueued, manager.enqueueDownload("sm0", "通常", 10_000L))
        assertEquals(listOf("sm0"), startedIds)

        results["sm1"] = DownloadEnqueueResult.AlreadyRegistered
        assertEquals(DownloadEnqueueResult.AlreadyRegistered, manager.enqueueDownload("sm1", "既登録", 10_000L))

        throwOnServiceStart = true
        assertTrue(manager.enqueueDownload("sm0", "FGS失敗", 10_000L) is DownloadEnqueueResult.ServiceStartFailed)
        assertTrue(failedUpdates.any { it.first == "sm0" })

        throwOnServiceStart = false
        results["sm2"] = DownloadEnqueueResult.AlreadyRegistered
        results["sm3"] = DownloadEnqueueResult.Failed("IO")
        results["sm4"] = DownloadEnqueueResult.Enqueued
        val batchResult = manager.enqueueBatch(
            videos = listOf(summary("ss1"), summary("sm2"), summary("sm3"), summary("sm4")),
            existingDownloads = emptyList(),
            downloadType = DownloadType.VIDEO_AND_DANMAKU,
        )
        assertEquals(BatchEnqueueResult(enqueuedCount = 1, skippedCount = 2, failedCount = 1), batchResult)
    }

    @Test
    fun `一括保存のキュー同期未確認IDでもDBがDOWNLOADINGやCOMPLETEDなら失敗扱いしない`() = runBlocking {
        val dbItems = linkedMapOf<String, DownloadedVideoItem>()
        val repo = object : DownloadRepository by unusedProxy() {
            override fun getAllDownloads() = flowOf(emptyList<DownloadedVideoItem>())
            override fun getDownload(videoId: String) = dbItems[videoId]
            override fun reserveDownload(item: DownloadedVideoItem): DownloadEnqueueResult {
                dbItems[item.videoId] = item
                return DownloadEnqueueResult.Enqueued
            }
            override fun updateStatus(videoId: String, status: DownloadStatus, progressPercent: Int, errorMessage: String?) {
                dbItems[videoId]?.let { dbItems[videoId] = it.copy(status = status, errorMessage = errorMessage) }
            }
            override fun updateStatusIfCurrent(
                videoId: String,
                expectedStatus: DownloadStatus,
                newStatus: DownloadStatus,
                progressPercent: Int,
                errorMessage: String?,
                expectedReservationId: String?,
            ): Boolean {
                val cur = dbItems[videoId] ?: return false
                if (cur.status != expectedStatus) return false
                if (expectedReservationId != null && cur.reservationId != expectedReservationId) return false
                dbItems[videoId] = cur.copy(status = newStatus, progressPercent = progressPercent, errorMessage = errorMessage)
                return true
            }
        }
        val manager = OfflineDownloadManager(
            downloadRepository = repo,
            offlineDownloader = null,
            startService = { _, _, _ -> },
            syncQueuedAndAwait = {
                // 同期応答が戻る前に先行ワーカーが sm_dl を実行中、sm_done を完了へ進めた状況
                dbItems["sm_dl"] = dbItems.getValue("sm_dl").copy(status = DownloadStatus.DOWNLOADING)
                dbItems["sm_done"] = dbItems.getValue("sm_done").copy(status = DownloadStatus.COMPLETED)
                Result.success(emptySet())
            },
        )

        val result = manager.enqueueBatch(
            videos = listOf(summary("sm_dl"), summary("sm_done"), summary("sm_miss")),
            existingDownloads = emptyList(),
            downloadType = DownloadType.VIDEO_AND_DANMAKU,
        )
        assertEquals(BatchEnqueueResult(enqueuedCount = 2, skippedCount = 0, failedCount = 1), result)
        assertEquals(DownloadStatus.DOWNLOADING, dbItems["sm_dl"]?.status)
        assertEquals(DownloadStatus.COMPLETED, dbItems["sm_done"]?.status)
        assertEquals(DownloadStatus.FAILED, dbItems["sm_miss"]?.status)
    }

    @Test
    fun `状態確認とFAILED更新の隙間でServiceがDOWNLOADINGへ進めても上書きせず失敗件数に含めない`() = runBlocking {
        val dbItems = linkedMapOf<String, DownloadedVideoItem>()
        val repo = object : DownloadRepository by unusedProxy() {
            override fun getAllDownloads() = flowOf(emptyList<DownloadedVideoItem>())
            override fun getDownload(videoId: String) = dbItems[videoId]
            override fun reserveDownload(item: DownloadedVideoItem): DownloadEnqueueResult {
                dbItems[item.videoId] = item
                return DownloadEnqueueResult.Enqueued
            }
            override fun updateStatusIfCurrent(
                videoId: String,
                expectedStatus: DownloadStatus,
                newStatus: DownloadStatus,
                progressPercent: Int,
                errorMessage: String?,
                expectedReservationId: String?,
            ): Boolean {
                // Manager が getDownload() で QUEUED 確認した直後・原子的更新直前に Service が DOWNLOADING へ遷移する競合を模擬
                if (videoId == "sm_race" && expectedStatus == DownloadStatus.QUEUED && newStatus == DownloadStatus.FAILED) {
                    dbItems[videoId] = dbItems.getValue(videoId).copy(status = DownloadStatus.DOWNLOADING)
                }
                val cur = dbItems[videoId] ?: return false
                if (cur.status != expectedStatus) return false
                if (expectedReservationId != null && cur.reservationId != expectedReservationId) return false
                dbItems[videoId] = cur.copy(status = newStatus, progressPercent = progressPercent, errorMessage = errorMessage)
                return true
            }
        }
        val manager = OfflineDownloadManager(
            downloadRepository = repo,
            offlineDownloader = null,
            startService = { _, _, _ -> },
            syncQueuedAndAwait = { Result.success(emptySet()) },
        )

        val result = manager.enqueueBatch(
            videos = listOf(summary("sm_race")),
            existingDownloads = emptyList(),
            downloadType = DownloadType.VIDEO_AND_DANMAKU,
        )
        assertEquals(BatchEnqueueResult(enqueuedCount = 1, skippedCount = 0, failedCount = 0), result)
        assertEquals(DownloadStatus.DOWNLOADING, dbItems["sm_race"]?.status)
        // 事前に FAILED へ遷移済みの実レコードに対して Service 側の QUEUED -> DOWNLOADING 遷移は拒否される
        dbItems["sm_other"] = DownloadedVideoItem(
            videoId = "sm_other",
            title = "sm_other",
            durationMs = 30_000L,
            status = DownloadStatus.FAILED,
            errorMessage = "先行失敗",
        )
        assertFalse(repo.updateStatusIfCurrent("sm_other", DownloadStatus.QUEUED, DownloadStatus.DOWNLOADING))
        assertEquals(DownloadStatus.FAILED, dbItems["sm_other"]?.status)
    }

    @Test
    fun `削除と再予約が同期間に起きても古い同期タイムアウトが新しい予約をFAILEDへ上書きしない`() = runBlocking {
        val dbItems = linkedMapOf<String, DownloadedVideoItem>()
        val repo = object : DownloadRepository by unusedProxy() {
            override fun getAllDownloads() = flowOf(emptyList<DownloadedVideoItem>())
            override fun getDownload(videoId: String) = dbItems[videoId]
            override fun reserveDownload(item: DownloadedVideoItem): DownloadEnqueueResult {
                dbItems[item.videoId] = item
                return DownloadEnqueueResult.Enqueued
            }
            override fun updateStatusIfCurrent(
                videoId: String,
                expectedStatus: DownloadStatus,
                newStatus: DownloadStatus,
                progressPercent: Int,
                errorMessage: String?,
                expectedReservationId: String?,
            ): Boolean {
                val cur = dbItems[videoId] ?: return false
                if (cur.status != expectedStatus) return false
                if (expectedReservationId != null && cur.reservationId != expectedReservationId) return false
                dbItems[videoId] = cur.copy(status = newStatus, progressPercent = progressPercent, errorMessage = errorMessage)
                return true
            }
        }
        var newReservationId = ""
        val manager = OfflineDownloadManager(
            downloadRepository = repo,
            offlineDownloader = null,
            startService = { _, _, _ -> },
            syncQueuedAndAwait = {
                // 同期待機中に sm_rebook が削除・別予約 ID で再予約された後、古い同期が失敗する競合を模擬
                val oldItem = dbItems.getValue("sm_rebook")
                newReservationId = "${oldItem.reservationId}-rebooked"
                dbItems["sm_rebook"] = oldItem.copy(
                    status = DownloadStatus.QUEUED,
                    reservationId = newReservationId,
                )
                Result.failure(IllegalStateException("timeout"))
            },
        )

        val result = manager.enqueueBatch(
            videos = listOf(summary("sm_rebook")),
            existingDownloads = emptyList(),
            downloadType = DownloadType.VIDEO_AND_DANMAKU,
        )
        assertEquals(
            BatchEnqueueResult(enqueuedCount = 0, skippedCount = 0, failedCount = 0, cancelledOrSupersededCount = 1),
            result,
        )
        assertEquals(DownloadStatus.QUEUED, dbItems["sm_rebook"]?.status)
        assertEquals(newReservationId, dbItems["sm_rebook"]?.reservationId)
    }

    private fun summary(id: String) = VideoSummary(
        contentId = id, title = id, viewCounter = 0, commentCounter = 0, likeCounter = 0,
        mylistCounter = 0, lengthSeconds = 30, thumbnailUrl = "", startTime = "",
    )

    private inline fun <reified T> unusedProxy(): T {
        val type = T::class.java
        return type.cast(Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, m, _ ->
            error("想定外呼び出し: ${m.name}")
        })!!
    }
}
