package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.data.download.BatchEnqueueAccountBinding
import com.github.stm7128.hycohyco.domain.model.DownloadType
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal enum class BatchDownloadOrigin {
    LOCAL_PLAYLIST,
    WATCH_LATER,
    CLOUD_MYLIST,
}

internal data class BatchDownloadSnapshot(
    val origin: BatchDownloadOrigin,
    val detailId: String?,
    val sessionGeneration: Long,
    val videos: List<VideoSummary>,
)

internal fun isBatchDownloadTargetCurrent(
    state: LibraryUiState,
    snapshot: BatchDownloadSnapshot,
): Boolean = when (snapshot.origin) {
    BatchDownloadOrigin.LOCAL_PLAYLIST -> state.activePlaylist?.id == snapshot.detailId
    BatchDownloadOrigin.WATCH_LATER ->
        state.isUserLoggedIn &&
            state.sessionGeneration == snapshot.sessionGeneration &&
            state.selectedSubTab == LibrarySubTab.MYLIST &&
            state.selectedMylistSubTab == MylistSubTab.WATCH_LATER &&
            state.activePlaylist == null &&
            state.activeCloudMylist == null
    BatchDownloadOrigin.CLOUD_MYLIST ->
        state.isUserLoggedIn &&
            state.sessionGeneration == snapshot.sessionGeneration &&
            state.activePlaylist == null &&
            state.activeCloudMylist?.id?.toString() == snapshot.detailId
}

/**
 * 通知許可待機中を含めて対象一覧・アカウント世代を照合し、表示中の並び順で一括ダウンロードを予約する。
 */
internal fun LibraryViewModel.enqueueBatchDownloads(
    snapshot: BatchDownloadSnapshot,
    downloadType: DownloadType,
): Job? {
    val guard = currentSessionGuard()
    val state = uiState.value
    val isValid = if (snapshot.origin == BatchDownloadOrigin.LOCAL_PLAYLIST) {
        isBatchDownloadTargetCurrent(state, snapshot)
    } else {
        isSessionCurrent(guard) &&
            guard.generation == snapshot.sessionGeneration &&
            isBatchDownloadTargetCurrent(state, snapshot)
    }
    if (!isValid) {
        updateUiState { it.copy(actionMessage = "表示対象またはアカウントが変更されたため一括保存を中止しました") }
        return null
    }
    val binding = if (snapshot.origin == BatchDownloadOrigin.LOCAL_PLAYLIST) {
        null
    } else {
        BatchEnqueueAccountBinding(
            ownerAccountKey = DownloadedVideoItem.accountKeyForSession(guard.userId, guard.isLoggedIn),
            expectedSessionGeneration = guard.generation,
        )
    }
    return launchBatchDownloads(snapshot.videos, downloadType, accountBinding = binding, expectedGuard = if (binding != null) guard else null)
}

fun LibraryViewModel.enqueueBatchDownloads(
    videos: List<VideoSummary>,
    downloadType: DownloadType,
    accountBinding: BatchEnqueueAccountBinding? = null,
    expectedGuard: SessionRequestGuard? = null,
) {
    launchBatchDownloads(videos, downloadType, accountBinding, expectedGuard)
}

private fun LibraryViewModel.launchBatchDownloads(
    videos: List<VideoSummary>,
    downloadType: DownloadType,
    accountBinding: BatchEnqueueAccountBinding? = null,
    expectedGuard: SessionRequestGuard? = null,
): Job? {
    val manager = offlineDownloadManager ?: return null
    return scope.launch {
        val result = manager.enqueueBatch(videos, uiState.value.downloads, downloadType, accountBinding = accountBinding)
        if (expectedGuard != null && !isSessionCurrent(expectedGuard)) return@launch
        updateUiState { it.copy(actionMessage = result.actionMessage()) }
    }
}
