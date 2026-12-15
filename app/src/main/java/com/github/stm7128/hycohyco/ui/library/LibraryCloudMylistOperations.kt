package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.domain.model.CloudMylist
import com.github.stm7128.hycohyco.domain.model.CloudMylistAccessScope
import com.github.stm7128.hycohyco.domain.model.CollectionMetadata
import com.github.stm7128.hycohyco.domain.model.VideoCollectionTarget
import com.github.stm7128.hycohyco.domain.model.VideoSortOrder
import com.github.stm7128.hycohyco.util.safeLogE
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
            activeCloudMylistEntries = emptyList(),
            cloudMylistDetailSort = VideoSortOrder.ADDED_AT_DESC,
            cloudMylistExcludedCount = 0,
            cloudMylistDetailError = null,
            failedCloudMylistRequest = null,
        )
    }
    if (!uiState.value.isUserLoggedIn || cloudBatchCoordinator.isMutationRunning) return
    loadMylistTabIfNeeded(tab)
}

internal fun LibraryViewModel.isBlockedByRateLimit(scope: LibrarySelectionScope, onBlocked: (String) -> Unit): Boolean {
    val nowMs = cloudBatchCoordinator.currentTimeMs()
    val limitUntil = uiState.value.cloudRateLimitUntilMs[scope] ?: return false
    if (nowMs >= limitUntil) return false
    val remainSec = ((limitUntil - nowMs + 999L) / 1000L).coerceAtLeast(1L)
    onBlocked("レート制限中のため、あと約 ${remainSec} 秒待ってから再試行してください")
    return true
}

internal fun LibraryViewModel.loadWatchLater(
    sortOrder: VideoSortOrder? = null,
    preserveRequestedSortOnNull: Boolean = false,
) {
    if (cloudBatchCoordinator.isMutationRunning) return
    val repository = cloudLibraryRepository ?: return
    val guard = currentSessionGuard()
    if (!guard.isLoggedIn) return
    val scopeKey = LibrarySelectionScope.WATCH_LATER
    if (isBlockedByRateLimit(scopeKey) { msg -> updateUiState { it.copy(watchLaterError = msg, actionMessage = msg) } }) return
    cloudMylistJob?.cancel()
    val requestId = ++cloudMylistRequestId
    val targetSort = if (preserveRequestedSortOnNull) sortOrder else (sortOrder ?: uiState.value.watchLaterSort)
    val startedDirtyVersion = uiState.value.cloudScopeDirtyVersion[scopeKey] ?: 0L
    updateUiState { it.copy(isCloudLoading = true, watchLaterError = null) }
    cloudMylistJob = scope.launch {
        try {
            repository.getVideoCollection(
                target = VideoCollectionTarget.WatchLater,
                sortOrder = targetSort,
                expectedSession = guard,
            ).onSuccess { loaded ->
                if (cloudMylistRequestId != requestId || !isSessionCurrent(guard)) return@onSuccess
                updateUiState { state ->
                    state.clearCloudScopeDirtyIfVersion(scopeKey, startedDirtyVersion).copy(
                        watchLaterVideos = loaded.videos,
                        watchLaterEntries = loaded.entries,
                        watchLaterSort = loaded.appliedSortOrder,
                        cloudWatchLaterExcludedCount = loaded.excludedCount,
                        watchLaterHasLoaded = true,
                        isCloudLoading = false,
                        watchLaterError = null,
                        failedWatchLaterRequest = null,
                        cloudRateLimitUntilMs = state.cloudRateLimitUntilMs - scopeKey,
                        suppressedAutoReloadScopes = state.suppressedAutoReloadScopes - scopeKey,
                    )
                }
            }.onFailure { error ->
                if (cloudMylistRequestId != requestId || !isSessionCurrent(guard)) return@onFailure
                safeLogE("LibraryViewModel", "loadWatchLater失敗", error)
                val message = error.localizedMessage ?: "「あとで見る」の取得に失敗しました"
                updateUiState { state ->
                    state.withCloudFailureSuppression(
                        scope = scopeKey,
                        error = error,
                        nowMs = cloudBatchCoordinator.currentTimeMs(),
                    ).copy(
                        isCloudLoading = false,
                        watchLaterError = message,
                        failedWatchLaterRequest = FailedCloudCollectionRequest(
                            detailId = null,
                            sessionGeneration = guard.generation,
                            sortOrder = targetSort,
                        ),
                        actionMessage = if (state.displayWatchLaterEntries.isNotEmpty()) "更新に失敗しました: $message" else state.actionMessage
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
    val listScope = LibrarySelectionScope.CLOUD_MYLIST_LIST
    if (isBlockedByRateLimit(listScope) { msg -> updateUiState { it.copy(cloudMylistsError = msg, actionMessage = msg) } }) return
    cloudMylistJob?.cancel()
    val requestId = ++cloudMylistRequestId
    val startedDirtyVersion = uiState.value.dirtyCloudMylistsVersion
    updateUiState { it.copy(isCloudLoading = true, cloudMylistsError = null) }
    cloudMylistJob = scope.launch {
        try {
            repository.getMylists(expectedSession = guard).onSuccess { mylists ->
                if (cloudMylistRequestId != requestId || !isSessionCurrent(guard)) return@onSuccess
                updateUiState { state ->
                    state.clearMylistsDirtyIfVersion(startedDirtyVersion).copy(
                        cloudMylists = mylists,
                        cloudMylistsHasLoaded = true,
                        isCloudLoading = false,
                        cloudMylistsError = null,
                        cloudRateLimitUntilMs = state.cloudRateLimitUntilMs - listScope,
                        suppressedAutoReloadScopes = state.suppressedAutoReloadScopes - listScope,
                    )
                }
            }.onFailure { error ->
                if (cloudMylistRequestId != requestId || !isSessionCurrent(guard)) return@onFailure
                safeLogE("LibraryViewModel", "loadCloudMylists失敗", error)
                val message = error.localizedMessage ?: "公式マイリストの取得に失敗しました"
                updateUiState { state ->
                    state.withCloudFailureSuppression(
                        scope = listScope,
                        error = error,
                        nowMs = cloudBatchCoordinator.currentTimeMs(),
                    ).copy(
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

fun LibraryViewModel.openCloudMylist(
    mylist: CloudMylist,
    sortOrder: VideoSortOrder? = null,
    preserveRequestedSortOnNull: Boolean = false,
) {
    if (cloudBatchCoordinator.isMutationRunning) return
    val repository = cloudLibraryRepository ?: return
    val guard = currentSessionGuard()
    if (!guard.isLoggedIn) return
    val detailScope = LibrarySelectionScope.CLOUD_MYLIST_DETAIL
    val switchingMylist = uiState.value.activeCloudMylist?.id != mylist.id
    if (switchingMylist) resetSelectionIfIdle()
    val requestSort = if (preserveRequestedSortOnNull) sortOrder else (sortOrder ?: if (switchingMylist) null else uiState.value.cloudMylistDetailSort)
    val nowMsBlocked = isBlockedByRateLimit(detailScope) { msg ->
        updateUiState { state ->
            val existing = state.failedCloudMylistRequest?.takeIf { it.detailId == mylist.id && it.sessionGeneration == guard.generation }
            state.copy(
                activeCloudMylist = mylist,
                activeCloudMylistVideos = if (switchingMylist) emptyList() else state.activeCloudMylistVideos,
                activeCloudMylistEntries = if (switchingMylist) emptyList() else state.activeCloudMylistEntries,
                cloudMylistDetailSort = if (switchingMylist) VideoSortOrder.ADDED_AT_DESC else state.cloudMylistDetailSort,
                cloudMylistExcludedCount = if (switchingMylist) 0 else state.cloudMylistExcludedCount,
                cloudMylistDetailError = msg,
                failedCloudMylistRequest = existing ?: FailedCloudCollectionRequest(mylist.id, guard.generation, requestSort),
                actionMessage = msg,
            )
        }
    }
    if (nowMsBlocked) return
    cloudMylistJob?.cancel()
    val requestId = ++cloudMylistRequestId
    val startedDirtyVersion = uiState.value.cloudScopeDirtyVersion[detailScope] ?: 0L
    updateUiState { state ->
        state.copy(
            activeCloudMylist = mylist,
            activeCloudMylistVideos = if (switchingMylist) emptyList() else state.activeCloudMylistVideos,
            activeCloudMylistEntries = if (switchingMylist) emptyList() else state.activeCloudMylistEntries,
            cloudMylistDetailSort = if (switchingMylist) VideoSortOrder.ADDED_AT_DESC else state.cloudMylistDetailSort,
            cloudMylistExcludedCount = if (switchingMylist) 0 else state.cloudMylistExcludedCount,
            cloudMylistDetailError = null,
            failedCloudMylistRequest = if (switchingMylist) null else state.failedCloudMylistRequest,
            isCloudLoading = true,
        )
    }
    cloudMylistJob = scope.launch {
        try {
            repository.getVideoCollection(
                target = VideoCollectionTarget.Mylist(mylist.id, CloudMylistAccessScope.OWNED),
                sortOrder = requestSort,
                expectedSession = guard,
            ).onSuccess { loaded ->
                if (cloudMylistRequestId != requestId || !isSessionCurrent(guard) || uiState.value.activeCloudMylist?.id != mylist.id) {
                    return@onSuccess
                }
                val meta = loaded.metadata as? CollectionMetadata.Mylist
                updateUiState { state ->
                    val currentActive = state.activeCloudMylist ?: mylist
                    val updatedActive = if (meta != null && meta.isPublicKnown) {
                        currentActive.copy(isPublic = meta.mylist.isPublic)
                    } else {
                        currentActive
                    }
                    state.clearCloudScopeDirtyIfVersion(detailScope, startedDirtyVersion).copy(
                        activeCloudMylist = updatedActive,
                        activeCloudMylistVideos = loaded.videos,
                        activeCloudMylistEntries = loaded.entries,
                        cloudMylistDetailSort = loaded.appliedSortOrder,
                        cloudMylistExcludedCount = loaded.excludedCount,
                        cloudMylistDetailError = null,
                        failedCloudMylistRequest = null,
                        isCloudLoading = false,
                        cloudRateLimitUntilMs = state.cloudRateLimitUntilMs - detailScope,
                        suppressedAutoReloadScopes = state.suppressedAutoReloadScopes - detailScope,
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
                        scope = detailScope,
                        error = error,
                        nowMs = cloudBatchCoordinator.currentTimeMs(),
                    ).copy(
                        isCloudLoading = false,
                        cloudMylistDetailError = message,
                        failedCloudMylistRequest = FailedCloudCollectionRequest(
                            detailId = mylist.id,
                            sessionGeneration = guard.generation,
                            sortOrder = requestSort,
                        ),
                        actionMessage = if (state.displayCloudMylistEntries.isNotEmpty()) "更新に失敗しました: $message" else state.actionMessage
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
            activeCloudMylistEntries = emptyList(),
            cloudMylistDetailSort = VideoSortOrder.ADDED_AT_DESC,
            cloudMylistExcludedCount = 0,
            cloudMylistDetailError = null,
            failedCloudMylistRequest = null,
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
