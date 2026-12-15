package com.github.stm7128.hycohyco.data.download

import com.github.stm7128.hycohyco.domain.model.DownloadEnqueueResult
import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.DownloadType
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.repository.DownloadRepository
import java.lang.reflect.Proxy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineBatchEnqueueF6Test {

    @Test
    fun `予約開始前とstateMutex待機中のキャンセルは予約0件でCancellationExceptionとなる`() = runBlocking {
        val db = LinkedHashMap<String, DownloadedVideoItem>()
        val repo = mapRepo(db)
        val manager = OfflineDownloadManager(repo, null, startService = { _, _, _ -> }, syncQueuedAndAwait = { Result.success(it.toSet()) })

        // 予約開始前のキャンセル
        val preCancelJob = launch(start = CoroutineStart.LAZY) {
            manager.enqueueBatch(listOf(video("sm1")), emptyList(), DownloadType.VIDEO_AND_DANMAKU)
        }
        preCancelJob.cancel()
        preCancelJob.join()
        assertTrue(preCancelJob.isCancelled)
        assertTrue(db.isEmpty())

        // stateMutex 待機中のキャンセル
        val stateMutex = Mutex()
        val ops = OfflineDownloadOperations()
        val mutexHeld = CompletableDeferred<Unit>()
        val releaseMutex = CompletableDeferred<Unit>()
        val holder = launch(Dispatchers.Default) {
            stateMutex.withLock {
                mutexHeld.complete(Unit)
                releaseMutex.await()
            }
        }
        mutexHeld.await()
        val waitingJob = launch(Dispatchers.Default) {
            executeBatchEnqueue(
                videos = listOf(video("sm1")),
                existingDownloads = emptyList(),
                downloadType = DownloadType.VIDEO_AND_DANMAKU,
                accountBinding = null,
                accountSessionTracker = null,
                stateMutex = stateMutex,
                downloadRepository = repo,
                offlineDownloadOperations = ops,
                recoverInterruptedDownloads = {},
                resolveCurrentAccountKey = { "guest" },
                confirmQueueSync = { QueueSyncOutcome(it.keys, emptySet(), emptySet()) },
            )
        }
        waitingJob.cancel()
        releaseMutex.complete(Unit)
        holder.join()
        waitingJob.join()
        assertTrue(waitingJob.isCancelled)
        assertTrue(db.isEmpty())
    }

    @Test
    fun `1件目予約直後のキャンセルとreserve自体のCancellationExceptionで残りを予約せず既予約分を回収可能にする`() = runBlocking {
        // 1件目予約成功直後のキャンセル
        val db1 = LinkedHashMap<String, DownloadedVideoItem>()
        lateinit var job1: kotlinx.coroutines.Job
        val repo1 = mapRepo(db1) { item ->
            if (item.videoId == "sm1") job1.cancel()
            DownloadEnqueueResult.Enqueued
        }
        val manager1 = OfflineDownloadManager(repo1, null, startService = { _, _, _ -> }, syncQueuedAndAwait = { Result.success(it.toSet()) })
        job1 = launch {
            manager1.enqueueBatch(listOf(video("sm1"), video("sm2"), video("sm3")), emptyList(), DownloadType.VIDEO_AND_DANMAKU)
        }
        job1.join()
        assertTrue(job1.isCancelled)
        assertEquals(setOf("sm1"), db1.keys)
        assertEquals(DownloadStatus.FAILED, db1["sm1"]?.status)

        // reserveDownload() 自体による CancellationException
        val db2 = LinkedHashMap<String, DownloadedVideoItem>()
        val repo2 = mapRepo(db2) { item ->
            if (item.videoId == "sm2") throw CancellationException("reserve cancelled")
            DownloadEnqueueResult.Enqueued
        }
        val manager2 = OfflineDownloadManager(repo2, null, startService = { _, _, _ -> }, syncQueuedAndAwait = { Result.success(it.toSet()) })
        val caught = runCatching {
            manager2.enqueueBatch(listOf(video("sm1"), video("sm2"), video("sm3")), emptyList(), DownloadType.VIDEO_AND_DANMAKU)
        }.exceptionOrNull()
        assertTrue(caught is CancellationException)
        assertEquals(setOf("sm1"), db2.keys)
        assertEquals(DownloadStatus.FAILED, db2["sm1"]?.status)
    }

    @Test
    fun `複数件予約後のsync前およびsync待機中のキャンセルで既予約分が回収可能となり削除や差し替え済みは誤操作しない`() = runBlocking {
        // 複数件予約後・キュー同期前のキャンセル
        val dbBeforeSync = LinkedHashMap<String, DownloadedVideoItem>()
        val ops = OfflineDownloadOperations()
        var syncCalled = false
        lateinit var jobBeforeSync: kotlinx.coroutines.Job
        val repoBeforeSync = mapRepo(dbBeforeSync) { item ->
            if (item.videoId == "sm2") jobBeforeSync.cancel()
            DownloadEnqueueResult.Enqueued
        }
        jobBeforeSync = launch {
            executeBatchEnqueue(
                videos = listOf(video("sm1"), video("sm2")),
                existingDownloads = emptyList(),
                downloadType = DownloadType.VIDEO_AND_DANMAKU,
                accountBinding = null,
                accountSessionTracker = null,
                stateMutex = Mutex(),
                downloadRepository = repoBeforeSync,
                offlineDownloadOperations = ops,
                recoverInterruptedDownloads = {},
                resolveCurrentAccountKey = { "guest" },
                confirmQueueSync = {
                    syncCalled = true
                    QueueSyncOutcome(it.keys, emptySet(), emptySet())
                },
            )
        }
        jobBeforeSync.join()
        assertTrue(jobBeforeSync.isCancelled)
        assertFalse(syncCalled)
        assertEquals(DownloadStatus.FAILED, dbBeforeSync["sm1"]?.status)
        assertEquals(DownloadStatus.FAILED, dbBeforeSync["sm2"]?.status)

        // キュー同期待機中のキャンセル（sm2 は削除済み、sm3 は差し替え済み）
        val dbDuringSync = LinkedHashMap<String, DownloadedVideoItem>()
        val syncEntered = CompletableDeferred<Unit>()
        val syncGate = CompletableDeferred<Result<Set<DownloadReservationKey>>>()
        val managerDuringSync = OfflineDownloadManager(
            downloadRepository = mapRepo(dbDuringSync),
            offlineDownloader = null,
            startService = { _, _, _ -> },
            syncQueuedAndAwait = {
                syncEntered.complete(Unit)
                syncGate.await()
            },
        )
        val jobDuringSync = launch {
            managerDuringSync.enqueueBatch(listOf(video("sm1"), video("sm2"), video("sm3")), emptyList(), DownloadType.VIDEO_AND_DANMAKU)
        }
        syncEntered.await()
        dbDuringSync.remove("sm2")
        val replaced = dbDuringSync.getValue("sm3").copy(reservationId = "new-res", status = DownloadStatus.QUEUED)
        dbDuringSync["sm3"] = replaced
        jobDuringSync.cancel()
        jobDuringSync.join()

        assertTrue(jobDuringSync.isCancelled)
        assertEquals(DownloadStatus.FAILED, dbDuringSync["sm1"]?.status)
        assertFalse(dbDuringSync.containsKey("sm2"))
        assertEquals("new-res", dbDuringSync["sm3"]?.reservationId)
        assertEquals(DownloadStatus.QUEUED, dbDuringSync["sm3"]?.status)
    }

    @Test
    fun `クラウド由来bindingありでTracker未注入なら検証を迂回せず中止する`() = runBlocking {
        val db = LinkedHashMap<String, DownloadedVideoItem>()
        val manager = OfflineDownloadManager(
            downloadRepository = mapRepo(db),
            offlineDownloader = null,
            startService = { _, _, _ -> },
            syncQueuedAndAwait = { Result.success(it.toSet()) },
            accountSessionTracker = null,
        )
        val res = manager.enqueueBatch(
            videos = listOf(video("sm1")),
            existingDownloads = emptyList(),
            downloadType = DownloadType.VIDEO_AND_DANMAKU,
            accountBinding = BatchEnqueueAccountBinding("user:1", 1L),
        )
        assertTrue(res.abortedBySessionChange)
        assertEquals(1, res.unattemptedCount)
        assertTrue(db.isEmpty())
    }

    private fun mapRepo(
        db: MutableMap<String, DownloadedVideoItem>,
        onReserve: (DownloadedVideoItem) -> DownloadEnqueueResult = { DownloadEnqueueResult.Enqueued },
    ): DownloadRepository = object : DownloadRepository by f6UnusedProxy() {
        override fun getAllDownloads(): Flow<List<DownloadedVideoItem>> = flowOf(db.values.toList())
        override fun getDownload(videoId: String): DownloadedVideoItem? = db[videoId]
        override fun reserveDownload(item: DownloadedVideoItem): DownloadEnqueueResult {
            val res = onReserve(item)
            if (res is DownloadEnqueueResult.Enqueued) db[item.videoId] = item
            return res
        }
        override fun updateStatusIfCurrent(
            videoId: String,
            expectedStatus: DownloadStatus,
            newStatus: DownloadStatus,
            progressPercent: Int,
            errorMessage: String?,
            expectedReservationId: String?,
        ): Boolean {
            val cur = db[videoId] ?: return false
            if (cur.status != expectedStatus) return false
            if (expectedReservationId != null && cur.reservationId != expectedReservationId) return false
            db[videoId] = cur.copy(status = newStatus, progressPercent = progressPercent, errorMessage = errorMessage)
            return true
        }
    }

    private fun video(id: String) = VideoSummary(id, id, 1, 0, 0, 0, 60, "", "")
}

private inline fun <reified T> f6UnusedProxy(): T = T::class.java.let { t ->
    t.cast(Proxy.newProxyInstance(t.classLoader, arrayOf(t)) { _, m, _ -> error("想定外: ${m.name}") })!!
}
