package com.github.stm7128.hycohyco.ui.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTabRow

/**
 * 履歴統合コンテナ (端末履歴 / クラウド視聴 / いいね！ / ニコられた / ニコった)
 */
@Composable
internal fun HistoryContainer(
    uiState: LibraryUiState,
    onSelectHistorySubTab: (HistorySubTab) -> Unit,
    onPlayVideo: (String) -> Unit,
    onPlayVideoAtPosition: (String, Long?) -> Unit,
    viewModel: LibraryViewModel,
    bottomPadding: Dp = 0.dp,
    onDialogVisibilityChanged: (Boolean) -> Unit = {},
) {
    Column(modifier = Modifier.fillMaxSize()) {
        HycoTabRow(
            tabs = HistorySubTab.entries.map { it.title },
            selectedTabIndex = HistorySubTab.entries.indexOf(uiState.selectedHistorySubTab).coerceAtLeast(0),
            onTabSelected = { index ->
                HistorySubTab.entries.getOrNull(index)?.let(onSelectHistorySubTab)
            },
            scrollable = true,
            contour = true,
            edgePadding = 16.dp,
            modifier = Modifier.padding(vertical = 4.dp)
        )

        if (uiState.selectedHistorySubTab == HistorySubTab.LOCAL) {
            HistoryListView(
                historyItems = uiState.filteredHistoryItems,
                onPlayVideo = onPlayVideo,
                onDeleteHistory = { id, deleteScope -> viewModel.deleteHistoryItem(id, deleteScope) },
                onClearAll = { deleteScope -> viewModel.clearAllHistory(deleteScope) },
                bottomPadding = bottomPadding,
                selectionState = uiState.selectionState,
                onEnterSelection = { keys, initial -> viewModel.enterSelectionMode(LibrarySelectionScope.LOCAL_HISTORY, keys, initialKey = initial) },
                onToggleSelect = { key, keys -> viewModel.toggleSelectionKey(key, keys) },
                onToggleSelectAll = { keys -> viewModel.toggleSelectAllOrClear(keys) },
                onPruneSelection = { keys -> viewModel.pruneSelection(LibrarySelectionScope.LOCAL_HISTORY, keys) },
                onExitSelection = { viewModel.exitSelectionMode() },
                onBatchDelete = { ids, deleteScope -> viewModel.deleteSelectedWatchHistories(ids, deleteScope) },
                onDialogVisibilityChanged = onDialogVisibilityChanged,
                isUserLoggedIn = uiState.isUserLoggedIn,
                accountId = uiState.currentAccountId,
                accountName = uiState.currentAccountName,
                syncProgress = uiState.watchHistorySyncProgress,
                syncSummary = uiState.watchHistorySyncSummary,
                onImportCloudHistory = { viewModel.importCloudWatchHistory() },
                onCancelImportCloudHistory = { viewModel.cancelCloudWatchHistoryImport(uiState.watchHistorySyncProgress.runId) },
                onDismissSyncSummary = { viewModel.dismissWatchHistorySyncSummary() },
                totalHistoryCount = uiState.historyItems.size,
                query = uiState.watchHistoryQuery,
                queryVersion = uiState.watchHistoryQueryVersion,
                onSearchTextChange = { viewModel.setWatchHistorySearchQuery(it) },
                onSortOrderChange = { viewModel.setWatchHistorySortOrder(it) },
                onUpdateQuery = { viewModel.updateWatchHistoryQuery(it) },
                onClearFiltersOnly = { viewModel.clearWatchHistoryFiltersOnly() },
                onResetQuery = { viewModel.resetWatchHistoryQuery() },
                sessionGeneration = uiState.sessionGeneration,
            )
            return
        }

        if (!uiState.isUserLoggedIn) {
            LoginPromptBox("設定画面からニコニコアカウントにログインすると、公式の視聴・いいね！・ニコる履歴を閲覧できます")
            return
        }

        when (uiState.selectedHistorySubTab) {
            HistorySubTab.LOCAL -> Unit
            HistorySubTab.CLOUD_WATCH -> CloudWatchHistoryView(
                items = uiState.cloudWatchItems,
                isLoading = uiState.isCloudWatchLoading,
                isLoadingMore = uiState.isCloudWatchLoadingMore,
                hasMore = uiState.cloudWatchNextCursor != null,
                errorMessage = uiState.cloudWatchError,
                loadMoreError = uiState.cloudWatchLoadMoreError,
                onRefresh = { viewModel.loadCloudWatchHistory(reset = true) },
                onLoadMore = { viewModel.loadCloudWatchHistory(reset = false) },
                onPlayVideo = onPlayVideoAtPosition,
                onDeleteItem = { id, gen -> viewModel.deleteCloudWatchHistoryItem(id, gen) },
                onClearAll = { gen -> viewModel.clearAllCloudWatchHistory(gen) },
                bottomPadding = bottomPadding,
                selectionState = uiState.selectionState,
                onEnterSelection = { keys, initial -> viewModel.enterSelectionMode(LibrarySelectionScope.CLOUD_WATCH_HISTORY, keys, initialKey = initial) },
                onToggleSelect = { key, keys -> viewModel.toggleSelectionKey(key, keys) },
                onToggleSelectAll = { keys -> viewModel.toggleSelectAllOrClear(keys) },
                onPruneSelection = { keys -> viewModel.pruneSelection(LibrarySelectionScope.CLOUD_WATCH_HISTORY, keys) },
                onExitSelection = { viewModel.exitSelectionMode() },
                onIssueConfirmToken = { viewModel.issueCloudBatchConfirmToken() },
                onCancelConfirmToken = { viewModel.cancelCloudBatchConfirmation() },
                onBatchDelete = { token, ids -> viewModel.deleteSelectedCloudWatchHistory(token, ids) },
                onDialogVisibilityChanged = onDialogVisibilityChanged,
                autoPagingEnabled = isCloudScopeAutoLoadAllowed(
                    uiState,
                    LibrarySelectionScope.CLOUD_WATCH_HISTORY,
                    viewModel.cloudBatchCoordinator.currentTimeMs(),
                ),
                sessionGeneration = uiState.sessionGeneration,
            )
            HistorySubTab.CLOUD_LIKE -> CloudLikeHistoryView(
                items = uiState.cloudLikeItems,
                isLoading = uiState.isCloudLikeLoading,
                isLoadingMore = uiState.isCloudLikeLoadingMore,
                hasMore = uiState.cloudLikeHasMore,
                errorMessage = uiState.cloudLikeError,
                loadMoreError = uiState.cloudLikeLoadMoreError,
                onRefresh = { viewModel.loadCloudLikeHistory(reset = true) },
                onLoadMore = { viewModel.loadCloudLikeHistory(reset = false) },
                onPlayVideo = onPlayVideoAtPosition,
                onUnlikeVideo = { id, gen -> viewModel.unlikeHistoryVideo(id, gen) },
                bottomPadding = bottomPadding,
                selectionState = uiState.selectionState,
                onEnterSelection = { keys, initial -> viewModel.enterSelectionMode(LibrarySelectionScope.CLOUD_LIKE_HISTORY, keys, initialKey = initial) },
                onToggleSelect = { key, keys -> viewModel.toggleSelectionKey(key, keys) },
                onToggleSelectAll = { keys -> viewModel.toggleSelectAllOrClear(keys) },
                onPruneSelection = { keys -> viewModel.pruneSelection(LibrarySelectionScope.CLOUD_LIKE_HISTORY, keys) },
                onExitSelection = { viewModel.exitSelectionMode() },
                onIssueConfirmToken = { viewModel.issueCloudBatchConfirmToken() },
                onCancelConfirmToken = { viewModel.cancelCloudBatchConfirmation() },
                onBatchUnlike = { token, ids -> viewModel.unlikeSelectedCloudHistory(token, ids) },
                onDialogVisibilityChanged = onDialogVisibilityChanged,
                autoPagingEnabled = isCloudScopeAutoLoadAllowed(
                    uiState,
                    LibrarySelectionScope.CLOUD_LIKE_HISTORY,
                    viewModel.cloudBatchCoordinator.currentTimeMs(),
                ),
                sessionGeneration = uiState.sessionGeneration,
            )
            HistorySubTab.CLOUD_NICORU_PASSIVE -> CloudNicoruHistoryView(
                isPassive = true,
                items = uiState.nicoruPassiveItems,
                isLoading = uiState.isNicoruPassiveLoading,
                isLoadingMore = uiState.isNicoruPassiveLoadingMore,
                hasMore = uiState.nicoruPassiveNextCursor != null,
                errorMessage = uiState.nicoruPassiveError,
                loadMoreError = uiState.nicoruPassiveLoadMoreError,
                totalReceiveCount = uiState.nicoruPassiveTotalCount,
                byVideoOwner = uiState.nicoruByVideoOwner,
                onToggleByVideoOwner = { viewModel.toggleNicoruByVideoOwner(it) },
                onRefresh = { viewModel.loadNicoruPassiveHistory(reset = true) },
                onLoadMore = { viewModel.loadNicoruPassiveHistory(reset = false) },
                onPlayVideoAtPosition = onPlayVideoAtPosition,
                bottomPadding = bottomPadding
            )
            HistorySubTab.CLOUD_NICORU_ACTIVE -> CloudNicoruHistoryView(
                isPassive = false,
                items = uiState.nicoruActiveItems,
                isLoading = uiState.isNicoruActiveLoading,
                isLoadingMore = uiState.isNicoruActiveLoadingMore,
                hasMore = uiState.nicoruActiveNextCursor != null,
                errorMessage = uiState.nicoruActiveError,
                loadMoreError = uiState.nicoruActiveLoadMoreError,
                onRefresh = { viewModel.loadNicoruActiveHistory(reset = true) },
                onLoadMore = { viewModel.loadNicoruActiveHistory(reset = false) },
                onPlayVideoAtPosition = onPlayVideoAtPosition,
                onDeleteNicoruSend = { id, gen -> viewModel.deleteNicoruSendHistory(id, gen) },
                bottomPadding = bottomPadding,
                selectionState = uiState.selectionState,
                onEnterSelection = { keys, initial -> viewModel.enterSelectionMode(LibrarySelectionScope.CLOUD_NICORU_ACTIVE, keys, initialKey = initial) },
                onToggleSelect = { key, keys -> viewModel.toggleSelectionKey(key, keys) },
                onToggleSelectAll = { keys -> viewModel.toggleSelectAllOrClear(keys) },
                onPruneSelection = { keys -> viewModel.pruneSelection(LibrarySelectionScope.CLOUD_NICORU_ACTIVE, keys) },
                onExitSelection = { viewModel.exitSelectionMode() },
                onIssueConfirmToken = { viewModel.issueCloudBatchConfirmToken() },
                onCancelConfirmToken = { viewModel.cancelCloudBatchConfirmation() },
                onBatchDeleteNicoru = { token, ids -> viewModel.deleteSelectedNicoruSendItems(token, ids) },
                onDialogVisibilityChanged = onDialogVisibilityChanged,
                autoPagingEnabled = isCloudScopeAutoLoadAllowed(
                    uiState,
                    LibrarySelectionScope.CLOUD_NICORU_ACTIVE,
                    viewModel.cloudBatchCoordinator.currentTimeMs(),
                ),
                sessionGeneration = uiState.sessionGeneration,
            )
        }
    }
}

/** マイリスト統合コンテナ (ローカル / あとで見る / 公式マイリスト) */
@Composable
internal fun MylistContainer(
    uiState: LibraryUiState,
    onSelectMylistSubTab: (MylistSubTab) -> Unit,
    onVideoClick: (String) -> Unit,
    viewModel: LibraryViewModel,
    onBatchDownloadWatchLater: () -> Unit,
    onVideoClickWithQueue: ((VideoSummary, List<VideoSummary>) -> Unit)? = null,
    bottomPadding: Dp = 0.dp,
    onDialogVisibilityChanged: (Boolean) -> Unit = {},
) {
    Column(modifier = Modifier.fillMaxSize()) {
        HycoTabRow(
            tabs = MylistSubTab.entries.map { it.title },
            selectedTabIndex = MylistSubTab.entries.indexOf(uiState.selectedMylistSubTab).coerceAtLeast(0),
            onTabSelected = { index ->
                MylistSubTab.entries.getOrNull(index)?.let(onSelectMylistSubTab)
            },
            scrollable = false,
            contour = true,
            edgePadding = 16.dp,
            modifier = Modifier.padding(vertical = 4.dp)
        )

        if (uiState.selectedMylistSubTab == MylistSubTab.LOCAL) {
            PlaylistListView(
                playlists = uiState.playlists,
                onOpenPlaylist = { viewModel.openPlaylistDetail(it) },
                onCreatePlaylist = { viewModel.createPlaylist(it) },
                onDeletePlaylist = { viewModel.deletePlaylist(it) },
                onRenamePlaylist = viewModel::renamePlaylist,
                bottomPadding = bottomPadding,
                selectionState = uiState.selectionState,
                onEnterSelection = { keys, initial -> viewModel.enterSelectionMode(LibrarySelectionScope.LOCAL_PLAYLISTS, keys, initialKey = initial) },
                onToggleSelect = { key, keys -> viewModel.toggleSelectionKey(key, keys) },
                onToggleSelectAll = { keys -> viewModel.toggleSelectAllOrClear(keys) },
                onPruneSelection = { keys -> viewModel.pruneSelection(LibrarySelectionScope.LOCAL_PLAYLISTS, keys) },
                onExitSelection = { viewModel.exitSelectionMode() },
                onBatchDelete = { ids -> viewModel.deleteSelectedPlaylists(ids) },
                onDialogVisibilityChanged = onDialogVisibilityChanged,
            )
            return
        }

        if (!uiState.isUserLoggedIn) {
            LoginPromptBox("設定画面からログインすると、公式の「あとで見る」やマイリストと同期できます")
            return
        }

        when (uiState.selectedMylistSubTab) {
            MylistSubTab.LOCAL -> Unit
            MylistSubTab.WATCH_LATER -> WatchLaterListView(
                videos = uiState.watchLaterVideos,
                isLoading = uiState.isCloudLoading,
                onVideoClick = onVideoClick,
                onVideoClickWithQueue = onVideoClickWithQueue,
                onDeleteVideo = { id, gen -> viewModel.deleteWatchLaterItem(id, gen) },
                onBatchDownload = onBatchDownloadWatchLater,
                onRefresh = { viewModel.refreshCloudData() },
                onRetry = { viewModel.retryWatchLater() },
                errorMessage = uiState.watchLaterError,
                bottomPadding = bottomPadding,
                selectionState = uiState.selectionState,
                onEnterSelection = { keys, initial -> viewModel.enterSelectionMode(LibrarySelectionScope.WATCH_LATER, keys, initialKey = initial) },
                onToggleSelect = { key, keys -> viewModel.toggleSelectionKey(key, keys) },
                onToggleSelectAll = { keys -> viewModel.toggleSelectAllOrClear(keys) },
                onPruneSelection = { keys -> viewModel.pruneSelection(LibrarySelectionScope.WATCH_LATER, keys) },
                onExitSelection = { viewModel.exitSelectionMode() },
                onIssueConfirmToken = { viewModel.issueCloudBatchConfirmToken() },
                onCancelConfirmToken = { viewModel.cancelCloudBatchConfirmation() },
                onBatchDeleteItems = { token, ids -> viewModel.deleteSelectedWatchLaterItems(token, ids) },
                onDialogVisibilityChanged = onDialogVisibilityChanged,
                sessionGeneration = uiState.sessionGeneration,
                selectedSort = uiState.watchLaterSort,
                onSortSelected = { viewModel.changeWatchLaterSort(it) },
                excludedCount = uiState.cloudWatchLaterExcludedCount,
                entries = uiState.displayWatchLaterEntries,
            )
            MylistSubTab.CLOUD_MYLIST -> CloudMylistListView(
                mylists = uiState.cloudMylists,
                isLoading = uiState.isCloudLoading,
                onMylistClick = { viewModel.openCloudMylist(it) },
                onCreateMylist = { name, desc, isPublic, gen ->
                    viewModel.createCloudMylist(name, desc, isPublic, gen)
                },
                onRefresh = { viewModel.refreshCloudData() },
                errorMessage = uiState.cloudMylistsError,
                bottomPadding = bottomPadding,
                sessionGeneration = uiState.sessionGeneration,
            )
        }
    }
}
