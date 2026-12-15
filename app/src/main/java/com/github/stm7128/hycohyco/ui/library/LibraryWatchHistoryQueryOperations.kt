package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem
import com.github.stm7128.hycohyco.domain.model.WatchHistoryDownloadFilter
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem
import com.github.stm7128.hycohyco.domain.model.WatchHistoryQuery
import com.github.stm7128.hycohyco.domain.model.WatchHistoryQueryEngine
import com.github.stm7128.hycohyco.domain.model.WatchHistorySortOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun LibraryViewModel.setWatchHistorySearchQuery(searchText: String) {
    updateWatchHistoryQuery { it.copy(searchText = searchText) }
}

fun LibraryViewModel.setWatchHistorySortOrder(sortOrder: WatchHistorySortOrder) {
    updateWatchHistoryQuery { it.copy(sortOrder = sortOrder) }
}

fun LibraryViewModel.updateWatchHistoryQuery(transform: (WatchHistoryQuery) -> WatchHistoryQuery) {
    val current = uiState.value.watchHistoryQuery
    val next = transform(current)
    if (current == next) return
    updateUiState {
        it.copy(
            watchHistoryQuery = next,
            watchHistoryQueryVersion = it.watchHistoryQueryVersion + 1L,
        )
    }
    recomputeFilteredHistory(
        items = uiState.value.historyItems,
        query = next,
        downloads = uiState.value.downloads,
    )
}

fun LibraryViewModel.resetWatchHistoryQuery() {
    updateWatchHistoryQuery { WatchHistoryQuery() }
}

fun LibraryViewModel.clearWatchHistoryFiltersOnly() {
    updateWatchHistoryQuery {
        WatchHistoryQuery(searchText = it.searchText, sortOrder = it.sortOrder)
    }
}

internal fun LibraryViewModel.recomputeFilteredHistory(
    items: List<WatchHistoryItem>,
    query: WatchHistoryQuery,
    downloads: List<DownloadedVideoItem> = uiState.value.downloads,
) {
    historyTransformJob?.cancel()
    val gen = ++historyTransformGeneration
    val downloadedIds = if (query.downloadFilter == WatchHistoryDownloadFilter.DOWNLOADED_ONLY) {
        downloads.asSequence()
            .filter { it.status == DownloadStatus.COMPLETED && !it.mediaFilePath.isNullOrBlank() }
            .mapTo(HashSet()) { it.videoId }
    } else {
        emptySet()
    }
    historyTransformJob = scope.launch {
        val transformed = withContext(Dispatchers.Default) {
            WatchHistoryQueryEngine.apply(
                items = items,
                query = query,
                downloadedVideoIds = downloadedIds,
            )
        }
        if (historyTransformGeneration != gen) return@launch
        updateUiState { it.copy(filteredHistoryItems = transformed) }
    }
}
