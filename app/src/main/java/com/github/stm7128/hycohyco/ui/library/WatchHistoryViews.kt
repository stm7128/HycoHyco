package com.github.stm7128.hycohyco.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem
import com.github.stm7128.hycohyco.domain.model.WatchHistoryQuery
import com.github.stm7128.hycohyco.domain.model.WatchHistorySortOrder
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncProgress
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncSummary
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAlertDialog
import com.github.stm7128.hycohyco.ui.common.video.VideoCardContextAction
import com.github.stm7128.hycohyco.ui.common.video.VideoItemCard
import com.github.stm7128.hycohyco.ui.player.formatDuration
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * 視聴履歴一覧表示ビュー
 */
@Composable
fun HistoryListView(
    historyItems: List<WatchHistoryItem>,
    onPlayVideo: (String) -> Unit,
    onDeleteHistory: (String) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = 0.dp,
    selectionState: LibrarySelectionState = LibrarySelectionState(),
    onEnterSelection: (Set<String>, String?) -> Unit = { _, _ -> },
    onToggleSelect: (String, Set<String>) -> Unit = { _, _ -> },
    onToggleSelectAll: (Set<String>) -> Unit = {},
    onPruneSelection: (Set<String>) -> Unit = {},
    onExitSelection: () -> Unit = {},
    onBatchDelete: (List<String>) -> Unit = {},
    onDialogVisibilityChanged: (Boolean) -> Unit = {},
    isUserLoggedIn: Boolean = false,
    accountName: String = "",
    syncProgress: WatchHistorySyncProgress = WatchHistorySyncProgress(),
    syncSummary: WatchHistorySyncSummary? = null,
    onImportCloudHistory: () -> Unit = {},
    onCancelImportCloudHistory: () -> Unit = {},
    onDismissSyncSummary: () -> Unit = {},
    totalHistoryCount: Int = historyItems.size,
    query: WatchHistoryQuery = WatchHistoryQuery(),
    queryVersion: Long = 0L,
    onSearchTextChange: (String) -> Unit = {},
    onSortOrderChange: (WatchHistorySortOrder) -> Unit = {},
    onUpdateQuery: ((WatchHistoryQuery) -> WatchHistoryQuery) -> Unit = {},
    onClearFiltersOnly: () -> Unit = {},
    onResetQuery: () -> Unit = {},
    sessionGeneration: Long = 0L,
) {
    var showClearDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var showSortSheet by remember { mutableStateOf(false) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var pendingBatch by remember { mutableStateOf<BatchConfirmSnapshot<String>?>(null) }
    var pendingFingerprints by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    val listState = rememberLazyListState()
    val visibleKeys = remember(historyItems) { historyItems.map { it.videoId }.toSet() }
    val currentFingerprints = remember(historyItems) {
        historyItems.associate { it.videoId to "${it.origin.name}:${it.lastWatchedAt}" }
    }
    val isSelectionActive = selectionState.isActive && selectionState.scope == LibrarySelectionScope.LOCAL_HISTORY
    val effectiveSelected = remember(selectionState.selectedKeys, visibleKeys) {
        selectionState.selectedKeys.intersect(visibleKeys)
    }
    LaunchedEffect(queryVersion) {
        if (queryVersion > 0L) listState.scrollToItem(0)
    }
    LaunchedEffect(isSelectionActive, visibleKeys) {
        if (isSelectionActive) onPruneSelection(visibleKeys)
    }
    LaunchedEffect(currentFingerprints, sessionGeneration) {
        val snap = pendingBatch ?: return@LaunchedEffect
        val invalidated = snap.sessionGeneration != sessionGeneration ||
            snap.selectedKeys.any { key -> pendingFingerprints[key] != currentFingerprints[key] }
        if (invalidated) {
            pendingBatch = null
            pendingFingerprints = emptyMap()
        }
    }
    LaunchedEffect(showClearDialog, showImportDialog, showSortSheet, showFilterSheet, pendingBatch != null) {
        onDialogVisibilityChanged(showClearDialog || showImportDialog || showSortSheet || showFilterSheet || pendingBatch != null)
    }
    DisposableEffect(Unit) { onDispose { onDialogVisibilityChanged(false) } }

    Column(modifier = modifier.fillMaxSize()) {
        WatchHistorySyncBanner(
            progress = syncProgress,
            summary = syncSummary,
            onCancel = onCancelImportCloudHistory,
            onRetry = onImportCloudHistory,
            onDismissSummary = onDismissSyncSummary,
        )

        if (totalHistoryCount > 0 || query.isFiltering) {
            WatchHistorySearchBar(
                query = query,
                onSearchTextChange = onSearchTextChange,
                onOpenSortSheet = { showSortSheet = true },
                onOpenFilterSheet = { showFilterSheet = true },
                onResetQuery = onResetQuery,
            )
        }

        if (historyItems.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val emptyText = if (totalHistoryCount == 0) "視聴履歴はありません" else "条件に一致する履歴がありません"
                    HycoText(
                        text = emptyText,
                        color = HycoTheme.colors.onBackgroundVariant,
                        fontSize = 14.sp
                    )
                    if (totalHistoryCount > 0) {
                        HycoTextButton(text = "検索・並び替えをリセット", onClick = onResetQuery)
                    } else if (isUserLoggedIn && !syncProgress.isRunning) {
                        HycoTextButton(
                            text = "クラウドから取り込む",
                            onClick = { showImportDialog = true },
                        )
                    }
                }
            }
        } else {
            if (isSelectionActive) {
                LibrarySelectionBar(
                    selectedCount = effectiveSelected.size,
                    totalVisibleCount = visibleKeys.size,
                    onClose = onExitSelection,
                    onToggleSelectAll = { onToggleSelectAll(visibleKeys) },
                    onConfirmAction = {
                        pendingFingerprints = effectiveSelected.associateWith { currentFingerprints[it].orEmpty() }
                        pendingBatch = BatchConfirmSnapshot(
                            scope = LibrarySelectionScope.LOCAL_HISTORY,
                            detailId = null,
                            sessionGeneration = sessionGeneration,
                            visibleKeys = visibleKeys,
                            selectedKeys = effectiveSelected,
                            payloadTargets = effectiveSelected.toList(),
                        )
                    },
                    isBusy = selectionState.isBusy,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val countLabel = if (query.isFiltering) {
                        "${historyItems.size} / $totalHistoryCount 件の履歴"
                    } else {
                        "${historyItems.size} 件の履歴"
                    }
                    HycoText(countLabel, fontSize = 12.sp, color = HycoTheme.colors.onBackgroundVariant)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (isUserLoggedIn && !syncProgress.isRunning) {
                            HycoTextButton(
                                text = "取り込み",
                                onClick = { showImportDialog = true },
                            )
                        }
                        HycoTextButton(
                            text = "選択",
                            onClick = { onEnterSelection(visibleKeys, null) },
                        )
                        if (!query.isFiltering) {
                            HycoIconButton(onClick = { showClearDialog = true }) {
                                HycoIcon(
                                    imageVector = HycoIcons.DeleteOutline,
                                    contentDescription = "全消去",
                                    tint = HycoTheme.colors.error,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomPadding),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(historyItems, key = { it.videoId }) { item ->
                    VideoItemCard(
                        video = item.toVideoSummary(),
                        onClick = { onPlayVideo(item.videoId) },
                        progressFraction = item.progressRatio,
                        progressDurationText = "${formatDuration(item.lastPositionMs)} / ${formatDuration(item.durationMs)}",
                        contextActions = listOf(
                            VideoCardContextAction(
                                id = "select_local_history",
                                label = "選択して削除",
                                onClick = { onEnterSelection(visibleKeys, item.videoId) },
                            ),
                            VideoCardContextAction(
                                id = "delete_local_history",
                                label = "視聴履歴から削除",
                                isDestructive = true,
                                onClick = { onDeleteHistory(item.videoId) }
                            )
                        ),
                        isSelectionMode = isSelectionActive,
                        isSelected = item.videoId in effectiveSelected,
                        onToggleSelect = { onToggleSelect(item.videoId, visibleKeys) },
                    )
                }
            }
        }
    }

    LibraryVerifiedBatchConfirmDialog(
        snapshot = pendingBatch,
        currentScope = if (isSelectionActive) LibrarySelectionScope.LOCAL_HISTORY else selectionState.scope,
        currentDetailId = null,
        currentSessionGeneration = sessionGeneration,
        currentVisibleKeys = visibleKeys,
        currentEffectiveSelected = effectiveSelected,
        currentPayloadTargets = effectiveSelected.toList(),
        isBusy = selectionState.isBusy,
        title = "視聴履歴を削除",
        buildMessage = { count, reconfirm ->
            "選択した ${count} 件の視聴履歴を端末から削除しますか？\n（端末の保存履歴と現在アカウントの取り込み履歴の両方が対象になり、ニコニコのクラウド履歴には影響しません）" +
                formatReconfirmNotice(reconfirm, "削除")
        },
        confirmText = "削除",
        onSnapshotChange = { pendingBatch = it },
        onExecute = { targets, _ -> onBatchDelete(targets) },
    )

    HycoAlertDialog(
        visible = showClearDialog,
        onDismissRequest = { showClearDialog = false },
        title = "視聴履歴を全消去",
        message = "端末内の視聴履歴をすべて削除しますか？この操作は元に戻せません。",
        confirmText = "すべて削除",
        onConfirm = {
            showClearDialog = false
            onClearAll()
        },
        dismissText = "キャンセル",
        isDestructive = true
    )

    WatchHistoryImportConfirmDialog(
        visible = showImportDialog,
        accountName = accountName,
        onConfirm = {
            showImportDialog = false
            onImportCloudHistory()
        },
        onDismiss = { showImportDialog = false },
    )

    WatchHistorySortSheet(
        visible = showSortSheet,
        currentOrder = query.sortOrder,
        onSelectOrder = onSortOrderChange,
        onDismiss = { showSortSheet = false },
    )

    WatchHistoryFilterSheet(
        visible = showFilterSheet,
        query = query,
        onUpdateQuery = onUpdateQuery,
        onClearFilters = onClearFiltersOnly,
        onDismiss = { showFilterSheet = false },
    )
}
