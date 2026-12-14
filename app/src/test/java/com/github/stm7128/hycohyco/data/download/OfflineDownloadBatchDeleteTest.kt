package com.github.stm7128.hycohyco.data.download

import com.github.stm7128.hycohyco.domain.model.BatchDownloadDeleteResult
import com.github.stm7128.hycohyco.domain.model.DownloadDeleteOutcome
import com.github.stm7128.hycohyco.domain.model.DownloadDeleteTarget
import com.github.stm7128.hycohyco.domain.model.DownloadEnqueueResult
import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem
import com.github.stm7128.hycohyco.domain.model.LocalPlaylist
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem
import com.github.stm7128.hycohyco.domain.repository.DownloadRepository
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import com.github.stm7128.hycohyco.ui.library.LibrarySelectionScope
import com.github.stm7128.hycohyco.ui.library.LibraryViewModel
import com.github.stm7128.hycohyco.ui.library.buildBatchDownloadDeleteMessage
import com.github.stm7128.hycohyco.ui.library.deleteSelectedDownloads
import com.github.stm7128.hycohyco.ui.library.enterSelectionMode
import java.io.IOException
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OfflineDownloadBatchDeleteTest {

    @Test(timeout = 5_000)
    fun `L05 一括削除は別予約Workerを停止せずIO失敗や削除中を隔離して後続を継続する`() = runBlocking {
        val db = linkedMapOf(
            "sm_ok" to item("sm_ok", "r-ok", DownloadStatus.COMPLETED),
            "sm_rebooked" to item("sm_rebooked", "r-new", DownloadStatus.DOWNLOADING),
            "sm_fail_io" to item("sm_fail_io", "r-io", DownloadStatus.COMPLETED),
            "sm_deleted" to item("sm_deleted", "r-del", DownloadStatus.COMPLETED),
        )
        db.remove("sm_deleted")
        val deletedFiles = mutableListOf<String>()
        val repo = repoFor(db)
        val ops = OfflineDownloadOperations()

        val rebookedCancelled = CompletableDeferred<Unit>()
        val rebookedRunning = CompletableDeferred<Unit>()
        val allowFinish = CompletableDeferred<Unit>()
        val worker = launch(start = CoroutineStart.UNDISPATCHED) {
            ops.runTask(
                videoId = "sm_rebooked",
                onCancelled = { rebookedCancelled.complete(Unit) },
                onFailure = {},
                download = {
                    rebookedRunning.complete(Unit)
                    allowFinish.await()
                },
            )
        }
        rebookedRunning.await()

        val result = deleteDownloadTargetsBatch(
            targets = listOf(
                DownloadDeleteTarget("sm_ok", "r-ok"),
                DownloadDeleteTarget("sm_rebooked", "r-old"),
                DownloadDeleteTarget("sm_fail_io", "r-io"),
                DownloadDeleteTarget("sm_deleted", "r-del"),
            ),
        ) { target ->
            deleteSingleDownloadTarget(
                target = target,
                downloadRepository = repo,
                deleteFiles = { id ->
                    if (id == "sm_fail_io") throw IOException("削除権限エラー")
                    deletedFiles += id
                },
                operations = ops,
            )
        }

        assertFalse(rebookedCancelled.isCompleted)
        allowFinish.complete(Unit)
        worker.join()

        assertEquals(
            BatchDownloadDeleteResult(deletedCount = 1, obsoleteCount = 2, alreadyDeletingCount = 0, failedCount = 1),
            result,
        )
        assertNull(db["sm_ok"])
        assertNotNull(db["sm_rebooked"])
        assertNotNull(db["sm_fail_io"])
        assertEquals(listOf("sm_ok"), deletedFiles)
        assertTrue(buildBatchDownloadDeleteMessage(result).contains("1件のダウンロードを削除しました"))
        assertTrue(buildBatchDownloadDeleteMessage(result).contains("削除に失敗 1件"))
    }

    @Test(timeout = 5_000)
    fun `L05b_削除中ALREADY_DELETING混在でもdeletedCountを水増しせず独立集計する`() = runBlocking {
        val db = linkedMapOf(
            "sm_ok" to item("sm_ok", "r-ok", DownloadStatus.COMPLETED),
            "sm_busy" to item("sm_busy", "r-busy", DownloadStatus.COMPLETED),
        )
        val repo = repoFor(db)
        val ops = OfflineDownloadOperations()
        val busyEntered = CompletableDeferred<Unit>()
        val busyRelease = CompletableDeferred<Unit>()
        val busyJob = launch {
            ops.delete(
                videoId = "sm_busy",
                shouldProceedDelete = { true },
                deleteFilesAndRecord = {
                    busyEntered.complete(Unit)
                    runBlocking { busyRelease.await() }
                    1
                },
            )
        }
        busyEntered.await()

        val result = deleteDownloadTargetsBatch(
            targets = listOf(DownloadDeleteTarget("sm_ok", "r-ok"), DownloadDeleteTarget("sm_busy", "r-busy")),
        ) { target ->
            deleteSingleDownloadTarget(target, repo, deleteFiles = {}, operations = ops)
        }
        busyRelease.complete(Unit)
        busyJob.join()

        assertEquals(BatchDownloadDeleteResult(deletedCount = 1, obsoleteCount = 0, alreadyDeletingCount = 1, failedCount = 0), result)
        val message = buildBatchDownloadDeleteMessage(result)
        assertTrue(message.contains("1件のダウンロードを削除しました"))
        assertTrue(message.contains("削除中 1件"))
    }

    @Test(timeout = 5_000)
    fun `L12 ファイル削除失敗やDB削除失敗でFAILEDを返し削除中の同一動画再予約を拒否する`() = runBlocking {
        val db = linkedMapOf("sm1" to item("sm1", "r-1", DownloadStatus.COMPLETED))
        var failDbDelete = true
        val repo = object : DownloadRepository by unusedProxy() {
            override fun getAllDownloads() = flowOf(db.values.toList())
            override fun getDownload(videoId: String) = db[videoId]
            override fun deleteDownloadIfCurrent(videoId: String, expectedReservationId: String): Int {
                if (failDbDelete) error("SQLite 書き込みエラー")
                val cur = db[videoId] ?: return 0
                if (cur.reservationId != expectedReservationId) return 0
                db.remove(videoId)
                return 1
            }
        }
        val ops = OfflineDownloadOperations()
        val ioEntered = CompletableDeferred<Unit>()
        val releaseIo = CompletableDeferred<Unit>()
        val deletingJob = launch {
            ops.delete(
                videoId = "sm1",
                shouldProceedDelete = { true },
                deleteFilesAndRecord = {
                    ioEntered.complete(Unit)
                    runBlocking { releaseIo.await() }
                    repo.deleteDownloadIfCurrent("sm1", "r-1")
                },
            )
        }
        ioEntered.await()
        assertEquals(
            DownloadEnqueueResult.DeletingInProgress,
            ops.reserve("sm1") { error("削除中に予約した") },
        )
        releaseIo.complete(Unit)
        deletingJob.join()

        // DB 削除失敗後は行が残っており、再削除時は成功できる
        assertNotNull(db["sm1"])
        val outcomeFailed = deleteSingleDownloadTarget(
            target = DownloadDeleteTarget("sm1", "r-1"),
            downloadRepository = repo,
            deleteFiles = {},
            operations = ops,
        )
        assertEquals(DownloadDeleteOutcome.FAILED, outcomeFailed)
        assertNotNull(db["sm1"])

        failDbDelete = false
        val outcomeSuccess = deleteSingleDownloadTarget(
            target = DownloadDeleteTarget("sm1", "r-1"),
            downloadRepository = repo,
            deleteFiles = {},
            operations = ops,
        )
        assertEquals(DownloadDeleteOutcome.DELETED, outcomeSuccess)
        assertNull(db["sm1"])
    }

    @Test(timeout = 5_000)
    fun `LibraryViewModel一括削除後に選択モードを解除して結果メッセージを表示する`() = runBlocking {
        val db = linkedMapOf(
            "sm1" to item("sm1", "r1", DownloadStatus.COMPLETED),
            "sm2" to item("sm2", "r2", DownloadStatus.COMPLETED),
        )
        val repo = repoFor(db)
        val manager = OfflineDownloadManager(
            downloadRepository = repo,
            offlineDownloader = null,
            startService = { _, _, _ -> },
            syncQueuedAndAwait = { Result.success(emptySet()) },
        )
        val libRepo = object : LibraryRepository by unusedProxy() {
            override fun getWatchHistory() = flowOf(emptyList<WatchHistoryItem>())
            override fun getPlaylists() = flowOf(emptyList<LocalPlaylist>())
        }
        val vmScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val vm = LibraryViewModel(libraryRepository = libRepo, offlineDownloadManager = manager, requestScope = vmScope)
            vm.enterSelectionMode(LibrarySelectionScope.DOWNLOADS, setOf("sm1", "sm2"), initialKey = "sm1")
            vm.deleteSelectedDownloads(listOf(DownloadDeleteTarget("sm1", "r1")))
            while (vm.uiState.value.selectionState.isBusy) {
                delay(10)
            }
            assertFalse(vm.uiState.value.selectionState.isActive)
            assertEquals("1件のダウンロードを削除しました", vm.uiState.value.actionMessage)
        } finally {
            vmScope.cancel()
        }
    }

    private fun repoFor(db: MutableMap<String, DownloadedVideoItem>): DownloadRepository =
        object : DownloadRepository by unusedProxy() {
            override fun getAllDownloads() = flowOf(db.values.toList())
            override fun getDownload(videoId: String) = db[videoId]
            override fun deleteDownloadIfCurrent(videoId: String, expectedReservationId: String): Int {
                val cur = db[videoId] ?: return 0
                if (cur.reservationId != expectedReservationId) return 0
                db.remove(videoId)
                return 1
            }
        }

    private fun item(id: String, reservationId: String, status: DownloadStatus) = DownloadedVideoItem(
        videoId = id, title = id, durationMs = 10_000L, status = status, reservationId = reservationId,
    )

    private inline fun <reified T> unusedProxy(): T {
        val type = T::class.java
        return type.cast(Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, m, _ -> error("想定外: ${m.name}") })!!
    }
}
