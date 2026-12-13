package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import com.github.stm7128.hycohyco.util.safeLogE
import kotlinx.coroutines.launch

/**
 * ライブラリ画面のニコニコアカウント各種クラウド履歴（視聴・いいね！・ニコられた・ニコった）操作拡張。
 */
internal fun LibraryUiState.clearCloudHistoryLoadingFlags(): LibraryUiState = copy(
    isCloudWatchLoading = false,
    isCloudWatchLoadingMore = false,
    isCloudLikeLoading = false,
    isCloudLikeLoadingMore = false,
    isNicoruPassiveLoading = false,
    isNicoruPassiveLoadingMore = false,
    isNicoruActiveLoading = false,
    isNicoruActiveLoadingMore = false,
)

internal fun LibraryViewModel.cancelCloudHistoryRequests() {
    cloudHistoryRequestId++
    cloudHistoryJob?.cancel()
    cloudHistoryJob = null
    updateUiState { it.clearCloudHistoryLoadingFlags() }
}

internal fun <P> LibraryViewModel.launchCloudHistoryRequest(
    prepareState: (LibraryUiState) -> LibraryUiState,
    fetch: suspend (SessionRequestGuard) -> Result<P>,
    onSuccessState: (LibraryUiState, P) -> LibraryUiState,
    errorLabel: String,
    defaultErrorMessage: String,
    onFailureState: (LibraryUiState, String) -> LibraryUiState,
    auxTask: (suspend (SessionRequestGuard, Long) -> Unit)? = null,
) {
    val guard = currentSessionGuard()
    if (!guard.isLoggedIn) return
    cloudHistoryJob?.cancel()
    val requestId = ++cloudHistoryRequestId
    updateUiState { prepareState(it.clearCloudHistoryLoadingFlags()) }
    cloudHistoryJob = scope.launch {
        try {
            if (auxTask != null) {
                launch { auxTask(guard, requestId) }
            }
            fetch(guard).onSuccess { page ->
                if (cloudHistoryRequestId != requestId || !isSessionCurrent(guard)) return@onSuccess
                updateUiState { state -> onSuccessState(state, page) }
            }.onFailure { err ->
                if (cloudHistoryRequestId != requestId || !isSessionCurrent(guard)) return@onFailure
                safeLogE("LibraryCloudHistory", errorLabel, err)
                val message = err.localizedMessage ?: defaultErrorMessage
                updateUiState { state -> onFailureState(state, message) }
            }
        } finally {
            if (cloudHistoryRequestId == requestId) {
                updateUiState { it.clearCloudHistoryLoadingFlags() }
            }
        }
    }
}

fun LibraryViewModel.selectHistorySubTab(subTab: HistorySubTab) {
    val tabChanged = uiState.value.selectedHistorySubTab != subTab
    if (tabChanged) {
        cancelCloudHistoryRequests()
    }
    updateUiState {
        val nextSelection = if (tabChanged && !it.selectionState.isBusy) {
            LibrarySelectionState()
        } else {
            it.selectionState
        }
        it.copy(selectedHistorySubTab = subTab, selectionState = nextSelection)
    }
    if (uiState.value.isUserLoggedIn) {
        loadHistoryTabIfNeeded(subTab)
    }
}

fun LibraryViewModel.refreshSelectedHistoryIfCloud() {
    when (uiState.value.selectedHistorySubTab) {
        HistorySubTab.LOCAL -> Unit
        HistorySubTab.CLOUD_WATCH -> loadCloudWatchHistory(reset = true)
        HistorySubTab.CLOUD_LIKE -> loadCloudLikeHistory(reset = true)
        HistorySubTab.CLOUD_NICORU_PASSIVE -> loadNicoruPassiveHistory(reset = true)
        HistorySubTab.CLOUD_NICORU_ACTIVE -> loadNicoruActiveHistory(reset = true)
    }
}

fun LibraryViewModel.loadHistoryTabIfNeeded(subTab: HistorySubTab) {
    val s = uiState.value
    when (subTab) {
        HistorySubTab.LOCAL -> Unit
        HistorySubTab.CLOUD_WATCH -> if (!s.cloudWatchHasLoaded || s.cloudWatchError != null) loadCloudWatchHistory(reset = true)
        HistorySubTab.CLOUD_LIKE -> if (!s.cloudLikeHasLoaded || s.cloudLikeError != null) loadCloudLikeHistory(reset = true)
        HistorySubTab.CLOUD_NICORU_PASSIVE -> if (!s.nicoruPassiveHasLoaded || s.nicoruPassiveError != null) loadNicoruPassiveHistory(reset = true)
        HistorySubTab.CLOUD_NICORU_ACTIVE -> if (!s.nicoruActiveHasLoaded || s.nicoruActiveError != null) loadNicoruActiveHistory(reset = true)
    }
}

// ==========================================
// 1. クラウド視聴履歴 (/v2/users/me/watch/history)
// ==========================================
fun LibraryViewModel.loadCloudWatchHistory(reset: Boolean = true) {
    val repo = cloudLibraryRepository ?: return
    val current = uiState.value
    if (reset && current.isCloudWatchLoading) return
    if (!reset && (current.isCloudWatchLoading || current.isCloudWatchLoadingMore || current.cloudWatchNextCursor == null)) return
    val cursor = if (reset) null else current.cloudWatchNextCursor
    launchCloudHistoryRequest(
        prepareState = {
            if (reset) it.copy(isCloudWatchLoading = true, cloudWatchError = null, cloudWatchLoadMoreError = null)
            else it.copy(isCloudWatchLoadingMore = true, cloudWatchLoadMoreError = null)
        },
        fetch = { guard -> repo.getCloudWatchHistory(cursor, expectedSession = guard) },
        onSuccessState = { state, page ->
            val merged = if (reset) page.items else (state.cloudWatchItems + page.items).distinctBy { it.itemId }
            state.copy(
                cloudWatchItems = merged,
                cloudWatchNextCursor = page.nextCursor,
                cloudWatchHasLoaded = true,
                isCloudWatchLoading = false,
                isCloudWatchLoadingMore = false,
                cloudWatchError = null,
                cloudWatchLoadMoreError = null,
            )
        },
        errorLabel = "loadCloudWatchHistory失敗",
        defaultErrorMessage = "視聴履歴の取得に失敗しました",
        onFailureState = { state, message ->
            state.copy(
                isCloudWatchLoading = false,
                isCloudWatchLoadingMore = false,
                cloudWatchError = if (reset) message else state.cloudWatchError,
                cloudWatchLoadMoreError = if (reset) null else message,
            )
        },
    )
}

fun LibraryViewModel.deleteCloudWatchHistoryItem(videoId: String) {
    val repo = cloudLibraryRepository ?: return
    val guard = currentSessionGuard()
    if (!guard.isLoggedIn) return
    scope.launch {
        updateUiState { s -> s.copy(cloudWatchItems = s.cloudWatchItems.filterNot { it.video.contentId == videoId }) }
        repo.deleteCloudWatchHistory(videoId, expectedSession = guard).onFailure { err ->
            if (!isSessionCurrent(guard)) return@launch
            safeLogE("LibraryCloudHistory", "クラウド視聴履歴削除失敗", err)
            cancelCloudHistoryRequests()
            loadCloudWatchHistory(reset = true)
        }
    }
}

fun LibraryViewModel.clearAllCloudWatchHistory() {
    val repo = cloudLibraryRepository ?: return
    val guard = currentSessionGuard()
    if (!guard.isLoggedIn) return
    scope.launch {
        updateUiState { it.copy(cloudWatchItems = emptyList(), cloudWatchNextCursor = null) }
        repo.deleteCloudWatchHistory(null, expectedSession = guard).onFailure { err ->
            if (!isSessionCurrent(guard)) return@launch
            safeLogE("LibraryCloudHistory", "クラウド視聴履歴全消去失敗", err)
            cancelCloudHistoryRequests()
            loadCloudWatchHistory(reset = true)
        }
    }
}

// ==========================================
// 2. いいね！履歴 (/v1/users/me/likes)
// ==========================================
fun LibraryViewModel.loadCloudLikeHistory(reset: Boolean = true) {
    val repo = cloudLibraryRepository ?: return
    val current = uiState.value
    if (reset && current.isCloudLikeLoading) return
    if (!reset && (current.isCloudLikeLoading || current.isCloudLikeLoadingMore || !current.cloudLikeHasMore)) return
    val targetPage = if (reset) 1 else current.cloudLikePage + 1
    launchCloudHistoryRequest(
        prepareState = {
            if (reset) it.copy(isCloudLikeLoading = true, cloudLikeError = null, cloudLikeLoadMoreError = null)
            else it.copy(isCloudLikeLoadingMore = true, cloudLikeLoadMoreError = null)
        },
        fetch = { guard -> repo.getCloudLikeHistory(page = targetPage, expectedSession = guard) },
        onSuccessState = { state, page ->
            val merged = if (reset) page.items else (state.cloudLikeItems + page.items).distinctBy { it.video.contentId }
            state.copy(
                cloudLikeItems = merged,
                cloudLikePage = targetPage,
                cloudLikeHasMore = page.hasNext,
                cloudLikeHasLoaded = true,
                isCloudLikeLoading = false,
                isCloudLikeLoadingMore = false,
                cloudLikeError = null,
                cloudLikeLoadMoreError = null,
            )
        },
        errorLabel = "loadCloudLikeHistory失敗",
        defaultErrorMessage = "いいね！履歴の取得に失敗しました",
        onFailureState = { state, message ->
            state.copy(
                isCloudLikeLoading = false,
                isCloudLikeLoadingMore = false,
                cloudLikeError = if (reset) message else state.cloudLikeError,
                cloudLikeLoadMoreError = if (reset) null else message,
            )
        },
    )
}

fun LibraryViewModel.unlikeHistoryVideo(videoId: String) {
    val repo = cloudLibraryRepository ?: return
    val guard = currentSessionGuard()
    if (!guard.isLoggedIn) return
    scope.launch {
        updateUiState { s -> s.copy(cloudLikeItems = s.cloudLikeItems.filterNot { it.video.contentId == videoId }) }
        repo.unlikeCloudVideo(videoId, expectedSession = guard).onFailure { err ->
            if (!isSessionCurrent(guard)) return@launch
            safeLogE("LibraryCloudHistory", "いいね！解除失敗", err)
            cancelCloudHistoryRequests()
            loadCloudLikeHistory(reset = true)
        }
    }
}
