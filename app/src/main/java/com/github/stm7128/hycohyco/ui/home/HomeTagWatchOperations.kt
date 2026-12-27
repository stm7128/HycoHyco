package com.github.stm7128.hycohyco.ui.home

import com.github.stm7128.hycohyco.domain.model.SearchTarget
import com.github.stm7128.hycohyco.domain.model.TagWatchSortOption
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.model.WatchedTagMutationResult
import com.github.stm7128.hycohyco.domain.model.WatchedTagSettings
import com.github.stm7128.hycohyco.util.safeLogE
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG_WATCH_PAGE_SIZE = 30

/**
 * ホーム画面「タグ」タブ（タグウォッチ）の UI 状態。
 */
data class HomeTagWatchUiState(
    val watchedTags: List<String> = emptyList(),
    val selectedTag: String? = null,
    val sortOption: TagWatchSortOption = TagWatchSortOption.NEWEST,
    val videos: List<VideoSummary> = emptyList(),
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val isLoadingMore: Boolean = false,
    val hasMore: Boolean = false,
    val errorMessage: String? = null,
    val loadMoreError: String? = null,
    val feedbackMessage: String? = null,
)

internal fun HomeViewModel.observeWatchedTagsInternal() {
    val prefs = watchedTagPreferences ?: return
    prefs.watchedTags
        .distinctUntilChanged()
        .onEach { tags ->
            val previousSelected = tagWatchUiState.value.selectedTag
            val nextSelected = when {
                tags.isEmpty() -> null
                previousSelected != null && WatchedTagSettings.containsTag(tags, previousSelected) ->
                    tags.firstOrNull { WatchedTagSettings.normalizeKey(it) == WatchedTagSettings.normalizeKey(previousSelected) }
                else -> tags.first()
            }
            val selectionChanged = nextSelected != previousSelected
            updateTagWatchUiState { state ->
                if (tags.isEmpty()) {
                    state.copy(
                        watchedTags = emptyList(),
                        selectedTag = null,
                        videos = emptyList(),
                        isLoading = false,
                        isRefreshing = false,
                        isLoadingMore = false,
                        hasMore = false,
                        errorMessage = null,
                        loadMoreError = null,
                    )
                } else {
                    state.copy(watchedTags = tags, selectedTag = nextSelected)
                }
            }
            if (tags.isEmpty()) {
                cancelTagWatchJobs()
            } else if (selectionChanged && tabsUiState.value.selectedMode == HomeModeOrNull.TAG_WATCH) {
                refreshTagWatch(keepExistingContent = false)
            }
        }
        .launchIn(scope)

    prefs.sortOption
        .distinctUntilChanged()
        .onEach { sort ->
            val changed = tagWatchUiState.value.sortOption != sort
            updateTagWatchUiState { it.copy(sortOption = sort) }
            if (changed && tabsUiState.value.selectedMode == HomeModeOrNull.TAG_WATCH && tagWatchUiState.value.selectedTag != null) {
                refreshTagWatch(keepExistingContent = false)
            }
        }
        .launchIn(scope)
}

private typealias HomeModeOrNull = com.github.stm7128.hycohyco.domain.model.HomeMode

internal fun HomeViewModel.ensureTagWatchLoadedInternal() {
    val state = tagWatchUiState.value
    if (state.selectedTag != null && state.videos.isEmpty() && !state.isLoading) {
        refreshTagWatch(keepExistingContent = false)
    }
}

internal fun HomeViewModel.cancelTagWatchJobs() {
    tagWatchJob?.cancel(); tagWatchJob = null
    tagWatchLoadMoreJob?.cancel(); tagWatchLoadMoreJob = null
}

fun HomeViewModel.selectWatchTag(tag: String) {
    if (tagWatchUiState.value.selectedTag == tag && tagWatchUiState.value.videos.isNotEmpty()) return
    updateTagWatchUiState { it.copy(selectedTag = tag) }
    refreshTagWatch(keepExistingContent = false)
}

fun HomeViewModel.selectTagWatchSort(sort: TagWatchSortOption) {
    if (tagWatchUiState.value.sortOption == sort) return
    updateTagWatchUiState { it.copy(sortOption = sort) }
    scope.launch { watchedTagPreferences?.setSortOption(sort) }
    if (tagWatchUiState.value.selectedTag != null) {
        refreshTagWatch(keepExistingContent = false)
    }
}

fun HomeViewModel.refreshTagWatch(keepExistingContent: Boolean = tagWatchUiState.value.videos.isNotEmpty()) {
    val tag = tagWatchUiState.value.selectedTag ?: return
    val sort = tagWatchUiState.value.sortOption
    cancelTagWatchJobs()
    tagWatchJob = scope.launch {
        updateTagWatchUiState {
            it.copy(
                isLoading = !keepExistingContent,
                isRefreshing = keepExistingContent,
                isLoadingMore = false,
                errorMessage = null,
                loadMoreError = null,
            )
        }
        val result = try {
            videoRepository.searchVideos(
                query = tag,
                target = SearchTarget.TAG_EXACT,
                sort = sort.searchSort,
                offset = 0,
                limit = TAG_WATCH_PAGE_SIZE,
            )
        } catch (e: CancellationException) {
            throw e
        }
        ensureActive()
        result.onSuccess { list ->
            tagWatchOffset = list.size
            updateTagWatchUiState {
                it.copy(
                    videos = list,
                    isLoading = false,
                    isRefreshing = false,
                    hasMore = list.size >= TAG_WATCH_PAGE_SIZE,
                    errorMessage = null,
                    loadMoreError = null,
                )
            }
        }.onFailure { error ->
            safeLogE("HomeViewModel", "タグウォッチ取得失敗", error)
            updateTagWatchUiState {
                it.copy(
                    isLoading = false,
                    isRefreshing = false,
                    errorMessage = error.localizedMessage ?: "タグ動画の読み込みに失敗しました",
                )
            }
        }
    }
}

fun HomeViewModel.loadNextTagWatchPage() {
    val state = tagWatchUiState.value
    val tag = state.selectedTag ?: return
    if (!state.hasMore || state.isLoading || state.isRefreshing || state.isLoadingMore) return
    val offset = tagWatchOffset
    val sort = state.sortOption
    tagWatchLoadMoreJob?.cancel()
    tagWatchLoadMoreJob = scope.launch {
        updateTagWatchUiState { it.copy(isLoadingMore = true, loadMoreError = null) }
        val result = try {
            videoRepository.searchVideos(
                query = tag,
                target = SearchTarget.TAG_EXACT,
                sort = sort.searchSort,
                offset = offset,
                limit = TAG_WATCH_PAGE_SIZE,
            )
        } catch (e: CancellationException) {
            throw e
        }
        ensureActive()
        result.onSuccess { nextPage ->
            tagWatchOffset += nextPage.size
            updateTagWatchUiState { current ->
                current.copy(
                    videos = (current.videos + nextPage).distinctBy { it.contentId },
                    isLoadingMore = false,
                    hasMore = nextPage.size >= TAG_WATCH_PAGE_SIZE,
                    loadMoreError = null,
                )
            }
        }.onFailure { error ->
            safeLogE("HomeViewModel", "タグウォッチ次ページ取得失敗", error)
            updateTagWatchUiState {
                it.copy(isLoadingMore = false, loadMoreError = "次の動画を読み込めませんでした")
            }
        }
    }
}

fun HomeViewModel.addWatchedTag(rawTag: String) {
    val prefs = watchedTagPreferences ?: return
    scope.launch {
        val result = prefs.addTag(rawTag)
        val message = when (result) {
            is WatchedTagMutationResult.Added -> "「${result.tag}」を追加しました"
            is WatchedTagMutationResult.AlreadyExists -> "「${result.tag}」はすでに登録済みです"
            is WatchedTagMutationResult.LimitExceeded -> "最大 ${result.maxCount} 件まで登録できます"
            is WatchedTagMutationResult.Invalid -> result.reason
            is WatchedTagMutationResult.Removed -> null
        }
        if (result is WatchedTagMutationResult.Added) {
            updateTagWatchUiState { it.copy(selectedTag = result.tag, feedbackMessage = message) }
            refreshTagWatch(keepExistingContent = false)
        } else if (message != null) {
            updateTagWatchUiState { it.copy(feedbackMessage = message) }
        }
    }
}

fun HomeViewModel.removeWatchedTag(rawTag: String) {
    val prefs = watchedTagPreferences ?: return
    scope.launch { prefs.removeTag(rawTag) }
}

fun HomeViewModel.moveWatchedTag(fromIndex: Int, toIndex: Int) {
    val prefs = watchedTagPreferences ?: return
    scope.launch { prefs.moveTag(fromIndex, toIndex) }
}

fun HomeViewModel.clearTagWatchFeedback() {
    updateTagWatchUiState { it.copy(feedbackMessage = null) }
}
