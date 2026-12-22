package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.domain.model.BatchDownloadDeleteResult
import com.github.stm7128.hycohyco.domain.model.DownloadDeleteOutcome
import com.github.stm7128.hycohyco.domain.model.DownloadDeleteTarget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

/**
 * [LibraryViewModel] の選択モード状態遷移・リセットおよびローカル／ダウンロード一括削除操作。
 */
fun LibraryViewModel.enterSelectionMode(
    scope: LibrarySelectionScope,
    visibleKeys: Set<String>,
    detailId: String? = null,
    initialKey: String? = null,
    isOwnedCloudMylist: Boolean = true,
    isPassiveNicoru: Boolean = false,
) {
    updateUiState { state ->
        if (state.selectionState.isBusy) return@updateUiState state
        if (scope == LibrarySelectionScope.LOCAL_PLAYLIST_DETAIL &&
            (detailId == null || state.activePlaylist?.id != detailId)
        ) return@updateUiState state
        val resolvedOwned = isOwnedCloudMylist && (
            scope != LibrarySelectionScope.CLOUD_MYLIST_DETAIL ||
                state.cloudMylists.any { it.id == detailId?.toLongOrNull() }
            )
        val resolvedPassive = isPassiveNicoru || (
            scope == LibrarySelectionScope.CLOUD_NICORU_ACTIVE &&
                state.selectedSubTab == LibrarySubTab.HISTORY &&
                state.selectedHistorySubTab == HistorySubTab.CLOUD_NICORU_PASSIVE
            )
        if (!canStartCloudSelection(scope, isOwnedCloudMylist = resolvedOwned, isPassiveNicoru = resolvedPassive)) {
            return@updateUiState state
        }
        state.copy(
            selectionState = state.selectionState.enter(
                scope = scope,
                visibleKeys = visibleKeys,
                detailId = detailId,
                initialKey = initialKey,
            )
        )
    }
}

fun LibraryViewModel.toggleSelectionKey(key: String, visibleKeys: Set<String>) {
    updateUiState { state ->
        state.copy(selectionState = state.selectionState.toggle(key, visibleKeys))
    }
}

fun LibraryViewModel.toggleSelectAllOrClear(visibleKeys: Set<String>) {
    updateUiState { state ->
        state.copy(selectionState = state.selectionState.selectAllOrClear(visibleKeys))
    }
}

fun LibraryViewModel.pruneSelection(
    expectedScope: LibrarySelectionScope,
    visibleKeys: Set<String>,
    expectedDetailId: String? = null,
) {
    updateUiState { state ->
        val sel = state.selectionState
        if (!sel.isActive || sel.isBusy) return@updateUiState state
        if (sel.scope != expectedScope || sel.detailId != expectedDetailId) return@updateUiState state
        state.copy(selectionState = sel.prune(visibleKeys))
    }
}

fun LibraryViewModel.exitSelectionMode() {
    updateUiState { state ->
        if (state.selectionState.isBusy || !state.selectionState.isActive) return@updateUiState state
        state.copy(selectionState = state.selectionState.exit())
    }
}

internal fun LibraryViewModel.resetSelectionIfIdle() {
    updateUiState { state ->
        if (state.selectionState.isBusy || !state.selectionState.isActive) return@updateUiState state
        state.copy(selectionState = LibrarySelectionState())
    }
}

/** 確認時点で固定した予約ターゲットで単一ダウンロードを安全に削除する。 */
internal fun LibraryViewModel.deleteSingleDownload(target: DownloadDeleteTarget): Job? {
    val manager = offlineDownloadManager ?: run {
        updateUiState { it.copy(actionMessage = "ダウンロード機能が利用できません") }
        return null
    }
    return scope.launch {
        val outcome = manager.deleteDownloadTarget(target)
        buildSingleDownloadDeleteMessage(outcome)?.let { message ->
            updateUiState { it.copy(actionMessage = message) }
        }
    }
}

internal fun buildSingleDownloadDeleteMessage(outcome: DownloadDeleteOutcome): String? = when (outcome) {
    DownloadDeleteOutcome.DELETED -> "ダウンロードを削除しました"
    DownloadDeleteOutcome.OBSOLETE -> "予約内容が更新または削除済みのため中断しました"
    DownloadDeleteOutcome.ALREADY_DELETING -> "このダウンロードは削除処理中です"
    DownloadDeleteOutcome.FAILED -> "ダウンロードの削除に失敗しました"
}

/** 確定済みの予約ターゲット一覧を用いてダウンロードを一括削除する。 */
fun LibraryViewModel.deleteSelectedDownloads(targets: List<DownloadDeleteTarget>) {
    val distinctTargets = targets.filter { it.videoId.isNotBlank() }.distinctBy { it.videoId }
    if (distinctTargets.isEmpty()) {
        exitSelectionMode()
        return
    }
    val manager = offlineDownloadManager ?: run {
        updateUiState { it.copy(actionMessage = "ダウンロード機能が利用できません") }
        return
    }
    var started = false
    updateUiState { state ->
        if (state.selectionState.isBusy) return@updateUiState state
        started = true
        state.copy(selectionState = state.selectionState.copy(isBusy = true))
    }
    if (!started) return

    scope.launch {
        try {
            val result = manager.deleteDownloads(distinctTargets)
            updateUiState {
                it.copy(
                    selectionState = LibrarySelectionState(),
                    actionMessage = buildBatchDownloadDeleteMessage(result),
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            updateUiState {
                it.copy(
                    selectionState = it.selectionState.copy(isBusy = false),
                    actionMessage = "ダウンロードの一括削除に失敗しました",
                )
            }
        }
    }
}

/** [BatchDownloadDeleteResult] から UI 向け完了メッセージを生成する。 */
internal fun buildBatchDownloadDeleteMessage(result: BatchDownloadDeleteResult): String {
    if (result.deletedCount > 0 &&
        result.obsoleteCount == 0 &&
        result.alreadyDeletingCount == 0 &&
        result.failedCount == 0
    ) {
        return "${result.deletedCount}件のダウンロードを削除しました"
    }
    val parts = mutableListOf<String>()
    if (result.deletedCount > 0) parts += "${result.deletedCount}件のダウンロードを削除しました"
    if (result.obsoleteCount > 0) parts += "削除済み・更新済み ${result.obsoleteCount}件"
    if (result.alreadyDeletingCount > 0) parts += "削除中 ${result.alreadyDeletingCount}件"
    if (result.failedCount > 0) parts += "削除に失敗 ${result.failedCount}件"
    return when {
        parts.isEmpty() -> "削除できるダウンロードはありませんでした"
        result.deletedCount > 0 && parts.size > 1 -> "${parts.first()}（${parts.drop(1).joinToString("・")}）"
        else -> parts.joinToString("・")
    }
}

/** 選択されたローカルプレイリストを `playlistEdits` 排他下で一括削除する。 */
fun LibraryViewModel.deleteSelectedPlaylists(playlistIds: Collection<String>) {
    val distinctIds = playlistIds.filter { it.isNotBlank() }.distinct()
    if (distinctIds.isEmpty()) { exitSelectionMode(); return }
    var started = false
    updateUiState { state ->
        if (state.selectionState.isBusy) return@updateUiState state
        started = true
        state.copy(selectionState = state.selectionState.copy(isBusy = true))
    }
    if (!started) return

    scope.launch {
        try {
            val deleted = playlistEdits.withLock {
                val count = libraryRepository.deletePlaylists(distinctIds)
                distinctIds.forEach { pendingPlaylistOrders.remove(it) }
                count
            }
            if (uiState.value.activePlaylist?.id in distinctIds) {
                videoSummaryCache.invalidateAll(uiState.value.activePlaylistVideos.map { it.videoId })
                closePlaylistDetail()
            }
            updateUiState {
                it.copy(
                    selectionState = LibrarySelectionState(),
                    actionMessage = "${deleted}件のプレイリストを削除しました",
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            updateUiState {
                it.copy(
                    selectionState = it.selectionState.copy(isBusy = false),
                    actionMessage = "プレイリストの一括削除に失敗しました",
                )
            }
        }
    }
}

/** 選択されたローカルプレイリスト内動画を `playlistEdits` 排他下で一括削除・順序正規化する。 */
fun LibraryViewModel.removeSelectedPlaylistVideos(playlistId: String, videoIds: Collection<String>) {
    val distinctIds = videoIds.filter { it.isNotBlank() }.distinct()
    if (playlistId.isBlank() || distinctIds.isEmpty()) { exitSelectionMode(); return }
    if (uiState.value.activePlaylist?.id != playlistId) return
    var started = false
    updateUiState { state ->
        val sel = state.selectionState
        if (sel.isBusy || state.activePlaylist?.id != playlistId) return@updateUiState state
        if (sel.scope != LibrarySelectionScope.LOCAL_PLAYLIST_DETAIL || sel.detailId != playlistId) return@updateUiState state
        started = true
        state.copy(selectionState = sel.copy(isBusy = true))
    }
    if (!started) return

    fun isSameSelectionOwner(state: LibraryUiState): Boolean =
        state.selectionState.isBusy &&
            state.selectionState.scope == LibrarySelectionScope.LOCAL_PLAYLIST_DETAIL &&
            state.selectionState.detailId == playlistId

    scope.launch {
        try {
            var aborted = false
            val deleted = playlistEdits.withLock {
                if (uiState.value.activePlaylist?.id != playlistId) {
                    aborted = true
                    0
                } else {
                    val count = libraryRepository.removeVideosFromPlaylist(playlistId, distinctIds)
                    pendingPlaylistOrders.remove(playlistId)
                    count
                }
            }
            if (aborted) {
                updateUiState { state ->
                    if (isSameSelectionOwner(state)) state.copy(selectionState = LibrarySelectionState()) else state
                }
                return@launch
            }
            val stillSameDetail = uiState.value.activePlaylist?.id == playlistId
            if (stillSameDetail) {
                enrichPlaylistJob?.cancel(); enrichPlaylistJob = null
                enrichPlaylistGeneration++
            }
            videoSummaryCache.invalidateAll(distinctIds)
            updateUiState { state ->
                state.copy(
                    selectionState = if (isSameSelectionOwner(state)) LibrarySelectionState() else state.selectionState,
                    actionMessage = "${deleted}件の動画をプレイリストから削除しました",
                )
            }
        } catch (ce: CancellationException) {
            updateUiState { state ->
                if (isSameSelectionOwner(state) && state.activePlaylist?.id == playlistId) {
                    state.copy(selectionState = state.selectionState.copy(isBusy = false))
                } else if (isSameSelectionOwner(state)) {
                    state.copy(selectionState = LibrarySelectionState())
                } else state
            }
            throw ce
        } catch (e: Exception) {
            updateUiState { state ->
                if (isSameSelectionOwner(state) && state.activePlaylist?.id == playlistId) {
                    state.copy(
                        selectionState = state.selectionState.copy(isBusy = false),
                        actionMessage = "プレイリスト動画の一括削除に失敗しました",
                    )
                } else if (isSameSelectionOwner(state)) {
                    state.copy(selectionState = LibrarySelectionState())
                } else {
                    state
                }
            }
        }
    }
}
