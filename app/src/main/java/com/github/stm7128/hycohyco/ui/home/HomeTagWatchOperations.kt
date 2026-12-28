package com.github.stm7128.hycohyco.ui.home

import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.domain.model.SearchTarget
import com.github.stm7128.hycohyco.domain.model.TagWatchSortOption
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.model.WatchedTagMutationResult
import com.github.stm7128.hycohyco.domain.model.WatchedTagSettings
import com.github.stm7128.hycohyco.util.safeLogE
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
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
    combine(
        prefs.watchedTags.distinctUntilChanged(),
        prefs.sortOption.distinctUntilChanged(),
    ) { tags, sort -> tags to sort }
        .distinctUntilChanged()
        .onEach { (tags, sort) ->
            val current = tagWatchUiState.value
            val previousSelected = current.selectedTag
            val previousSort = current.sortOption
            val nextSelected = when {
                tags.isEmpty() -> null
                previousSelected != null && WatchedTagSettings.containsTag(tags, previousSelected) ->
                    tags.firstOrNull { WatchedTagSettings.normalizeKey(it) == WatchedTagSettings.normalizeKey(previousSelected) }
                else -> tags.first()
            }
            val selectionChanged = nextSelected != previousSelected
            val sortChanged = sort != previousSort
            updateTagWatchUiState { state ->
                if (tags.isEmpty()) {
                    state.copy(
                        watchedTags = emptyList(),
                        selectedTag = null,
                        sortOption = sort,
                        videos = emptyList(),
                        isLoading = false,
                        isRefreshing = false,
                        isLoadingMore = false,
                        hasMore = false,
                        errorMessage = null,
                        loadMoreError = null,
                    )
                } else {
                    state.copy(watchedTags = tags, selectedTag = nextSelected, sortOption = sort)
                }
            }
            if (tags.isEmpty()) {
                tagWatchOffset = 0
                cancelTagWatchJobs()
            } else if ((selectionChanged || sortChanged) && tabsUiState.value.selectedMode == HomeMode.TAG_WATCH) {
                refreshTagWatch(keepExistingContent = false)
            }
        }
        .launchIn(scope)
}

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
    scope.launch {
        try {
            watchedTagPreferences?.setSortOption(sort)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            safeLogE("HomeViewModel", "タグウォッチ並び替え保存失敗", e)
            updateTagWatchUiState { it.copy(feedbackMessage = "並び替え設定の保存に失敗しました") }
        }
    }
    if (tagWatchUiState.value.selectedTag != null) {
        refreshTagWatch(keepExistingContent = false)
    }
}

fun HomeViewModel.refreshTagWatch(keepExistingContent: Boolean = tagWatchUiState.value.videos.isNotEmpty()) {
    val tag = tagWatchUiState.value.selectedTag ?: return
    val sort = tagWatchUiState.value.sortOption
    cancelTagWatchJobs()
    if (!keepExistingContent) {
        tagWatchOffset = 0
        updateTagWatchUiState {
            it.copy(
                videos = emptyList(),
                isLoading = true,
                isRefreshing = false,
                isLoadingMore = false,
                hasMore = false,
                errorMessage = null,
                loadMoreError = null,
            )
        }
    } else {
        updateTagWatchUiState {
            it.copy(
                isLoading = false,
                isRefreshing = true,
                isLoadingMore = false,
                errorMessage = null,
                loadMoreError = null,
            )
        }
    }
    tagWatchJob = scope.launch {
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
                    videos = list.distinctBy { video -> video.contentId },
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
        val result = try {
            prefs.addTag(rawTag)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            safeLogE("HomeViewModel", "ウォッチタグ追加失敗", e)
            updateTagWatchUiState { it.copy(feedbackMessage = "タグの追加に失敗しました") }
            return@launch
        }
        val message = when (result) {
            is WatchedTagMutationResult.Added -> "「${result.tag}」を追加しました"
            is WatchedTagMutationResult.AlreadyExists -> "「${result.tag}」はすでに登録済みです"
            is WatchedTagMutationResult.LimitExceeded -> "最大 ${result.maxCount} 件まで登録できます"
            is WatchedTagMutationResult.Invalid -> result.reason
            is WatchedTagMutationResult.Removed -> null
        }
        if (result is WatchedTagMutationResult.Added) {
            val current = tagWatchUiState.value
            val needsRefresh = current.selectedTag != result.tag ||
                (current.videos.isEmpty() && !current.isLoading)
            updateTagWatchUiState { it.copy(selectedTag = result.tag, feedbackMessage = message) }
            if (needsRefresh && tabsUiState.value.selectedMode == HomeMode.TAG_WATCH) {
                refreshTagWatch(keepExistingContent = false)
            }
        } else if (message != null) {
            updateTagWatchUiState { it.copy(feedbackMessage = message) }
        }
    }
}

fun HomeViewModel.removeWatchedTag(rawTag: String) {
    val prefs = watchedTagPreferences ?: return
    scope.launch {
        try {
            prefs.removeTag(rawTag)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            safeLogE("HomeViewModel", "ウォッチタグ削除失敗", e)
            updateTagWatchUiState { it.copy(feedbackMessage = "タグの削除に失敗しました") }
        }
    }
}

fun HomeViewModel.moveWatchedTag(fromIndex: Int, toIndex: Int) {
    val prefs = watchedTagPreferences ?: return
    scope.launch {
        try {
            prefs.moveTag(fromIndex, toIndex)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            safeLogE("HomeViewModel", "ウォッチタグ並び替え失敗", e)
            updateTagWatchUiState { it.copy(feedbackMessage = "タグの並び替えに失敗しました") }
        }
    }
}

fun HomeViewModel.clearTagWatchFeedback() {
    updateTagWatchUiState { it.copy(feedbackMessage = null) }
}
