package com.github.stm7128.hycohyco.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.stm7128.hycohyco.domain.model.OwnerProfile
import com.github.stm7128.hycohyco.domain.model.SearchFilterCriteria
import com.github.stm7128.hycohyco.domain.model.SearchHistoryItem
import com.github.stm7128.hycohyco.domain.model.SearchSort
import com.github.stm7128.hycohyco.domain.model.SearchTarget
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryRepository
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import com.github.stm7128.hycohyco.domain.repository.VideoRepository
import com.github.stm7128.hycohyco.domain.util.suspendRunCatching
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

/**
 * 検索画面の UI 状態
 */
sealed interface SearchUiState {
    /** 検索前 (初期状態) */
    data object Idle : SearchUiState

    /** 検索中 */
    data object Loading : SearchUiState

    /** 既存の一覧を表示したまま更新や追加取得の状態を伝える。 */
    sealed interface Results : SearchUiState {
        val hasMore: Boolean
        val isLoadingMore: Boolean
        val listError: SearchListError?
    }

    /** 検索結果表示 (動画) */
    data class Success(
        val videos: List<VideoSummary>,
        override val hasMore: Boolean = true,
        override val isLoadingMore: Boolean = false,
        override val listError: SearchListError? = null
    ) : Results

    /** 検索結果表示 (ユーザー) */
    data class UserSuccess(
        val users: List<OwnerProfile>,
        override val hasMore: Boolean = false,
        override val isLoadingMore: Boolean = false,
        override val listError: SearchListError? = null
    ) : Results

    /** 検索結果 0 件 */
    data object Empty : SearchUiState

    /** エラー発生 */
    data class Error(val message: String) : SearchUiState
}

enum class SearchListError(val message: String) {
    REFRESH("検索結果を更新できませんでした"),
    NEXT_PAGE("次の検索結果を読み込めませんでした")
}

/**
 * 検索画面の ViewModel
 */
class SearchViewModel internal constructor(
    private val videoRepository: VideoRepository,
    private val libraryRepository: LibraryRepository,
    private val cloudLibraryRepository: CloudLibraryRepository,
    requestScope: CoroutineScope?
) : ViewModel() {
    constructor(
        videoRepository: VideoRepository,
        libraryRepository: LibraryRepository,
        cloudLibraryRepository: CloudLibraryRepository
    ) : this(videoRepository, libraryRepository, cloudLibraryRepository, null)

    private val scope = requestScope ?: viewModelScope

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _target = MutableStateFlow(SearchTarget.KEYWORD)
    val target: StateFlow<SearchTarget> = _target.asStateFlow()

    private val _sort = MutableStateFlow(SearchSort.VIEW_COUNT)
    val sort: StateFlow<SearchSort> = _sort.asStateFlow()

    private val _filterCriteria = MutableStateFlow(SearchFilterCriteria())
    val filterCriteria: StateFlow<SearchFilterCriteria> = _filterCriteria.asStateFlow()

    private val _isShortsTagSearch = MutableStateFlow(false)
    val isShortsTagSearch: StateFlow<Boolean> = _isShortsTagSearch.asStateFlow()

    private val _uiState = MutableStateFlow<SearchUiState>(SearchUiState.Idle)
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _searchHistory = MutableStateFlow<List<SearchHistoryItem>>(emptyList())
    val searchHistory: StateFlow<List<SearchHistoryItem>> = _searchHistory.asStateFlow()
    private val _submittedTagQuery = MutableStateFlow<String?>(null)
    val submittedTagQuery: StateFlow<String?> = _submittedTagQuery.asStateFlow()

    init {
        libraryRepository.getSearchHistory()
            .onEach { history -> _searchHistory.value = history }
            .launchIn(scope)
    }

    fun onQueryChange(newQuery: String) {
        _query.value = newQuery
        _isShortsTagSearch.value = false
    }

    fun onTargetChange(newTarget: SearchTarget) {
        _target.value = newTarget
        _isShortsTagSearch.value = false
        if (_query.value.isNotBlank()) {
            search()
        }
    }

    fun onSortChange(newSort: SearchSort) {
        _sort.value = newSort
        if (_query.value.isNotBlank()) {
            search()
        }
    }

    fun applyFilterCriteria(criteria: SearchFilterCriteria) {
        _filterCriteria.value = criteria
        if (_query.value.isNotBlank() && _target.value.supportsAdvancedFilters) search()
    }

    private var submittedRequest: SearchRequest? = null
    private var currentOffset = 0
    private var currentUserOffset = 0
    private var currentShortPage = 1
    private var searchJob: Job? = null
    private var loadMoreJob: Job? = null
    private val pageSize = 30

    /** 入力欄の条件を確定し、先頭ページを取得する。 */
    fun search() {
        val query = _query.value.trim()
        if (query.isBlank()) {
            searchJob?.cancel()
            loadMoreJob?.cancel()
            submittedRequest = null
            _submittedTagQuery.value = null
            _isRefreshing.value = false
            _uiState.value = SearchUiState.Idle
            return
        }
        val request = SearchRequest(query, _target.value, _sort.value, _isShortsTagSearch.value, _filterCriteria.value)
        submittedRequest = request
        _submittedTagQuery.value = if (request.target == SearchTarget.TAG_EXACT || request.isShortsTagSearch) request.query else null
        fetchFirstPage(request)
    }

    /** 確定済みの条件で結果を更新し、失敗時は一覧とページ位置を保持する。 */
    fun refresh() {
        val request = submittedRequest ?: return
        val retained = _uiState.value as? SearchUiState.Results ?: return
        if (_isRefreshing.value) return
        fetchFirstPage(request, retained.withListStatus())
    }

    private fun fetchFirstPage(request: SearchRequest, retained: SearchUiState.Results? = null) {
        loadMoreJob?.cancel()
        searchJob?.cancel()
        _isRefreshing.value = retained != null
        _uiState.value = retained ?: SearchUiState.Loading
        searchJob = scope.launch {
            val result = suspendRunCatching {
                libraryRepository.recordSearch(request.query)
                if (request.target == SearchTarget.USER) {
                    val page = cloudLibraryRepository.searchUsers(request.query, 0).getOrThrow()
                    ensureActive()
                    currentUserOffset = page.nextOffset
                    if (page.users.isEmpty()) SearchUiState.Empty else SearchUiState.UserSuccess(page.users, page.hasMore)
                } else {
                    val videos = fetchVideos(request, offset = 0, shortPage = 1).getOrThrow()
                    ensureActive()
                    currentOffset = videos.size
                    currentShortPage = 1
                    if (videos.isEmpty()) SearchUiState.Empty else SearchUiState.Success(videos, videos.size >= pageSize)
                }
            }
            ensureActive()
            _uiState.value = result.getOrElse { error ->
                retained?.withListStatus(error = SearchListError.REFRESH)
                    ?: SearchUiState.Error(error.localizedMessage ?: "検索に失敗しました")
            }
            _isRefreshing.value = false
        }
    }

    /** 次ページを取得する。失敗後の再試行でも同じページ位置を使う。 */
    fun loadNextPage() {
        val request = submittedRequest ?: return
        val current = _uiState.value as? SearchUiState.Results ?: return
        if (!current.hasMore || current.isLoadingMore || _isRefreshing.value) return
        _uiState.value = current.withListStatus(isLoadingMore = true)
        loadMoreJob = scope.launch {
            val result = suspendRunCatching {
                when (current) {
                    is SearchUiState.UserSuccess -> loadNextUserPage(request, current)
                    is SearchUiState.Success -> loadNextVideoPage(request, current)
                }
            }
            ensureActive()
            _uiState.value = result.getOrElse {
                current.withListStatus(error = SearchListError.NEXT_PAGE)
            }
        }
    }

    private suspend fun CoroutineScope.loadNextUserPage(
        request: SearchRequest,
        current: SearchUiState.UserSuccess
    ): SearchUiState.UserSuccess {
        val page = cloudLibraryRepository.searchUsers(request.query, currentUserOffset).getOrThrow()
        ensureActive()
        currentUserOffset = page.nextOffset
        return SearchUiState.UserSuccess(
            users = (current.users + page.users).distinctBy { it.id },
            hasMore = page.hasMore
        )
    }

    private suspend fun CoroutineScope.loadNextVideoPage(
        request: SearchRequest,
        current: SearchUiState.Success
    ): SearchUiState.Success {
        val videos = fetchVideos(request, currentOffset, currentShortPage + 1).getOrThrow()
        ensureActive()
        if (request.target == SearchTarget.SHORTS) {
            currentShortPage += 1
        } else {
            currentOffset += videos.size
        }
        return SearchUiState.Success(
            videos = (current.videos + videos).distinctBy { it.contentId },
            hasMore = videos.size >= pageSize
        )
    }

    private suspend fun fetchVideos(request: SearchRequest, offset: Int, shortPage: Int): Result<List<VideoSummary>> =
        if (request.target == SearchTarget.SHORTS) {
            videoRepository.searchShorts(request.query, request.sort, shortPage, pageSize, request.isShortsTagSearch)
        } else {
            videoRepository.searchVideos(request.query, request.target, request.sort, offset, pageSize, request.filter)
        }

    /** 特定のタグを直接指定して検索する（ショート時は tag= パラメータでショートタグ検索を実行） */
    fun searchTag(tag: String, isShorts: Boolean = false) {
        val trimmed = tag.trim()
        if (trimmed.isBlank()) return
        _query.value = trimmed
        _isShortsTagSearch.value = isShorts
        _target.value = if (isShorts) SearchTarget.SHORTS else SearchTarget.TAG_EXACT
        search()
    }

    /** 検索履歴のピン留めを切り替える */
    fun togglePinSearch(keyword: String) {
        scope.launch { libraryRepository.togglePinSearch(keyword) }
    }

    /** 検索履歴を 1 件削除する */
    fun deleteSearchHistory(keyword: String) {
        scope.launch { libraryRepository.deleteSearch(keyword) }
    }

    /** 検索履歴を全消去する (ピン留めは維持) */
    fun clearSearchHistory() {
        scope.launch { libraryRepository.clearSearchHistory() }
    }
}
