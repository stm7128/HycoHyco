package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.util.safeLogE
import com.github.stm7128.hycohyco.domain.model.CloudMylist
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryRepository
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import com.github.stm7128.hycohyco.domain.util.suspendRunCatching
import kotlinx.coroutines.launch

/**
 * ライブラリ画面「マイリスト」タブの公式クラウドリソース操作（あとで見る / 公式マイリスト）拡張
 */
internal fun LibraryViewModel.cancelCloudMylistRequests() {
    cloudMylistRequestId++
    cloudMylistJob?.cancel()
    cloudMylistJob = null
    updateUiState { it.copy(isCloudLoading = false) }
}

fun LibraryViewModel.selectMylistSubTab(tab: MylistSubTab) {
    if (uiState.value.selectedMylistSubTab != tab) {
        cancelCloudMylistRequests()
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
    if (!uiState.value.isUserLoggedIn) return
    when (tab) {
        MylistSubTab.LOCAL -> Unit
        MylistSubTab.WATCH_LATER -> loadWatchLater()
        MylistSubTab.CLOUD_MYLIST -> loadCloudMylists()
    }
}

fun LibraryViewModel.refreshCloudData() {
    when (uiState.value.selectedMylistSubTab) {
        MylistSubTab.WATCH_LATER -> loadWatchLater()
        MylistSubTab.CLOUD_MYLIST -> loadCloudMylists()
        MylistSubTab.LOCAL -> Unit
    }
}

private fun LibraryViewModel.loadWatchLater() {
    val repository = cloudLibraryRepository ?: return
    val guard = currentSessionGuard()
    if (!guard.isLoggedIn) return
    cloudMylistJob?.cancel()
    val requestId = ++cloudMylistRequestId
    updateUiState { it.copy(isCloudLoading = true, watchLaterError = null) }
    cloudMylistJob = scope.launch {
        try {
            repository.getWatchLaterVideos(expectedSession = guard).onSuccess { videos ->
                if (cloudMylistRequestId != requestId || !isSessionCurrent(guard)) return@onSuccess
                updateUiState { it.copy(watchLaterVideos = videos, isCloudLoading = false, watchLaterError = null) }
            }.onFailure { error ->
                if (cloudMylistRequestId != requestId || !isSessionCurrent(guard)) return@onFailure
                safeLogE("LibraryViewModel", "loadWatchLater失敗", error)
                val message = error.localizedMessage ?: "「あとで見る」の取得に失敗しました"
                updateUiState { state ->
                    state.copy(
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

private fun LibraryViewModel.loadCloudMylists() {
    val repository = cloudLibraryRepository ?: return
    val guard = currentSessionGuard()
    if (!guard.isLoggedIn) return
    cloudMylistJob?.cancel()
    val requestId = ++cloudMylistRequestId
    updateUiState { it.copy(isCloudLoading = true, cloudMylistsError = null) }
    cloudMylistJob = scope.launch {
        try {
            repository.getMylists(expectedSession = guard).onSuccess { mylists ->
                if (cloudMylistRequestId != requestId || !isSessionCurrent(guard)) return@onSuccess
                updateUiState { it.copy(cloudMylists = mylists, isCloudLoading = false, cloudMylistsError = null) }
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
            isCloudLoading = true
        )
    }
    cloudMylistJob = scope.launch {
        try {
            repository.getMylistVideos(mylist.id, expectedSession = guard).onSuccess { videos ->
                if (cloudMylistRequestId != requestId || !isSessionCurrent(guard) || uiState.value.activeCloudMylist?.id != mylist.id) {
                    return@onSuccess
                }
                updateUiState {
                    it.copy(
                        activeCloudMylistVideos = videos,
                        cloudMylistDetailError = null,
                        isCloudLoading = false
                    )
                }
            }.onFailure { error ->
                if (cloudMylistRequestId != requestId || !isSessionCurrent(guard) || uiState.value.activeCloudMylist?.id != mylist.id) {
                    return@onFailure
                }
                safeLogE("LibraryViewModel", "openCloudMylist失敗", error)
                val message = error.localizedMessage ?: "マイリストの取得に失敗しました"
                updateUiState { state ->
                    state.copy(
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
}

fun LibraryViewModel.createCloudMylist(name: String, description: String, isPublic: Boolean) {
    mutateCloudMylist("マイリストを作成しました", { guard -> createMylist(name, description, isPublic, expectedSession = guard) }) { state, created ->
        state.copy(cloudMylists = listOf(created) + state.cloudMylists.filterNot { it.id == created.id })
    }
}

fun LibraryViewModel.updateCloudMylist(mylistId: Long, name: String, description: String, isPublic: Boolean) {
    mutateCloudMylist("マイリストを更新しました", { guard -> updateMylist(mylistId, name, description, isPublic, expectedSession = guard) }) { state, _ ->
        fun applyEdit(mylist: CloudMylist): CloudMylist = if (mylist.id == mylistId) {
            mylist.copy(name = name, description = description, isPublic = isPublic)
        } else {
            mylist
        }
        state.copy(cloudMylists = state.cloudMylists.map(::applyEdit), activeCloudMylist = state.activeCloudMylist?.let(::applyEdit))
    }
}

fun LibraryViewModel.deleteCloudMylist(mylistId: Long) {
    mutateCloudMylist("マイリストを削除しました", { guard -> deleteMylist(mylistId, expectedSession = guard) }) { state, _ ->
        val deletedActive = state.activeCloudMylist?.id == mylistId
        state.copy(
            cloudMylists = state.cloudMylists.filterNot { it.id == mylistId },
            activeCloudMylist = state.activeCloudMylist.takeUnless { deletedActive },
            activeCloudMylistVideos = if (deletedActive) emptyList() else state.activeCloudMylistVideos
        )
    }
}

private fun <T> LibraryViewModel.mutateCloudMylist(
    successMessage: String,
    mutate: suspend CloudLibraryRepository.(SessionRequestGuard) -> Result<T>,
    onSuccess: (LibraryUiState, T) -> LibraryUiState
) {
    val repository = cloudLibraryRepository ?: return
    val guard = currentSessionGuard()
    if (!guard.isLoggedIn || uiState.value.isCloudLoading) return
    updateUiState { it.copy(isCloudLoading = true) }
    cloudMutationJob?.cancel()
    cloudMutationJob = scope.launch {
        val result = suspendRunCatching { repository.mutate(guard).getOrThrow() }
        if (!isSessionCurrent(guard)) return@launch
        result.onSuccess { changed ->
            updateUiState { state ->
                if (isSessionCurrent(guard) && state.isUserLoggedIn) onSuccess(state, changed).copy(actionMessage = successMessage) else state
            }
            if (isSessionCurrent(guard) && uiState.value.isUserLoggedIn) {
                suspendRunCatching { repository.getMylists(expectedSession = guard).getOrThrow() }.onSuccess { mylists ->
                    if (!isSessionCurrent(guard)) return@onSuccess
                    updateUiState { state -> if (state.isUserLoggedIn) state.copy(cloudMylists = mylists) else state }
                }
            }
        }.onFailure {
            if (!isSessionCurrent(guard)) return@onFailure
            updateUiState { state -> state.copy(actionMessage = "マイリストを変更できませんでした") }
        }
        if (isSessionCurrent(guard)) {
            updateUiState { it.copy(isCloudLoading = false) }
        }
    }
}

/** 公式「あとで見る」から指定アイテムを削除する */
fun LibraryViewModel.deleteWatchLaterItem(itemId: String) {
    val guard = currentSessionGuard()
    if (!guard.isLoggedIn) return
    scope.launch {
        updateUiState { state ->
            state.copy(
                watchLaterVideos = state.watchLaterVideos.filterNot {
                    it.cloudItemId?.toString() == itemId || it.contentId == itemId
                }
            )
        }
        cloudLibraryRepository?.deleteWatchLaterItem(itemId, expectedSession = guard)
            ?.onSuccess {
                if (!isSessionCurrent(guard)) return@launch
                updateUiState { it.copy(actionMessage = "あとで見るから削除しました") }
            }
            ?.onFailure { error ->
                if (!isSessionCurrent(guard)) return@launch
                safeLogE("LibraryViewModel", "あとで見る削除失敗", error)
                updateUiState {
                    it.copy(actionMessage = "削除に失敗しました: ${error.localizedMessage ?: "通信エラー"}")
                }
                refreshCloudData()
            }
    }
}

/** 公式「マイリスト」から指定アイテムを削除する */
fun LibraryViewModel.deleteCloudMylistItem(mylistId: Long, itemId: String) {
    val guard = currentSessionGuard()
    if (!guard.isLoggedIn) return
    scope.launch {
        updateUiState { state ->
            state.copy(
                activeCloudMylistVideos = state.activeCloudMylistVideos.filterNot {
                    it.cloudItemId?.toString() == itemId || it.contentId == itemId
                }
            )
        }
        cloudLibraryRepository?.deleteMylistItem(mylistId, itemId, expectedSession = guard)
            ?.onSuccess {
                if (!isSessionCurrent(guard)) return@launch
                updateUiState { it.copy(actionMessage = "マイリストから削除しました") }
            }
            ?.onFailure { error ->
                if (!isSessionCurrent(guard)) return@launch
                safeLogE("LibraryViewModel", "マイリスト内動画削除失敗", error)
                updateUiState {
                    it.copy(actionMessage = "削除に失敗しました: ${error.localizedMessage ?: "通信エラー"}")
                }
                val active = uiState.value.activeCloudMylist
                if (active != null && active.id == mylistId) openCloudMylist(active)
            }
    }
}

/** 一時メッセージ表示フラグをクリアする */
fun LibraryViewModel.clearActionMessage() {
    updateUiState { it.copy(actionMessage = null) }
}
