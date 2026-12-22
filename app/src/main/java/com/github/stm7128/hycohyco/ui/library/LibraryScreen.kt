package com.github.stm7128.hycohyco.ui.library

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.ui.common.NotificationPermissionFeature
import com.github.stm7128.hycohyco.ui.common.rememberNotificationPermissionAction
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAnimatedOverlaySlot
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTabRow
import org.koin.androidx.compose.koinViewModel

/**
 * ライブラリ画面（履歴 [端末/視聴/いいね/ニコられた/ニコった]・マイリスト [ローカル/あとで見る/マイリスト]・ダウンロード）
 */
@Composable
fun LibraryScreen(
    onPlayVideo: (String) -> Unit,
    onPlayPlaylist: (videoIds: List<String>, startIndex: Int) -> Unit,
    modifier: Modifier = Modifier,
    isPlayerExpanded: Boolean = false,
    hasActiveOverlay: Boolean = false,
    onPlayDownloadedVideo: (String) -> Unit = onPlayVideo,
    onPlayVideoAtPosition: (String, Long?) -> Unit = { id, _ -> onPlayVideo(id) },
    onPlayCollectionItem: ((VideoSummary, List<VideoSummary>) -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    viewModel: LibraryViewModel = koinViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val bottomPadding = contentPadding.calculateBottomPadding()
    var batchSnapshot by remember { mutableStateOf<BatchDownloadSnapshot?>(null) }
    var hasInnerBatchDialog by remember { mutableStateOf(false) }
    var isPlaylistReorderMode by remember(uiState.activePlaylist?.id) { mutableStateOf(false) }
    val requestNotificationPermission = rememberNotificationPermissionAction()

    LaunchedEffect(
        uiState.selectedSubTab,
        uiState.selectedMylistSubTab,
        uiState.activePlaylist?.id,
        uiState.activeCloudMylist?.id,
        uiState.sessionGeneration,
    ) {
        val currentSnapshot = batchSnapshot ?: return@LaunchedEffect
        if (!isBatchDownloadTargetCurrent(uiState, currentSnapshot)) {
            batchSnapshot = null
        }
    }

    DisposableEffect(Unit) {
        onDispose { viewModel.resetSelectionIfIdle() }
    }

    LaunchedEffect(uiState.actionMessage) {
        val message = uiState.actionMessage ?: return@LaunchedEffect
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        viewModel.clearActionMessage()
    }

    val backDecision = resolveLibraryBackDecision(
        isPlayerExpanded = isPlayerExpanded,
        hasActiveOverlay = hasActiveOverlay,
        hasBatchSheetOpen = batchSnapshot != null,
        hasInnerDialogOpen = hasInnerBatchDialog,
        selectionActive = uiState.selectionState.isActive,
        selectionBusy = uiState.selectionState.isBusy,
        isPlaylistReorderMode = isPlaylistReorderMode,
        hasActivePlaylist = uiState.activePlaylist != null,
        hasActiveCloudMylist = uiState.activeCloudMylist != null,
    )
    BackHandler(enabled = backDecision != LibraryBackDecision.NONE) {
        when (backDecision) {
            LibraryBackDecision.DISMISS_BATCH_DOWNLOAD_SHEET -> batchSnapshot = null
            LibraryBackDecision.CONSUME_BUSY_SELECTION -> Unit
            LibraryBackDecision.EXIT_SELECTION_MODE -> viewModel.exitSelectionMode()
            LibraryBackDecision.EXIT_PLAYLIST_REORDER_MODE -> isPlaylistReorderMode = false
            LibraryBackDecision.CLOSE_PLAYLIST_DETAIL -> viewModel.closePlaylistDetail()
            LibraryBackDecision.CLOSE_CLOUD_MYLIST_DETAIL -> viewModel.closeCloudMylist()
            LibraryBackDecision.NONE -> Unit
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(top = contentPadding.calculateTopPadding())
    ) {
        val activePlaylist = uiState.activePlaylist
        val activeCloudMylist = uiState.activeCloudMylist
        val sessionGeneration = uiState.sessionGeneration
        if (activePlaylist != null) {
            val activePlaylistVideos = uiState.activePlaylistVideos
            PlaylistDetailView(
                playlistTitle = activePlaylist.title,
                videos = activePlaylistVideos,
                onBack = { viewModel.closePlaylistDetail() },
                onPlayAll = { ids ->
                    if (ids.isNotEmpty()) onPlayPlaylist(ids, 0)
                },
                onPlayShuffle = {
                    val ids = activePlaylistVideos.map { it.videoId }.shuffled()
                    if (ids.isNotEmpty()) onPlayPlaylist(ids, 0)
                },
                onPlayItem = { ids, displayIndex ->
                    if (ids.isNotEmpty()) onPlayPlaylist(ids, displayIndex.coerceIn(0, ids.lastIndex))
                },
                onRemoveItem = { videoId ->
                    viewModel.removeVideoFromPlaylist(activePlaylist.id, videoId)
                },
                onRenamePlaylist = { viewModel.renamePlaylist(activePlaylist.id, it, expectedActivePlaylistId = activePlaylist.id) },
                onMoveItem = { from, to -> viewModel.movePlaylistVideo(activePlaylist.id, from, to) },
                onBatchDownload = {
                    batchSnapshot = BatchDownloadSnapshot(
                        origin = BatchDownloadOrigin.LOCAL_PLAYLIST,
                        detailId = activePlaylist.id,
                        sessionGeneration = sessionGeneration,
                        videos = activePlaylistVideos.map { it.toVideoSummary() },
                    )
                },
                bottomPadding = bottomPadding,
                playlistId = activePlaylist.id,
                selectionState = uiState.selectionState,
                onEnterSelection = { keys, initial ->
                    viewModel.enterSelectionMode(LibrarySelectionScope.LOCAL_PLAYLIST_DETAIL, keys, detailId = activePlaylist.id, initialKey = initial)
                },
                onToggleSelect = { key, keys -> viewModel.toggleSelectionKey(key, keys) },
                onToggleSelectAll = { keys -> viewModel.toggleSelectAllOrClear(keys) },
                onPruneSelection = { keys -> viewModel.pruneSelection(LibrarySelectionScope.LOCAL_PLAYLIST_DETAIL, keys, expectedDetailId = activePlaylist.id) },
                onExitSelection = { viewModel.exitSelectionMode() },
                onBatchRemove = { ids -> viewModel.removeSelectedPlaylistVideos(activePlaylist.id, ids) },
                onDialogVisibilityChanged = { hasInnerBatchDialog = it },
                externalReorderMode = isPlaylistReorderMode,
                onReorderModeChanged = { isPlaylistReorderMode = it },
            )
        } else if (activeCloudMylist != null) {
            val active = activeCloudMylist
            val activeCloudMylistVideos = uiState.activeCloudMylistVideos
            val isOwned = uiState.cloudMylists.any { it.id == active.id }
            CloudMylistDetailView(
                mylist = active,
                videos = activeCloudMylistVideos,
                isLoading = uiState.isCloudLoading,
                onBackClick = { viewModel.closeCloudMylist() },
                onVideoClick = onPlayVideo,
                onVideoClickWithQueue = onPlayCollectionItem,
                onDeleteVideo = if (isOwned) ({ itemId, gen -> viewModel.deleteCloudMylistItem(active.id, itemId, gen) }) else null,
                onRefresh = { viewModel.openCloudMylist(active) },
                onRetry = { viewModel.retryCloudMylistDetail() },
                onEditMylist = { name, description, isPublic, gen -> viewModel.updateCloudMylist(active.id, name, description, isPublic, gen) },
                onDeleteMylist = { gen -> viewModel.deleteCloudMylist(active.id, gen) },
                onBatchDownload = {
                    batchSnapshot = BatchDownloadSnapshot(
                        origin = BatchDownloadOrigin.CLOUD_MYLIST,
                        detailId = active.id.toString(),
                        sessionGeneration = sessionGeneration,
                        videos = activeCloudMylistVideos,
                    )
                },
                errorMessage = uiState.cloudMylistDetailError,
                bottomPadding = bottomPadding,
                isOwnedMylist = isOwned,
                selectionState = uiState.selectionState,
                onEnterSelection = { keys, initial ->
                    viewModel.enterSelectionMode(LibrarySelectionScope.CLOUD_MYLIST_DETAIL, keys, detailId = active.id.toString(), initialKey = initial)
                },
                onToggleSelect = { key, keys -> viewModel.toggleSelectionKey(key, keys) },
                onToggleSelectAll = { keys -> viewModel.toggleSelectAllOrClear(keys) },
                onPruneSelection = { keys -> viewModel.pruneSelection(LibrarySelectionScope.CLOUD_MYLIST_DETAIL, keys, expectedDetailId = active.id.toString()) },
                onExitSelection = { viewModel.exitSelectionMode() },
                onIssueConfirmToken = { viewModel.issueCloudBatchConfirmToken() },
                onCancelConfirmToken = { viewModel.cancelCloudBatchConfirmation() },
                onBatchDeleteItems = { token, ids -> viewModel.deleteSelectedCloudMylistItems(token, active.id, ids) },
                onDialogVisibilityChanged = { hasInnerBatchDialog = it },
                sessionGeneration = uiState.sessionGeneration,
                selectedSort = uiState.cloudMylistDetailSort,
                onSortSelected = { viewModel.changeCloudMylistSort(it) },
                excludedCount = uiState.cloudMylistExcludedCount,
                entries = uiState.displayCloudMylistEntries,
            )
        } else {
            // メイン大分類タブバー (履歴 / マイリスト / ダウンロード)
            HycoTabRow(
                tabs = LibrarySubTab.entries.map { it.title },
                selectedTabIndex = LibrarySubTab.entries.indexOf(uiState.selectedSubTab).coerceAtLeast(0),
                onTabSelected = { index ->
                    LibrarySubTab.entries.getOrNull(index)?.let { viewModel.selectSubTab(it) }
                },
                scrollable = false,
                edgePadding = 16.dp,
                modifier = Modifier.padding(vertical = 6.dp)
            )

            when (uiState.selectedSubTab) {
                LibrarySubTab.HISTORY -> HistoryContainer(
                    uiState = uiState,
                    onSelectHistorySubTab = { viewModel.selectHistorySubTab(it) },
                    onPlayVideo = onPlayVideo,
                    onPlayVideoAtPosition = onPlayVideoAtPosition,
                    viewModel = viewModel,
                    bottomPadding = bottomPadding,
                    onDialogVisibilityChanged = { hasInnerBatchDialog = it },
                )

                LibrarySubTab.MYLIST -> MylistContainer(
                    uiState = uiState,
                    onSelectMylistSubTab = { viewModel.selectMylistSubTab(it) },
                    onVideoClick = onPlayVideo,
                    viewModel = viewModel,
                    onBatchDownloadWatchLater = {
                        batchSnapshot = BatchDownloadSnapshot(
                            origin = BatchDownloadOrigin.WATCH_LATER,
                            detailId = null,
                            sessionGeneration = uiState.sessionGeneration,
                            videos = uiState.watchLaterVideos,
                        )
                    },
                    onVideoClickWithQueue = onPlayCollectionItem,
                    bottomPadding = bottomPadding,
                    onDialogVisibilityChanged = { hasInnerBatchDialog = it },
                )

                LibrarySubTab.DOWNLOADS -> DownloadListView(
                    downloads = uiState.downloads,
                    totalSizeBytes = uiState.totalDownloadSizeBytes,
                    onPlayVideo = onPlayDownloadedVideo,
                    onDeleteDownload = { viewModel.deleteDownload(it) },
                    bottomPadding = bottomPadding,
                    selectionState = uiState.selectionState,
                    onEnterSelection = { visibleKeys, initialKey ->
                        viewModel.enterSelectionMode(
                            scope = LibrarySelectionScope.DOWNLOADS,
                            visibleKeys = visibleKeys,
                            initialKey = initialKey,
                        )
                    },
                    onToggleSelect = { key, visibleKeys -> viewModel.toggleSelectionKey(key, visibleKeys) },
                    onToggleSelectAll = { visibleKeys -> viewModel.toggleSelectAllOrClear(visibleKeys) },
                    onPruneSelection = { visibleKeys ->
                        viewModel.pruneSelection(LibrarySelectionScope.DOWNLOADS, visibleKeys)
                    },
                    onExitSelection = { viewModel.exitSelectionMode() },
                    onBatchDeleteTargets = { targets -> viewModel.deleteSelectedDownloads(targets) },
                    onDialogVisibilityChanged = { hasInnerBatchDialog = it },
                )
            }
        }
    }
    HycoAnimatedOverlaySlot(targetState = batchSnapshot) { visible, snapshot, onDismissFinished ->
        BatchDownloadSheet(
            visible = visible,
            videos = snapshot.videos,
            existingDownloads = uiState.downloads,
            onDismiss = { batchSnapshot = null },
            onDismissFinished = onDismissFinished,
            onEnqueue = { type ->
                batchSnapshot = null
                requestNotificationPermission(NotificationPermissionFeature.DOWNLOAD) {
                    viewModel.enqueueBatchDownloads(snapshot, type)
                }
            }
        )
    }
}
