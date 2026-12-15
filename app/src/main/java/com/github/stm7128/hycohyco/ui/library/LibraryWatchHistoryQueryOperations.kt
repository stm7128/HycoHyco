package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem
import com.github.stm7128.hycohyco.domain.model.WatchHistoryQuery
import com.github.stm7128.hycohyco.domain.model.WatchHistoryQueryEngine
import com.github.stm7128.hycohyco.domain.model.WatchHistorySortOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun LibraryViewModel.setWatchHistorySearchQuery(searchText: String) {
    val current = uiState.value.watchHistoryQuery
    if (current.searchText == searchText) return
    val next = current.copy(searchText = searchText)
    updateUiState {
        it.copy(
            watchHistoryQuery = next,
            watchHistoryQueryVersion = it.watchHistoryQueryVersion + 1L,
        )
    }
    recomputeFilteredHistory(uiState.value.historyItems, next)
}

fun LibraryViewModel.setWatchHistorySortOrder(sortOrder: WatchHistorySortOrder) {
    val current = uiState.value.watchHistoryQuery
    if (current.sortOrder == sortOrder) return
    val next = current.copy(sortOrder = sortOrder)
    updateUiState {
        it.copy(
            watchHistoryQuery = next,
            watchHistoryQueryVersion = it.watchHistoryQueryVersion + 1L,
        )
    }
    recomputeFilteredHistory(uiState.value.historyItems, next)
}

fun LibraryViewModel.resetWatchHistoryQuery() {
    val next = WatchHistoryQuery()
    updateUiState {
        it.copy(
            watchHistoryQuery = next,
            watchHistoryQueryVersion = it.watchHistoryQueryVersion + 1L,
        )
    }
    recomputeFilteredHistory(uiState.value.historyItems, next)
}

internal fun LibraryViewModel.recomputeFilteredHistory(
    items: List<WatchHistoryItem>,
    query: WatchHistoryQuery,
) {
    historyTransformJob?.cancel()
    val gen = ++historyTransformGeneration
    historyTransformJob = scope.launch {
        val transformed = withContext(Dispatchers.Default) {
            WatchHistoryQueryEngine.apply(items, query)
        }
        if (historyTransformGeneration != gen) return@launch
        updateUiState { it.copy(filteredHistoryItems = transformed) }
    }
}
