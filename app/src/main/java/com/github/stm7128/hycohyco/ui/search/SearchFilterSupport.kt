package com.github.stm7128.hycohyco.ui.search

import com.github.stm7128.hycohyco.domain.model.SearchFilterCriteria
import com.github.stm7128.hycohyco.domain.model.SearchSort
import com.github.stm7128.hycohyco.domain.model.SearchTarget

internal val SearchTarget.supportsAdvancedFilters: Boolean
    get() = this == SearchTarget.KEYWORD || this == SearchTarget.TAG_EXACT

internal data class SearchRequest(
    val query: String,
    val target: SearchTarget,
    val sort: SearchSort,
    val isShortsTagSearch: Boolean,
    val filter: SearchFilterCriteria
)

internal fun SearchUiState.Results.withListStatus(
    isLoadingMore: Boolean = false,
    error: SearchListError? = null
): SearchUiState.Results = when (this) {
    is SearchUiState.Success -> copy(isLoadingMore = isLoadingMore, listError = error)
    is SearchUiState.UserSuccess -> copy(isLoadingMore = isLoadingMore, listError = error)
}
