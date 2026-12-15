package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.domain.model.VideoSortOrder
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

/**
 * [LibraryViewModel] のアカウントセッション切り替え・クラウド状態初期化操作。
 */
internal fun LibraryViewModel.currentSessionGuard(): SessionRequestGuard =
    sessionTracker.currentGuard()

internal fun LibraryViewModel.isSessionCurrent(guard: SessionRequestGuard): Boolean =
    sessionTracker.matches(guard)

internal fun LibraryViewModel.switchLibrarySubTab(tab: LibrarySubTab) {
    val tabChanged = uiState.value.selectedSubTab != tab
    if (tabChanged && !cloudBatchCoordinator.isMutationRunning) {
        cancelCloudHistoryRequests()
        cancelCloudMylistRequests()
    }
    updateUiState {
        val nextSelection = if (tabChanged && !it.selectionState.isBusy) {
            LibrarySelectionState()
        } else {
            it.selectionState
        }
        it.copy(
            selectedSubTab = tab,
            activePlaylist = null,
            activeCloudMylist = null,
            activeCloudMylistVideos = emptyList(),
            activeCloudMylistEntries = emptyList(),
            cloudMylistDetailSort = VideoSortOrder.ADDED_AT_DESC,
            cloudMylistExcludedCount = 0,
            cloudMylistDetailError = null,
            failedCloudMylistRequest = null,
            selectionState = nextSelection,
        )
    }
    if (cloudBatchCoordinator.isMutationRunning) return
    if (tab == LibrarySubTab.MYLIST && uiState.value.isUserLoggedIn) {
        loadMylistTabIfNeeded(uiState.value.selectedMylistSubTab)
    } else if (tab == LibrarySubTab.HISTORY && uiState.value.isUserLoggedIn) {
        loadHistoryTabIfNeeded(uiState.value.selectedHistorySubTab)
    }
}

internal fun LibraryViewModel.observeAccountSession() {
    sessionTracker.state
        .onEach { sessionState ->
            val wasLoggedIn = uiState.value.isUserLoggedIn
            val prevGen = lastSessionGeneration
            lastSessionGeneration = sessionState.generation
            val sessionChanged = prevGen != null && prevGen != sessionState.generation
            val isLoggedIn = sessionState.session.isLoggedIn

            if (sessionChanged) {
                resetCloudStateForSessionSwitch(isLoggedIn = isLoggedIn, sessionGeneration = sessionState.generation)
            } else {
                updateUiState {
                    it.copy(
                        isUserLoggedIn = isLoggedIn,
                        sessionGeneration = sessionState.generation,
                        currentAccountId = sessionState.session.takeIf { s -> s.isLoggedIn }?.userId,
                        currentAccountName = sessionState.session.nickname,
                    )
                }
            }

            if (prevGen == null || sessionChanged) subscribeHistory(sessionState.toGuard())

            if (isLoggedIn && (sessionChanged || !wasLoggedIn || uiState.value.selectedSubTab == LibrarySubTab.MYLIST)) {
                loadMylistTabIfNeeded(uiState.value.selectedMylistSubTab)
            }
            if (isLoggedIn && (sessionChanged || !wasLoggedIn)) {
                loadHistoryTabIfNeeded(uiState.value.selectedHistorySubTab)
            }
        }
        .launchIn(scope)
}

/**
 * ログアウト・アカウント切替・再ログイン時にクラウド専用状態および進行中クラウド Job を即座に初期化する。
 * 統合履歴は再取得し、端末共通のプレイリストとオフライン保存は維持する。
 */
internal fun LibraryViewModel.resetCloudStateForSessionSwitch(
    isLoggedIn: Boolean,
    sessionGeneration: Long = uiState.value.sessionGeneration,
) {
    cloudHistoryRequestId++
    cloudHistoryJob?.cancel()
    cloudHistoryJob = null
    cloudMylistRequestId++
    cloudMylistJob?.cancel()
    cloudMylistJob = null
    cloudMutationJob?.cancel()
    cloudMutationJob = null
    watchHistorySyncJob?.cancel()
    watchHistorySyncJob = null
    enrichHistoryJob?.cancel()
    enrichHistoryGeneration++
    historyTransformGeneration++
    historyTransformJob?.cancel()
    historyTransformJob = null
    cloudBatchCoordinator.invalidate()
    updateUiState {
        it.copy(
            isUserLoggedIn = isLoggedIn,
            sessionGeneration = sessionGeneration,
            currentAccountId = sessionTracker.currentState.session.takeIf { s -> s.isLoggedIn }?.userId,
            currentAccountName = sessionTracker.currentState.session.nickname,
            historyItems = emptyList(),
            filteredHistoryItems = emptyList(),
            watchHistorySyncProgress = com.github.stm7128.hycohyco.domain.model.WatchHistorySyncProgress(),
            watchHistorySyncSummary = null,
            watchLaterVideos = emptyList(),
            watchLaterEntries = emptyList(),
            watchLaterSort = VideoSortOrder.ADDED_AT_DESC,
            cloudWatchLaterExcludedCount = 0,
            watchLaterHasLoaded = false,
            cloudMylists = emptyList(),
            cloudMylistsHasLoaded = false,
            activeCloudMylist = null,
            activeCloudMylistVideos = emptyList(),
            activeCloudMylistEntries = emptyList(),
            cloudMylistDetailSort = VideoSortOrder.ADDED_AT_DESC,
            cloudMylistExcludedCount = 0,
            isCloudLoading = false,
            watchLaterError = null,
            cloudMylistsError = null,
            cloudMylistDetailError = null,
            failedWatchLaterRequest = null,
            failedCloudMylistRequest = null,
            cloudWatchItems = emptyList(),
            cloudWatchNextCursor = null,
            cloudWatchHasLoaded = false,
            isCloudWatchLoading = false,
            isCloudWatchLoadingMore = false,
            cloudWatchError = null,
            cloudWatchLoadMoreError = null,
            cloudLikeItems = emptyList(),
            cloudLikePage = 1,
            cloudLikeHasMore = false,
            cloudLikeHasLoaded = false,
            isCloudLikeLoading = false,
            isCloudLikeLoadingMore = false,
            cloudLikeError = null,
            cloudLikeLoadMoreError = null,
            nicoruPassiveItems = emptyList(),
            nicoruPassiveNextCursor = null,
            nicoruPassiveTotalCount = null,
            nicoruPassiveHasLoaded = false,
            isNicoruPassiveLoading = false,
            isNicoruPassiveLoadingMore = false,
            nicoruPassiveError = null,
            nicoruPassiveLoadMoreError = null,
            nicoruActiveItems = emptyList(),
            nicoruActiveNextCursor = null,
            nicoruActiveHasLoaded = false,
            isNicoruActiveLoading = false,
            isNicoruActiveLoadingMore = false,
            nicoruActiveError = null,
            nicoruActiveLoadMoreError = null,
            cloudRateLimitUntilMs = emptyMap(),
            suppressedAutoReloadScopes = emptySet(),
            dirtyCloudScopes = emptySet(),
            cloudScopeDirtyVersion = emptyMap(),
            dirtyCloudMylists = false,
            dirtyCloudMylistsVersion = 0L,
            selectionState = if (it.selectionState.scope.isCloudSelectionScope() ||
                it.selectionState.scope == LibrarySelectionScope.LOCAL_HISTORY ||
                !it.selectionState.isBusy
            ) {
                LibrarySelectionState()
            } else {
                it.selectionState
            },
        )
    }
}
