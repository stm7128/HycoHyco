package com.github.stm7128.hycohyco.data.download

import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class OfflineDownloadReservationExecTest {

    @Test
    fun `D02_D07 別予約へ差し替えられた後に旧タスクが進捗完了失敗や削除を実行しない`() = runBlocking {
        val repo = InMemoryQueueSyncDownloadRepo()
        repo.db["sm1"] = syncTestItem("sm1", "res-new", DownloadStatus.QUEUED, title = "新タイトル")
        val oldTask = OfflineDownloadTask("sm1", "旧タイトル", "res-old")
        var progressCalled = false
        val completedTitle = executeReservedDownload(
            downloadRepository = repo,
            task = oldTask,
            elapsedRealtimeMs = { 0L },
            onStarted = { error("旧予約で開始した") },
            onProgressUpdated = { _, _ -> progressCalled = true },
            downloadBlock = { _, _, _ -> error("旧予約でDLした") },
        )
        assertNull(completedTitle)
        assertFalse(progressCalled)
        assertEquals(DownloadStatus.QUEUED, repo.db["sm1"]?.status)

        repo.db["sm1"] = syncTestItem("sm1", "res-new", DownloadStatus.DOWNLOADING, title = "新タイトル")
        var deleted = false
        val failTitle = recordReservedDownloadFailure(
            downloadRepository = repo,
            deleteDownloadedFiles = { deleted = true },
            task = oldTask,
            message = "旧失敗",
            notify = true,
        )
        assertNull(failTitle)
        assertFalse(deleted)
        assertEquals(DownloadStatus.DOWNLOADING, repo.db["sm1"]?.status)

        // 実行中タスク自体が途中で別予約へ差し替えられた場合も進捗と完了を書き込まない
        val activeTask = OfflineDownloadTask("sm2", "現行", "res-1")
        repo.db["sm2"] = syncTestItem("sm2", "res-1", DownloadStatus.QUEUED, title = "DBタイトル")
        var progressEvents = 0
        val finishedTitle = executeReservedDownload(
            downloadRepository = repo,
            task = activeTask,
            elapsedRealtimeMs = { 1000L },
            onStarted = {},
            onProgressUpdated = { _, _ -> progressEvents++ },
            downloadBlock = { _, _, onProgress ->
                onProgress(100)
                repo.db["sm2"] = syncTestItem("sm2", "res-2", DownloadStatus.QUEUED)
                OfflineDownloader.DownloadResult("/m", "/c", null, 10L, 5L)
            },
        )
        assertNull(finishedTitle)
        assertEquals(1, progressEvents)
        assertEquals("res-2", repo.db["sm2"]?.reservationId)
        assertEquals(DownloadStatus.QUEUED, repo.db["sm2"]?.status)
    }

    @Test
    fun `D08 起動時復旧は空reservationIdへ新規UUIDを採番しresumableTasksへ反映する`() = runBlocking {
        val repo = InMemoryQueueSyncDownloadRepo()
        repo.db["sm_empty"] = syncTestItem("sm_empty", "", DownloadStatus.QUEUED)
        repo.db["sm_fail_missing"] = syncTestItem("sm_fail_missing", "", DownloadStatus.FAILED)
        val rawTasks = listOf(
            OfflineDownloadTask("sm_empty", "empty", ""),
            OfflineDownloadTask("sm_fail_missing", "failed", ""),
        )
        var seq = 0
        val prepared = prepareResumableTasksWithReservationIds(rawTasks, repo) { "uuid-${++seq}" }
        assertEquals(listOf(OfflineDownloadTask("sm_empty", "empty", "uuid-1")), prepared)
        assertEquals("uuid-1", repo.db["sm_empty"]?.reservationId)

        // recover 用失敗遷移も一致する予約 ID のみ FAILED に遷移させる
        repo.db["sm_rec"] = syncTestItem("sm_rec", "res-now", DownloadStatus.DOWNLOADING)
        applyStartupRecoveryFailActions(
            listOf(StartupRecoveryAction("sm_rec", "res-old", DownloadStatus.DOWNLOADING, "旧中断", true)),
            repo,
            deletePartialFiles = { error("予約不一致でファイル削除した") },
        )
        assertEquals(DownloadStatus.DOWNLOADING, repo.db["sm_rec"]?.status)
    }

    @Test
    fun `D08_OfflineDownloadManager起動時復旧が旧空予約へ採番しsyncQueuedAndAwaitへ渡す`() = runBlocking {
        val repo = InMemoryQueueSyncDownloadRepo().apply {
            db["sm_legacy"] = syncTestItem("sm_legacy", reservationId = "", status = DownloadStatus.QUEUED)
            db["sm_active"] = syncTestItem("sm_active", reservationId = "res-ok", status = DownloadStatus.QUEUED)
        }
        var syncedKeys: Set<DownloadReservationKey> = emptySet()
        val manager = OfflineDownloadManager(
            downloadRepository = repo,
            offlineDownloader = null,
            startService = { _, _, _ -> },
            syncQueuedAndAwait = {
                syncedKeys = repo.db.values
                    .filter { it.status == DownloadStatus.QUEUED && it.reservationId.isNotBlank() }
                    .map { DownloadReservationKey(it.videoId, it.reservationId) }
                    .toSet()
                Result.success(syncedKeys)
            },
        )

        manager.recoverInterruptedDownloads()

        val assignedId = repo.db["sm_legacy"]?.reservationId.orEmpty()
        assertFalse(assignedId.isBlank())
        assertEquals(DownloadStatus.QUEUED, repo.db["sm_legacy"]?.status)
        assertEquals(
            setOf(
                DownloadReservationKey("sm_legacy", assignedId),
                DownloadReservationKey("sm_active", "res-ok"),
            ),
            syncedKeys,
        )
    }
}
