package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.util.safeLogE
import com.github.stm7128.hycohyco.domain.model.CloudMylist
import com.github.stm7128.hycohyco.domain.model.CloudMylistAccessScope
import com.github.stm7128.hycohyco.domain.model.VideoCollectionTarget
import com.github.stm7128.hycohyco.domain.model.VideoSortOrder
import kotlinx.coroutines.launch

/**
 * ライブラリ画面「マイリスト」タブの公式クラウドリソース取得・画面遷移拡張
 * （単体削除・マイリスト CRUD は [LibraryCloudSingleActions] へ集約）。
 */
internal fun LibraryViewModel.cancelCloudMylistRequests() {
    cloudMylistRequestId++
    cloudMylistJob?.cancel()
    cloudMylistJob = null
    updateUiState { it.copy(isCloudLoading = false) }
}

fun LibraryViewModel.selectMylistSubTab(tab: MylistSubTab) {
    val tabChanged = uiState.value.selectedMylistSubTab != tab
    if (tabChanged && !cloudBatchCoordinator.isMutationRunning) {
        cancelCloudMylistRequests()
        resetSelectionIfIdle()
    } else if (tabChanged) {
        resetSelectionIfIdle()
    }
    updateUiState {
        it.copy(
            selectedMylistSubTab = tab,
            activePlaylist = null,
            activeCloudMylist = null,
            activeCloudMylistVideos = emptyList(),
            cloudMylistDetailError = null
        )
    }
    if (!uiState.value.isUserLoggedIn || cloudBatchCoordinator.isMutationRunning) return
    loadMylistTabIfNeeded(tab)
}

fun LibraryViewModel.refreshCloudData() {
    if (cloudBatchCoordinator.isMutationRunning) return
    when (uiState.value.selectedMylistSubTab) {
        MylistSubTab.WATCH_LATER -> loadWatchLater()
        MylistSubTab.CLOUD_MYLIST -> loadCloudMylists()
        MylistSubTab.LOCAL -> Unit
    }
}

internal fun LibraryViewModel.loadWatchLater() {
    if (cloudBatchCoordinator.isMutationRunning) return
    val repository = cloudLibraryRepository ?: return
    val guard = currentSessionGuard()
    if (!guard.isLoggedIn) return
    cloudMylistJob?.cancel()
    val requestId = ++cloudMylistRequestId
    updateUiState {
        it.copy(
            isCloudLoading = true,
            watchLaterError = null,
        )
    }
    cloudMylistJob = scope.launch {
        try {
            repository.getVideoCollection(
                target = VideoCollectionTarget.WatchLater,
                sortOrder = VideoSortOrder.ADDED_AT_DESC,
                expectedSession = guard,
            ).onSuccess { loaded ->
                if (cloudMylistRequestId != requestId || !isSessionCurrent(guard)) return@onSuccess
                val videos = loaded.videos
                val scope = LibrarySelectionScope.WATCH_LATER
                updateUiState {
                    it.copy(
                        watchLaterVideos = videos,
                        watchLaterHasLoaded = true,
                        isCloudLoading = false,
                        watchLaterError = null,
                        dirtyCloudScopes = it.dirtyCloudScopes - scope,
                        cloudRateLimitUntilMs = it.cloudRateLimitUntilMs - scope,
                        suppressedAutoReloadScopes = it.suppressedAutoReloadScopes - scope,
                    )
                }
            }.onFailure { error ->
                if (cloudMylistRequestId != requestId || !isSessionCurrent(guard)) return@onFailure
                safeLogE("LibraryViewModel", "loadWatchLater失敗", error)
                val message = error.localizedMessage ?: "「あとで見る」の取得に失敗しました"
                updateUiState { state ->
                    state.withCloudFailureSuppression(
                        scope = LibrarySelectionScope.WATCH_LATER,
                        error = error,
                        nowMs = cloudBatchCoordinator.currentTimeMs(),
                    ).copy(
                        isCloudLoading = false,
                        watchLaterError = message,
                        actionMessage = if (state.watchLaterVideos.isNotEmpty()) "更新に失敗しました: $message" else state.actionMessage
                    )
                }
            }
        } finally {
            if (cloudMylistRequestId == requestId) {
                updateUiState { it.copy(isCloudLoading = false) }
            }
        }
    }
}

internal fun LibraryViewModel.loadCloudMylists() {
    if (cloudBatchCoordinator.isMutationRunning) return
    val repository = cloudLibraryRepository ?: return
    val guard = currentSessionGuard()
    if (!guard.isLoggedIn) return
    cloudMylistJob?.cancel()
    val requestId = ++cloudMylistRequestId
    updateUiState {
        it.copy(isCloudLoading = true, cloudMylistsError = null)
    }
    cloudMylistJob = scope.launch {
        try {
            repository.getMylists(expectedSession = guard).onSuccess { mylists ->
                if (cloudMylistRequestId != requestId || !isSessionCurrent(guard)) return@onSuccess
                updateUiState {
                    it.copy(
                        cloudMylists = mylists,
                        cloudMylistsHasLoaded = true,
                        dirtyCloudMylists = false,
                        isCloudLoading = false,
                        cloudMylistsError = null,
                    )
                }
            }.onFailure { error ->
                if (cloudMylistRequestId != requestId || !isSessionCurrent(guard)) return@onFailure
                safeLogE("LibraryViewModel", "loadCloudMylists失敗", error)
                val message = error.localizedMessage ?: "公式マイリストの取得に失敗しました"
                updateUiState { state ->
                    state.copy(
                        isCloudLoading = false,
                        cloudMylistsError = message,
                        actionMessage = if (state.cloudMylists.isNotEmpty()) "更新に失敗しました: $message" else state.actionMessage
                    )
                }
            }
        } finally {
            if (cloudMylistRequestId == requestId) {
                updateUiState { it.copy(isCloudLoading = false) }
            }
        }
    }
}

fun LibraryViewModel.openCloudMylist(mylist: CloudMylist) {
    if (cloudBatchCoordinator.isMutationRunning) return
    val repository = cloudLibraryRepository ?: return
    val guard = currentSessionGuard()
    if (!guard.isLoggedIn) return
    cloudMylistJob?.cancel()
    val requestId = ++cloudMylistRequestId
    if (uiState.value.activeCloudMylist?.id != mylist.id) resetSelectionIfIdle()
    updateUiState { state ->
        val switchingMylist = state.activeCloudMylist?.id != mylist.id
        state.copy(
            activeCloudMylist = mylist,
            activeCloudMylistVideos = if (switchingMylist) emptyList() else state.activeCloudMylistVideos,
            cloudMylistDetailError = null,
            isCloudLoading = true,
        )
    }
    cloudMylistJob = scope.launch {
        try {
            repository.getVideoCollection(
                target = VideoCollectionTarget.Mylist(mylist.id, CloudMylistAccessScope.OWNED),
                sortOrder = VideoSortOrder.ADDED_AT_DESC,
                expectedSession = guard,
            ).onSuccess { loaded ->
                if (cloudMylistRequestId != requestId || !isSessionCurrent(guard) || uiState.value.activeCloudMylist?.id != mylist.id) {
                    return@onSuccess
                }
                val videos = loaded.videos
                val detailScope = LibrarySelectionScope.CLOUD_MYLIST_DETAIL
                updateUiState {
                    it.copy(
                        activeCloudMylistVideos = videos,
                        cloudMylistDetailError = null,
                        isCloudLoading = false,
                        dirtyCloudScopes = it.dirtyCloudScopes - detailScope,
                        cloudRateLimitUntilMs = it.cloudRateLimitUntilMs - detailScope,
                        suppressedAutoReloadScopes = it.suppressedAutoReloadScopes - detailScope,
                    )
                }
            }.onFailure { error ->
                if (cloudMylistRequestId != requestId || !isSessionCurrent(guard) || uiState.value.activeCloudMylist?.id != mylist.id) {
                    return@onFailure
                }
                safeLogE("LibraryViewModel", "openCloudMylist失敗", error)
                val message = error.localizedMessage ?: "マイリストの取得に失敗しました"
                updateUiState { state ->
                    state.withCloudFailureSuppression(
                        scope = LibrarySelectionScope.CLOUD_MYLIST_DETAIL,
                        error = error,
                        nowMs = cloudBatchCoordinator.currentTimeMs(),
                    ).copy(
                        isCloudLoading = false,
                        cloudMylistDetailError = message,
                        actionMessage = if (state.activeCloudMylistVideos.isNotEmpty()) "更新に失敗しました: $message" else state.actionMessage
                    )
                }
            }
        } finally {
            if (cloudMylistRequestId == requestId) {
                updateUiState { it.copy(isCloudLoading = false) }
            }
        }
    }
}

fun LibraryViewModel.closeCloudMylist() {
    cancelCloudMylistRequests()
    resetSelectionIfIdle()
    updateUiState {
        it.copy(
            activeCloudMylist = null,
            activeCloudMylistVideos = emptyList(),
            cloudMylistDetailError = null,
            isCloudLoading = false
        )
    }
    if (!uiState.value.isUserLoggedIn || cloudBatchCoordinator.isMutationRunning) return
    loadMylistTabIfNeeded(uiState.value.selectedMylistSubTab)
}

/** 一時メッセージ表示フラグをクリアする */
fun LibraryViewModel.clearActionMessage() {
    updateUiState { it.copy(actionMessage = null) }
}
