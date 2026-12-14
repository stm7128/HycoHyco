package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.data.download.OfflineDownloadManager
import com.github.stm7128.hycohyco.data.download.StartupRecoveryAction
import com.github.stm7128.hycohyco.data.download.applyStartupRecoveryFailActions
import com.github.stm7128.hycohyco.domain.model.DownloadDeleteTarget
import com.github.stm7128.hycohyco.domain.model.DownloadEnqueueResult
import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.DownloadType
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem
import com.github.stm7128.hycohyco.domain.model.LocalPlaylist
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem
import com.github.stm7128.hycohyco.domain.repository.DownloadRepository
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import java.lang.reflect.Proxy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M68-F4 回帰テスト（FR-19〜FR-23）：
 * 単体 DL 予約一致削除・8 画面共通再照合・6 段階 Back 優先順位・ニコる選択中クリック抑止・起動時空予約 ID 厳密一致。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryBatchConfirmAndSingleDeleteTest {

    @Test
    fun `FR-19_DL単体削除確認後に再予約された場合OBSOLETEとなり新予約とファイルを保護する`() = runTest {
        val db = linkedMapOf(
            "smA" to downloadItem(videoId = "smA", reservationId = "res-2", status = DownloadStatus.COMPLETED),
        )
        var deletedFilesCalls = 0
        val downloadRepo = object : DownloadRepository by unusedProxy() {
            override fun getAllDownloads() = MutableStateFlow(db.values.toList())
            override fun getDownload(videoId: String) = db[videoId]
            override fun deleteDownloadIfCurrent(videoId: String, expectedReservationId: String): Int {
                val cur = db[videoId] ?: return 0
                if (expectedReservationId.isBlank() || cur.reservationId != expectedReservationId) return 0
                db.remove(videoId)
                return 1
            }
        }
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val manager = OfflineDownloadManager(
            downloadRepository = downloadRepo,
            offlineDownloader = null,
            startService = { _, _, _ -> },
            syncQueuedAndAwait = { Result.success(emptySet()) },
            deletePartialFiles = { deletedFilesCalls++ },
        )
        val localRepo = object : LibraryRepository by unusedProxy() {
            override fun getWatchHistory(): Flow<List<WatchHistoryItem>> = emptyFlow()
            override fun getPlaylists(): Flow<List<LocalPlaylist>> = emptyFlow()
        }
        val vm = LibraryViewModel(localRepo, offlineDownloadManager = manager, requestScope = scope)

        // res-1 で確認ダイアログを開いた後、実行前に res-2 へ再予約されたケース
        vm.deleteSingleDownload(DownloadDeleteTarget(videoId = "smA", reservationId = "res-1"))?.join()

        assertEquals(0, deletedFilesCalls)
        assertNotNull(db["smA"])
        assertEquals("res-2", db["smA"]?.reservationId)
        assertEquals("予約内容が更新または削除済みのため中断しました", vm.uiState.value.actionMessage)

        // 一致する res-2 なら削除成功
        vm.deleteSingleDownload(DownloadDeleteTarget(videoId = "smA", reservationId = "res-2"))?.join()
        assertNull(db["smA"])
        assertEquals("ダウンロードを削除しました", vm.uiState.value.actionMessage)
    }

    @Test
    fun `FR-20_確認ダイアログ確定時の変化でReconfirmまたはCloseとなり旧対象を黙って実行しない`() {
        val base = BatchConfirmSnapshot(
            scope = LibrarySelectionScope.WATCH_LATER,
            detailId = null,
            sessionGeneration = 1L,
            visibleKeys = setOf("10", "20"),
            selectedKeys = setOf("10", "20"),
            payloadTargets = listOf(10L, 20L),
            confirmToken = 7L,
        )

        // 1. 変化なし -> Execute
        val exact = resolveBatchConfirmAction(
            snapshot = base,
            currentScope = LibrarySelectionScope.WATCH_LATER,
            currentDetailId = null,
            currentSessionGeneration = 1L,
            currentVisibleKeys = setOf("10", "20"),
            currentEffectiveSelected = setOf("10", "20"),
            currentPayloadTargets = listOf(10L, 20L),
        )
        assertEquals(BatchConfirmResolution.Execute(listOf(10L, 20L), 7L), exact)

        // 2. 一覧減少で選択件数変化 -> Reconfirm (自動実行しない)
        val reduced = resolveBatchConfirmAction(
            snapshot = base,
            currentScope = LibrarySelectionScope.WATCH_LATER,
            currentDetailId = null,
            currentSessionGeneration = 1L,
            currentVisibleKeys = setOf("10"),
            currentEffectiveSelected = setOf("10"),
            currentPayloadTargets = listOf(10L),
        )
        assertTrue(reduced is BatchConfirmResolution.Reconfirm)
        val reconfirm = reduced as BatchConfirmResolution.Reconfirm
        assertTrue(reconfirm.updated.needsReconfirm)
        assertEquals(listOf(10L), reconfirm.updated.payloadTargets)

        // 3. 空集合またはセッション交代・別詳細 -> Close
        assertEquals(
            BatchConfirmResolution.Close,
            resolveBatchConfirmAction(
                snapshot = base,
                currentScope = LibrarySelectionScope.WATCH_LATER,
                currentDetailId = null,
                currentSessionGeneration = 1L,
                currentVisibleKeys = emptySet(),
                currentEffectiveSelected = emptySet(),
                currentPayloadTargets = emptyList(),
            ),
        )
        assertEquals(
            BatchConfirmResolution.Close,
            resolveBatchConfirmAction(
                snapshot = base,
                currentScope = LibrarySelectionScope.WATCH_LATER,
                detailChangedCheck(base),
                currentSessionGeneration = 2L,
                currentVisibleKeys = setOf("10", "20"),
                currentEffectiveSelected = setOf("10", "20"),
                currentPayloadTargets = listOf(10L, 20L),
            ),
        )
    }

    @Test
    fun `FR-21_FR-22_6段階Back優先順位とニコる選択中クリック抑止を検証する`() {
        assertEquals(
            LibraryBackDecision.CONSUME_BUSY_SELECTION,
            resolveLibraryBackDecision(
                isPlayerExpanded = false,
                hasActiveOverlay = false,
                hasBatchSheetOpen = false,
                hasInnerDialogOpen = false,
                selectionActive = true,
                selectionBusy = true,
                isPlaylistReorderMode = true,
                hasActivePlaylist = true,
                hasActiveCloudMylist = false,
            ),
        )
        assertEquals(
            LibraryBackDecision.EXIT_PLAYLIST_REORDER_MODE,
            resolveLibraryBackDecision(
                isPlayerExpanded = false,
                hasActiveOverlay = false,
                hasBatchSheetOpen = false,
                hasInnerDialogOpen = false,
                selectionActive = false,
                selectionBusy = false,
                isPlaylistReorderMode = true,
                hasActivePlaylist = true,
                hasActiveCloudMylist = false,
            ),
        )
        assertEquals(
            LibraryBackDecision.CLOSE_PLAYLIST_DETAIL,
            resolveLibraryBackDecision(
                isPlayerExpanded = false,
                hasActiveOverlay = false,
                hasBatchSheetOpen = false,
                hasInnerDialogOpen = false,
                selectionActive = false,
                selectionBusy = false,
                isPlaylistReorderMode = false,
                hasActivePlaylist = true,
                hasActiveCloudMylist = false,
            ),
        )
        assertEquals(
            LibraryBackDecision.NONE,
            resolveLibraryBackDecision(
                isPlayerExpanded = false,
                hasActiveOverlay = false,
                hasBatchSheetOpen = false,
                hasInnerDialogOpen = true,
                selectionActive = true,
                selectionBusy = false,
                isPlaylistReorderMode = false,
                hasActivePlaylist = false,
                hasActiveCloudMylist = false,
            ),
        )

        var fired = false
        assertNull(resolveNicoruChildClick(isSelectionMode = true) { fired = true })
        val enabled = resolveNicoruChildClick(isSelectionMode = false) { fired = true }
        assertNotNull(enabled)
        enabled!!.invoke()
        assertTrue(fired)
    }

    @Test
    fun `FR-23_起動時復旧の空予約IDはlegacy専用メソッドで更新しnullワイルドカードを渡さない`() = runTest {
        val db = linkedMapOf(
            "sm_legacy" to downloadItem(videoId = "sm_legacy", reservationId = "", status = DownloadStatus.QUEUED),
            "sm_new" to downloadItem(videoId = "sm_new", reservationId = "res-new", status = DownloadStatus.QUEUED),
        )
        var legacyCalls = 0
        val currentReservationArgs = mutableListOf<String?>()
        val repo = object : DownloadRepository by unusedProxy() {
            override fun getDownload(videoId: String) = db[videoId]
            override fun updateStatusIfLegacyEmptyReservation(
                videoId: String,
                expectedStatus: DownloadStatus,
                newStatus: DownloadStatus,
                progressPercent: Int,
                errorMessage: String?,
            ): Boolean {
                legacyCalls++
                val cur = db[videoId] ?: return false
                if (cur.status != expectedStatus || cur.reservationId.isNotEmpty()) return false
                db[videoId] = cur.copy(status = newStatus, errorMessage = errorMessage)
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
                currentReservationArgs += expectedReservationId
                val cur = db[videoId] ?: return false
                if (expectedReservationId.isNullOrBlank() || cur.status != expectedStatus || cur.reservationId != expectedReservationId) return false
                db[videoId] = cur.copy(status = newStatus, errorMessage = errorMessage)
                return true
            }
        }
        applyStartupRecoveryFailActions(
            failActions = listOf(
                StartupRecoveryAction("sm_legacy", "", DownloadStatus.QUEUED, "中断", true),
                StartupRecoveryAction("sm_new", "res-new", DownloadStatus.QUEUED, "中断", true),
            ),
            downloadRepository = repo,
            deletePartialFiles = {},
        )
        assertEquals(1, legacyCalls)
        assertEquals(listOf("res-new"), currentReservationArgs)
        assertEquals(DownloadStatus.FAILED, db["sm_legacy"]?.status)
        assertEquals(DownloadStatus.FAILED, db["sm_new"]?.status)
    }

    private fun detailChangedCheck(snapshot: BatchConfirmSnapshot<*>): String? = snapshot.detailId

    private fun downloadItem(videoId: String, reservationId: String, status: DownloadStatus) = DownloadedVideoItem(
        videoId = videoId,
        reservationId = reservationId,
        title = videoId,
        ownerName = "投稿者",
        ownerAccountKey = DownloadedVideoItem.ACCOUNT_KEY_GUEST,
        durationMs = 60_000L,
        downloadType = DownloadType.VIDEO_AND_DANMAKU,
        status = status,
        progressPercent = if (status == DownloadStatus.COMPLETED) 100 else 0,
        createdAt = 1L,
    )

    private inline fun <reified T> unusedProxy(): T {
        val type = T::class.java
        return type.cast(Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, m, _ ->
            error("想定外呼び出し: ${m.name}")
        })!!
    }
}
