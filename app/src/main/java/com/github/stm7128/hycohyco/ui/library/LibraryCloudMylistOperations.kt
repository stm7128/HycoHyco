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
fun LibraryViewModel.selectMylistSubTab(tab: MylistSubTab) {
    if (uiState.value.selectedMylistSubTab != tab) {
        cloudMylistJob?.cancel()
    }
    updateUiState { it.copy(selectedMylistSubTab = tab, activePlaylist = null, activeCloudMylist = null) }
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
    val guard = currentSessionGuard()
    if (!guard.isLoggedIn) return
    cloudMylistJob?.cancel()
    cloudMylistJob = scope.launch {
        updateUiState { it.copy(isCloudLoading = true) }
        cloudLibraryRepository?.getWatchLaterVideos(expectedSession = guard)?.onSuccess { videos ->
            if (!isSessionCurrent(guard)) return@launch
            updateUiState { it.copy(watchLaterVideos = videos, isCloudLoading = false) }
        }?.onFailure { error ->
            if (!isSessionCurrent(guard)) return@launch
            safeLogE("LibraryViewModel", "loadWatchLater失敗: ${error.message}", error)
            updateUiState { it.copy(isCloudLoading = false) }
        }
    }
}

private fun LibraryViewModel.loadCloudMylists() {
    val guard = currentSessionGuard()
    if (!guard.isLoggedIn) return
    cloudMylistJob?.cancel()
    cloudMylistJob = scope.launch {
        updateUiState { it.copy(isCloudLoading = true) }
        cloudLibraryRepository?.getMylists(expectedSession = guard)?.onSuccess { mylists ->
            if (!isSessionCurrent(guard)) return@launch
            updateUiState { it.copy(cloudMylists = mylists, isCloudLoading = false) }
        }?.onFailure { error ->
            if (!isSessionCurrent(guard)) return@launch
            safeLogE("LibraryViewModel", "loadCloudMylists失敗: ${error.message}", error)
            updateUiState { it.copy(isCloudLoading = false) }
        }
    }
}

fun LibraryViewModel.openCloudMylist(mylist: CloudMylist) {
    val guard = currentSessionGuard()
    updateUiState { it.copy(activeCloudMylist = mylist, activeCloudMylistVideos = emptyList(), isCloudLoading = true) }
    cloudMylistJob?.cancel()
    cloudMylistJob = scope.launch {
        cloudLibraryRepository?.getMylistVideos(mylist.id, expectedSession = guard)?.onSuccess { videos ->
            if (!isSessionCurrent(guard) || uiState.value.activeCloudMylist?.id != mylist.id) return@launch
            updateUiState { it.copy(activeCloudMylistVideos = videos, isCloudLoading = false) }
        }?.onFailure { error ->
            if (!isSessionCurrent(guard)) return@launch
            safeLogE("LibraryViewModel", "openCloudMylist失敗: ${error.message}", error)
            updateUiState { it.copy(isCloudLoading = false) }
        }
    }
}

fun LibraryViewModel.closeCloudMylist() {
    cloudMylistJob?.cancel()
    updateUiState { it.copy(activeCloudMylist = null, activeCloudMylistVideos = emptyList(), isCloudLoading = false) }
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
                safeLogE("LibraryViewModel", "あとで見る削除失敗: ${error.message}", error)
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
                safeLogE("LibraryViewModel", "マイリスト内動画削除失敗: ${error.message}", error)
                updateUiState {
                    it.copy(actionMessage = "削除に失敗しました: ${error.localizedMessage ?: "通信エラー"}")
                }
                val active = uiState.value.activeCloudMylist
                if (active != null) openCloudMylist(active)
            }
    }
}

/** 一時メッセージ表示フラグをクリアする */
fun LibraryViewModel.clearActionMessage() {
    updateUiState { it.copy(actionMessage = null) }
}
