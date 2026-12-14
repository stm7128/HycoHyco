package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.domain.model.VideoSortOrder

/**
 * あとで見る・所有マイリスト詳細の「通常更新」「失敗要求の再試行」「並び順変更」を分離して扱う拡張。
 */
fun LibraryViewModel.refreshCloudData() {
    if (cloudBatchCoordinator.isMutationRunning) return
    val state = uiState.value
    when (state.selectedMylistSubTab) {
        MylistSubTab.WATCH_LATER -> loadWatchLater(
            sortOrder = if (state.watchLaterHasLoaded) state.watchLaterSort else null,
            preserveRequestedSortOnNull = !state.watchLaterHasLoaded,
        )
        MylistSubTab.CLOUD_MYLIST -> {
            val active = state.activeCloudMylist
            if (active != null) {
                openCloudMylist(active, sortOrder = state.cloudMylistDetailSort)
            } else {
                loadCloudMylists()
            }
        }
        MylistSubTab.LOCAL -> Unit
    }
}

fun LibraryViewModel.retryWatchLater() {
    val state = uiState.value
    if (cloudBatchCoordinator.isMutationRunning || state.selectionState.isActive || state.selectionState.isBusy || state.isCloudLoading) return
    val failed = state.failedWatchLaterRequest?.takeIf {
        it.detailId == null && it.sessionGeneration == state.sessionGeneration
    }
    if (failed != null) {
        loadWatchLater(sortOrder = failed.sortOrder, preserveRequestedSortOnNull = true)
    } else {
        loadWatchLater(
            sortOrder = if (state.watchLaterHasLoaded) state.watchLaterSort else null,
            preserveRequestedSortOnNull = !state.watchLaterHasLoaded,
        )
    }
}

fun LibraryViewModel.retryCloudMylistDetail() {
    val state = uiState.value
    val active = state.activeCloudMylist ?: return
    if (cloudBatchCoordinator.isMutationRunning || state.selectionState.isActive || state.selectionState.isBusy || state.isCloudLoading) return
    val failed = state.failedCloudMylistRequest?.takeIf {
        it.detailId == active.id && it.sessionGeneration == state.sessionGeneration
    }
    if (failed != null) {
        openCloudMylist(active, sortOrder = failed.sortOrder, preserveRequestedSortOnNull = true)
    } else {
        openCloudMylist(active, sortOrder = state.cloudMylistDetailSort)
    }
}

fun LibraryViewModel.changeWatchLaterSort(sortOrder: VideoSortOrder) {
    val state = uiState.value
    if (cloudBatchCoordinator.isMutationRunning || state.selectionState.isActive || state.selectionState.isBusy || state.isCloudLoading) return
    if (sortOrder == state.watchLaterSort && state.watchLaterError == null) return
    loadWatchLater(sortOrder = sortOrder)
}

fun LibraryViewModel.changeCloudMylistSort(sortOrder: VideoSortOrder) {
    val state = uiState.value
    val active = state.activeCloudMylist ?: return
    if (cloudBatchCoordinator.isMutationRunning || state.selectionState.isActive || state.selectionState.isBusy || state.isCloudLoading) return
    if (sortOrder == state.cloudMylistDetailSort && state.cloudMylistDetailError == null) return
    openCloudMylist(active, sortOrder = sortOrder)
}
