package com.github.stm7128.hycohyco.data.download

import com.github.stm7128.hycohyco.domain.model.DownloadEnqueueResult
import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.DownloadType
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.repository.DownloadRepository
import com.github.stm7128.hycohyco.ui.library.actionMessage
import java.io.IOException
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineDownloadQueueSyncTest {

    @Test
    fun `D01_D03 空予約拒否と別予約独立保持とキュー重複除外を検証する`() {
        val repo = InMemoryQueueSyncDownloadRepo().apply { db["sm1"] = syncTestItem("sm1", "res-1") }
        assertFalse(repo.markQueuedDownloadFailed("sm1", "失敗", expectedReservationId = ""))
        assertFalse(repo.markQueuedDownloadFailed("sm1", "失敗", expectedReservationId = "   "))
        assertEquals(DownloadStatus.QUEUED, repo.db["sm1"]?.status)

        val queue = ArrayDeque<OfflineDownloadTask>()
        val t1 = OfflineDownloadTask("sm1", "タイトル1", "res-1")
        val t2 = OfflineDownloadTask("sm1", "タイトル2", "res-2")
        queue.appendUnqueued(
            candidates = listOf(
                t1, t1, OfflineDownloadTask("sm2", "空白", ""), t2, OfflineDownloadTask("sm3", "実行中", "res-3")
            ),
            excludeKey = DownloadReservationKey("sm3", "res-3"),
        )
        assertEquals(listOf(t1, t2), queue.toList())

        // D01: Intent 解析純粋関数で欠落・空白予約 ID を破棄する
        assertEquals(null, parseStartDownloadTask(null, "sm1", "res-1", "t"))
        assertEquals(null, parseStartDownloadTask(OfflineDownloadService.ACTION_SYNC_QUEUED, "sm1", "res-1", "t"))
        assertEquals(null, parseStartDownloadTask(OfflineDownloadService.ACTION_START_DOWNLOAD, "", "res-1", "t"))
        assertEquals(null, parseStartDownloadTask(OfflineDownloadService.ACTION_START_DOWNLOAD, "sm1", null, "t"))
        assertEquals(null, parseStartDownloadTask(OfflineDownloadService.ACTION_START_DOWNLOAD, "sm1", "   ", "t"))
        assertEquals(
            OfflineDownloadTask("sm1", "sm1", "res-1"),
            parseStartDownloadTask(OfflineDownloadService.ACTION_START_DOWNLOAD, "sm1", "res-1", null),
        )
    }

    @Test
    fun `D04_D06_D12 同期9状態の3分類と例外耐性を検証する`() {
        val repo = InMemoryQueueSyncDownloadRepo().apply {
            db["sm_same_q"] = syncTestItem("sm_same_q", "r1", DownloadStatus.QUEUED)
            db["sm_miss_q"] = syncTestItem("sm_miss_q", "r2", DownloadStatus.QUEUED)
            db["sm_dl"] = syncTestItem("sm_dl", "r3", DownloadStatus.DOWNLOADING)
            db["sm_done"] = syncTestItem("sm_done", "r4", DownloadStatus.COMPLETED)
            db["sm_fail"] = syncTestItem("sm_fail", "r5", DownloadStatus.FAILED)
            db["sm_pause"] = syncTestItem("sm_pause", "r6", DownloadStatus.PAUSED)
            db["sm_superseded"] = syncTestItem("sm_superseded", "r7-new", DownloadStatus.QUEUED)
            db["sm_err"] = syncTestItem("sm_err", "r9", DownloadStatus.QUEUED)
            failReadsFor = setOf("sm_err")
        }
        val expected = mapOf(
            "sm_same_q" to "r1", "sm_miss_q" to "r2", "sm_dl" to "r3", "sm_done" to "r4",
            "sm_fail" to "r5", "sm_pause" to "r6", "sm_superseded" to "r7", "sm_deleted" to "r8", "sm_err" to "r9",
        )
        val outcome = confirmExpectedReservations(
            expectedReservations = expected,
            syncResult = Result.success(setOf(DownloadReservationKey("sm_same_q", "r1"))),
            downloadRepository = repo,
        )
        assertEquals(setOf("sm_same_q", "sm_dl", "sm_done"), outcome.confirmedIds)
        assertEquals(setOf("sm_miss_q", "sm_fail", "sm_pause", "sm_err"), outcome.failedIds)
        assertEquals(setOf("sm_superseded", "sm_deleted"), outcome.obsoleteIds)
        assertEquals(expected.size, outcome.confirmedIds.size + outcome.failedIds.size + outcome.obsoleteIds.size)
        assertEquals(DownloadStatus.FAILED, repo.db["sm_miss_q"]?.status)
        assertEquals(DownloadStatus.QUEUED, repo.db["sm_superseded"]?.status)
    }

    @Test
    fun `D09 全件削除済み一括予約とactionMessage表示を検証する`() = runBlocking {
        val repo = InMemoryQueueSyncDownloadRepo()
        val manager = OfflineDownloadManager(
            downloadRepository = repo,
            offlineDownloader = null,
            startService = { _, _, _ -> },
            syncQueuedAndAwait = { repo.db.clear(); Result.success(emptySet()) },
        )
        val result = manager.enqueueBatch(
            videos = listOf(
                VideoSummary("sm1", "sm1", 0, 0, 0, 0, 10, "", ""),
                VideoSummary("sm2", "sm2", 0, 0, 0, 0, 10, "", ""),
            ),
            existingDownloads = emptyList(),
            downloadType = DownloadType.VIDEO_AND_DANMAKU,
        )
        assertEquals(BatchEnqueueResult(0, 0, 0, cancelledOrSupersededCount = 2), result)
        assertTrue(result.actionMessage().contains("削除・更新済み 2件"))
    }

    @Test(timeout = 5_000)
    fun `D10_D11_D13 サービス同期は実行中キーを含め2フェーズ再読込と停止時waiter解放を行う`() = runBlocking {
        val controller = ServiceQueueSyncController()
        val runningTask = OfflineDownloadTask("sm_active", "実行中", "res-active")
        assertTrue(controller.enqueueTask(runningTask))
        assertEquals(runningTask, controller.takeNextTask())

        val firstReadEntered = CompletableDeferred<Unit>()
        val allowFirstReadFinish = CompletableDeferred<Unit>()
        var readCount = 0
        val (req1, w1) = OfflineDownloadQueueSyncNotifier.prepareWaiter()
        val (req2, w2) = OfflineDownloadQueueSyncNotifier.prepareWaiter()

        val driver = launch {
            controller.requestSync(
                syncRequestId = req1,
                scope = this,
                readTasks = {
                    readCount++
                    if (readCount == 1) {
                        firstReadEntered.complete(Unit)
                        allowFirstReadFinish.await()
                        listOf(OfflineDownloadTask("sm_q1", "Q1", "res-q1"))
                    } else {
                        listOf(OfflineDownloadTask("sm_q1", "Q1", "res-q1"), OfflineDownloadTask("sm_q2", "Q2", "res-q2"))
                    }
                },
                onTasksReady = {},
                onFinishedIdle = {},
            )
            firstReadEntered.await()
            controller.requestSync(syncRequestId = req2, scope = this, readTasks = { emptyList() }, onTasksReady = {}, onFinishedIdle = {})
            allowFirstReadFinish.complete(Unit)
        }
        driver.join()
        assertEquals(2, readCount)
        assertEquals(setOf(DownloadReservationKey("sm_active", "res-active"), DownloadReservationKey("sm_q1", "res-q1")), w1.await().getOrThrow())
        assertEquals(setOf(DownloadReservationKey("sm_active", "res-active"), DownloadReservationKey("sm_q1", "res-q1"), DownloadReservationKey("sm_q2", "res-q2")), w2.await().getOrThrow())

        val stalled = ServiceQueueSyncController()
        val (reqFail, wFail) = OfflineDownloadQueueSyncNotifier.prepareWaiter()
        val readEntered = CompletableDeferred<Unit>()
        val blockRead = CompletableDeferred<Unit>()
        val stalledJob = launch {
            stalled.requestSync(
                syncRequestId = reqFail,
                scope = this,
                readTasks = {
                    readEntered.complete(Unit)
                    blockRead.await()
                    emptyList()
                },
                onTasksReady = {},
                onFinishedIdle = {},
            )
            readEntered.await()
            stalled.failAllPendingWaiters(IllegalStateException("停止"))
            assertTrue(wFail.await().isFailure)
            blockRead.complete(Unit)
        }
        stalledJob.join()
    }

    @Test(timeout = 5_000)
    fun `D11_読込中待機currentと次フェーズ待機nextを同時にfailAllPendingWaitersで解放する`() = runBlocking {
        val controller = ServiceQueueSyncController()
        val (req1, w1) = OfflineDownloadQueueSyncNotifier.prepareWaiter()
        val (req2, w2) = OfflineDownloadQueueSyncNotifier.prepareWaiter()
        val firstReadEntered = CompletableDeferred<Unit>()
        val blockFirstRead = CompletableDeferred<Unit>()
        val job = launch {
            controller.requestSync(
                syncRequestId = req1,
                scope = this,
                readTasks = {
                    firstReadEntered.complete(Unit)
                    blockFirstRead.await()
                    emptyList()
                },
                onTasksReady = {},
                onFinishedIdle = {},
            )
            firstReadEntered.await()
            controller.requestSync(syncRequestId = req2, scope = this, readTasks = { emptyList() }, onTasksReady = {}, onFinishedIdle = {})
            controller.failAllPendingWaiters(IllegalStateException("同時強制停止"))
            assertTrue(w1.await().isFailure)
            assertTrue(w2.await().isFailure)
            blockFirstRead.complete(Unit)
        }
        job.join()
    }

    @Test
    fun `D12_状態更新時のDB例外でもクラッシュせずfailedへ分類される`() {
        val repo = InMemoryQueueSyncDownloadRepo().apply {
            db["sm_miss"] = syncTestItem("sm_miss", "r1", DownloadStatus.QUEUED)
            failUpdatesFor = setOf("sm_miss")
        }
        val outcome = confirmExpectedReservations(
            expectedReservations = mapOf("sm_miss" to "r1"),
            syncResult = Result.success(emptySet()),
            downloadRepository = repo,
        )
        assertEquals(setOf("sm_miss"), outcome.failedIds)
        assertTrue(outcome.confirmedIds.isEmpty())
        assertTrue(outcome.obsoleteIds.isEmpty())
    }
}

internal fun syncTestItem(
    id: String,
    reservationId: String,
    status: DownloadStatus = DownloadStatus.QUEUED,
    title: String = id,
) = DownloadedVideoItem(
    videoId = id, title = title, durationMs = 10_000L, status = status,
    ownerAccountKey = DownloadedVideoItem.ACCOUNT_KEY_GUEST, reservationId = reservationId,
)

internal class InMemoryQueueSyncDownloadRepo : DownloadRepository by syncUnusedProxy() {
    val db = linkedMapOf<String, DownloadedVideoItem>()
    var failReadsFor: Set<String> = emptySet()
    var failUpdatesFor: Set<String> = emptySet()

    override fun getAllDownloads() = flowOf(db.values.toList())
    override fun getDownload(videoId: String): DownloadedVideoItem? {
        if (videoId in failReadsFor) throw IOException("DB 読取失敗")
        return db[videoId]
    }
    override fun reserveDownload(item: DownloadedVideoItem): DownloadEnqueueResult {
        val cur = db[item.videoId]
        if (cur != null && cur.status != DownloadStatus.FAILED) return DownloadEnqueueResult.AlreadyRegistered
        db[item.videoId] = item
        return DownloadEnqueueResult.Enqueued
    }
    override fun updateProgressIfCurrent(videoId: String, expectedReservationId: String, progressPercent: Int): Boolean {
        if (expectedReservationId.isBlank()) return false
        val cur = db[videoId] ?: return false
        if (cur.status != DownloadStatus.DOWNLOADING || cur.reservationId != expectedReservationId) return false
        db[videoId] = cur.copy(progressPercent = progressPercent)
        return true
    }
    override fun updateStatusIfCurrent(
        videoId: String,
        expectedStatus: DownloadStatus,
        newStatus: DownloadStatus,
        progressPercent: Int,
        errorMessage: String?,
        expectedReservationId: String?,
    ): Boolean {
        if (videoId in failUpdatesFor) throw IOException("DB 書込失敗")
        if (expectedReservationId != null && expectedReservationId.isBlank()) return false
        val cur = db[videoId] ?: return false
        if (cur.status != expectedStatus) return false
        if (expectedReservationId != null && cur.reservationId != expectedReservationId) return false
        db[videoId] = cur.copy(status = newStatus, progressPercent = progressPercent, errorMessage = errorMessage)
        return true
    }
    override fun assignReservationIdIfEmpty(videoId: String, newReservationId: String): Boolean {
        if (newReservationId.isBlank()) return false
        val cur = db[videoId] ?: return false
        if (cur.status != DownloadStatus.QUEUED || cur.reservationId.isNotBlank()) return false
        db[videoId] = cur.copy(reservationId = newReservationId)
        return true
    }
    override fun markCompletedIfCurrent(
        videoId: String,
        expectedReservationId: String,
        mediaPath: String,
        commentsPath: String,
        thumbnailPath: String?,
        mediaSize: Long,
        commentsSize: Long,
    ): Boolean {
        if (expectedReservationId.isBlank()) return false
        val cur = db[videoId] ?: return false
        if (cur.status != DownloadStatus.DOWNLOADING || cur.reservationId != expectedReservationId) return false
        db[videoId] = cur.copy(
            status = DownloadStatus.COMPLETED, progressPercent = 100,
            mediaFilePath = mediaPath, commentsFilePath = commentsPath, thumbnailFilePath = thumbnailPath,
            mediaSizeBytes = mediaSize, commentsSizeBytes = commentsSize,
        )
        return true
    }
}

private inline fun <reified T> syncUnusedProxy(): T {
    val type = T::class.java
    return type.cast(Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, m, _ -> error("想定外: ${m.name}") })!!
}
