package com.github.stm7128.hycohyco.ui.user

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.github.stm7128.hycohyco.domain.model.UserVideoPage
import com.github.stm7128.hycohyco.domain.model.VideoSortOrder
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** 追加取得失敗時の手動復旧方法。 */
enum class LoadMoreRetryKind { NONE, RETRY_PAGE, RELOAD_FROM_START }

/** 投稿者詳細の動画・ショートタブ共通のサーバー並び替え・ページング状態管理。 */
class UserVideoPagingState(
    private val pageSize: Int = 25,
    private val scope: CoroutineScope,
    private val fetchPage: suspend (page: Int, sortOrder: VideoSortOrder) -> Result<UserVideoPage>,
) {
    var videos by mutableStateOf<List<VideoSummary>>(emptyList())
        private set
    var appliedSort by mutableStateOf(VideoSortOrder.REGISTERED_AT_DESC)
        private set
    var pendingSort by mutableStateOf<VideoSortOrder?>(null)
        private set
    var failedSortRetry by mutableStateOf<VideoSortOrder?>(null)
        private set
    var totalCount by mutableStateOf<Int?>(null)
        private set
    var consumedRawCount by mutableIntStateOf(0)
        private set
    var currentPage by mutableIntStateOf(0)
        private set
    var hasMore by mutableStateOf(false)
        private set
    var isLoadingInitial by mutableStateOf(false)
        private set
    var isLoadingMore by mutableStateOf(false)
        private set
    var initialErrorMessage by mutableStateOf<String?>(null)
        private set
    var sortErrorMessage by mutableStateOf<String?>(null)
        private set
    var loadMoreErrorMessage by mutableStateOf<String?>(null)
        private set
    var loadMoreRetryKind by mutableStateOf(LoadMoreRetryKind.NONE)
        private set
    var isAutoLoadStoppedByAnomaly by mutableStateOf(false)
        private set
    var scrollToTopTrigger by mutableIntStateOf(0)
        private set

    val canAutoLoadMore: Boolean
        get() = hasMore && currentPage >= 1 && !isLoadingInitial && !isLoadingMore &&
            pendingSort == null && sortErrorMessage == null && failedSortRetry == null &&
            loadMoreErrorMessage == null &&
            loadMoreRetryKind == LoadMoreRetryKind.NONE && !isAutoLoadStoppedByAnomaly

    private var requestGeneration = 0L
    private var activeJob: Job? = null
    private var inFlightPage: Int? = null

    /** 進行中ジョブをキャンセルし、状態を初期化する。 */
    fun reset(clearList: Boolean = true) {
        requestGeneration++
        activeJob?.cancel()
        activeJob = null
        inFlightPage = null
        pendingSort = null
        failedSortRetry = null
        isLoadingInitial = false
        isLoadingMore = false
        clearErrorsAndAnomaly()
        if (clearList) {
            videos = emptyList()
            appliedSort = VideoSortOrder.REGISTERED_AT_DESC
            totalCount = null
            consumedRawCount = 0
            currentPage = 0
            hasMore = false
        }
    }

    /** 指定順（既定: 現在順）で 1 ページ目を新規取得する。 */
    fun loadInitial(sortOrder: VideoSortOrder = appliedSort) {
        startPageOneRequest(targetSort = sortOrder, keepCompletedOnFailure = false)
    }

    /** 並び順変更時に 1 ページ目から再取得する。 */
    fun selectSort(newSort: VideoSortOrder) {
        if (newSort == pendingSort) return
        if (pendingSort == null &&
            !isLoadingInitial &&
            newSort == appliedSort &&
            videos.isNotEmpty() &&
            sortErrorMessage == null &&
            failedSortRetry == null
        ) {
            return
        }
        startPageOneRequest(
            targetSort = newSort,
            keepCompletedOnFailure = videos.isNotEmpty(),
        )
    }

    /** 初回取得エラー時の手動再試行を実行する。 */
    fun retryInitial() {
        startPageOneRequest(
            targetSort = failedSortRetry ?: appliedSort,
            keepCompletedOnFailure = false,
        )
    }

    /** 並び替え失敗時の手動再試行を実行する。 */
    fun retrySortChange() {
        startPageOneRequest(
            targetSort = failedSortRetry ?: appliedSort,
            keepCompletedOnFailure = videos.isNotEmpty(),
        )
    }

    /** 次ページを追加取得する。 */
    fun loadMore(auto: Boolean = true) {
        if (isLoadingInitial || pendingSort != null || isLoadingMore || !hasMore) return
        if (auto && (loadMoreErrorMessage != null || isAutoLoadStoppedByAnomaly)) return
        val targetPage = currentPage + 1
        if (inFlightPage == targetPage) return

        val gen = ++requestGeneration
        val requestSort = appliedSort
        inFlightPage = targetPage
        isLoadingMore = true
        loadMoreErrorMessage = null
        loadMoreRetryKind = LoadMoreRetryKind.NONE
        isAutoLoadStoppedByAnomaly = false
        activeJob?.cancel()
        activeJob = scope.launch {
            try {
                fetchPage(targetPage, requestSort).fold(
                    onSuccess = { page ->
                        if (gen != requestGeneration) return@fold
                        applyNextPageSuccess(targetPage, page)
                    },
                    onFailure = { error ->
                        if (gen != requestGeneration) return@fold
                        loadMoreErrorMessage = error.localizedMessage?.takeIf { it.isNotBlank() } ?: "追加の読み込みに失敗しました"
                        loadMoreRetryKind = LoadMoreRetryKind.RETRY_PAGE
                        isAutoLoadStoppedByAnomaly = true
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } finally {
                if (gen == requestGeneration) {
                    isLoadingMore = false
                    inFlightPage = null
                }
            }
        }
    }

    /** 追加取得失敗時の手動再試行を実行する。 */
    fun retryLoadMore() {
        when (loadMoreRetryKind) {
            LoadMoreRetryKind.RELOAD_FROM_START -> {
                if (isLoadingInitial || isLoadingMore || pendingSort != null) return
                startPageOneRequest(targetSort = appliedSort, keepCompletedOnFailure = videos.isNotEmpty())
            }
            LoadMoreRetryKind.RETRY_PAGE, LoadMoreRetryKind.NONE -> loadMore(auto = false)
        }
    }

    private fun startPageOneRequest(
        targetSort: VideoSortOrder,
        keepCompletedOnFailure: Boolean,
    ) {
        val gen = ++requestGeneration
        activeJob?.cancel()
        inFlightPage = 1
        isLoadingMore = false
        isLoadingInitial = true
        pendingSort = targetSort
        failedSortRetry = null
        if (keepCompletedOnFailure) {
            initialErrorMessage = null
            sortErrorMessage = null
        } else {
            clearErrorsAndAnomaly()
            videos = emptyList()
            totalCount = null
            consumedRawCount = 0
            currentPage = 0
            hasMore = false
        }
        activeJob = scope.launch {
            try {
                fetchPage(1, targetSort).fold(
                    onSuccess = { page ->
                        if (gen != requestGeneration) return@fold
                        applyFirstPageSuccess(targetSort, page)
                    },
                    onFailure = { error ->
                        if (gen != requestGeneration) return@fold
                        applyFirstPageFailure(targetSort, keepCompletedOnFailure, error)
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } finally {
                if (gen == requestGeneration) {
                    isLoadingInitial = false
                    pendingSort = null
                    inFlightPage = null
                }
            }
        }
    }

    private fun applyFirstPageSuccess(targetSort: VideoSortOrder, page: UserVideoPage) {
        val incomingTotal = page.totalCount
        val raw = page.rawItemCount.coerceAtLeast(page.videos.size)
        if (raw == 0 && incomingTotal != null && incomingTotal > 0) {
            applyFirstPageFailure(targetSort, videos.isNotEmpty(), IllegalStateException("動画一覧を取得できませんでした（総数との不整合）"))
            return
        }
        videos = page.videos
        appliedSort = targetSort
        totalCount = incomingTotal
        consumedRawCount = raw
        currentPage = 1
        failedSortRetry = null
        clearErrorsAndAnomaly()
        hasMore = computeHasMore(raw, incomingTotal)
        scrollToTopTrigger++
    }

    private fun clearErrorsAndAnomaly() {
        initialErrorMessage = null
        sortErrorMessage = null
        loadMoreErrorMessage = null
        loadMoreRetryKind = LoadMoreRetryKind.NONE
        isAutoLoadStoppedByAnomaly = false
    }

    private fun applyFirstPageFailure(
        targetSort: VideoSortOrder,
        keepCompletedOnFailure: Boolean,
        error: Throwable,
    ) {
        val detail = error.localizedMessage?.takeIf { it.isNotBlank() } ?: "読み込みに失敗しました"
        failedSortRetry = targetSort
        if (keepCompletedOnFailure && videos.isNotEmpty()) {
            sortErrorMessage = "${targetSort.getLabel()} の取得に失敗しました: $detail"
        } else {
            appliedSort = targetSort
            initialErrorMessage = detail
            hasMore = false
        }
    }

    private fun applyNextPageSuccess(targetPage: Int, page: UserVideoPage) {
        val incomingTotal = page.totalCount
        val raw = page.rawItemCount.coerceAtLeast(page.videos.size)
        val newConsumed = consumedRawCount + raw
        if (raw == 0) {
            if (incomingTotal != null && newConsumed < incomingTotal) {
                isAutoLoadStoppedByAnomaly = true
                loadMoreRetryKind = LoadMoreRetryKind.RELOAD_FROM_START
                loadMoreErrorMessage = "続きの動画を取得できませんでした（総数との不整合）。先頭から再取得してください"
                return
            }
            totalCount = incomingTotal
            consumedRawCount = newConsumed
            hasMore = false
            return
        }
        val existingIds = videos.mapTo(HashSet(videos.size)) { it.contentId }
        val appended = page.videos.filterNot { it.contentId in existingIds }
        if (page.videos.isNotEmpty() && appended.isEmpty()) {
            isAutoLoadStoppedByAnomaly = true
            loadMoreRetryKind = LoadMoreRetryKind.RELOAD_FROM_START
            loadMoreErrorMessage = "重複ページを検出したため追加取得を停止しました。先頭から再取得してください"
            return
        }
        videos = videos + appended
        totalCount = incomingTotal
        currentPage = targetPage
        consumedRawCount = newConsumed
        loadMoreRetryKind = LoadMoreRetryKind.NONE
        hasMore = computeHasMore(newConsumed, incomingTotal, lastRawCount = raw)
    }

    private fun computeHasMore(consumedRaw: Int, incomingTotal: Int?, lastRawCount: Int = consumedRaw): Boolean =
        if (incomingTotal != null) consumedRaw < incomingTotal else lastRawCount >= pageSize
}
