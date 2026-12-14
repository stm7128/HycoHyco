package com.github.stm7128.hycohyco.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import com.github.stm7128.hycohyco.domain.model.CollectionVideoEntry
import com.github.stm7128.hycohyco.domain.model.VideoSortOrder
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.ui.common.video.VideoCardContextAction
import com.github.stm7128.hycohyco.ui.common.video.VideoItemCard
import com.github.stm7128.hycohyco.ui.common.video.VideoSortBar
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoProgressIndicator
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPullToRefreshBox
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * 公式「あとで見る」一覧表示（ソート済みリストのキュー付き再生対応）
 */
@Composable
fun WatchLaterListView(
    videos: List<VideoSummary>,
    isLoading: Boolean,
    onVideoClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    onVideoClickWithQueue: ((VideoSummary, List<VideoSummary>) -> Unit)? = null,
    onDeleteVideo: ((String, Long) -> Unit)? = null,
    onRefresh: () -> Unit = {},
    onRetry: () -> Unit = onRefresh,
    onBatchDownload: (() -> Unit)? = null,
    errorMessage: String? = null,
    bottomPadding: Dp = 0.dp,
    selectionState: LibrarySelectionState = LibrarySelectionState(),
    onEnterSelection: (Set<String>, String?) -> Unit = { _, _ -> },
    onToggleSelect: (String, Set<String>) -> Unit = { _, _ -> },
    onToggleSelectAll: (Set<String>) -> Unit = {},
    onPruneSelection: (Set<String>) -> Unit = {},
    onExitSelection: () -> Unit = {},
    onIssueConfirmToken: () -> Long = { 0L },
    onCancelConfirmToken: () -> Unit = {},
    onBatchDeleteItems: (Long, List<Long>) -> Unit = { _, _ -> },
    onDialogVisibilityChanged: (Boolean) -> Unit = {},
    sessionGeneration: Long = 0L,
    selectedSort: VideoSortOrder = VideoSortOrder.ADDED_AT_DESC,
    onSortSelected: (VideoSortOrder) -> Unit = {},
    excludedCount: Int = 0,
    entries: List<CollectionVideoEntry> = videos.map { CollectionVideoEntry(it, it.cloudItemId) },
) {
    val colors = HycoTheme.colors
    var pendingBatch by remember(sessionGeneration) { mutableStateOf<BatchConfirmSnapshot<Long>?>(null) }
    val playableVideos = remember(entries) { entries.filter { it.isPlayable }.map { it.video } }
    val visibleKeys = remember(entries) {
        entries.mapNotNull { it.cloudItemId?.takeIf { id -> id > 0L }?.toString() }.toSet()
    }
    val isSelectionActive = selectionState.isActive && selectionState.scope == LibrarySelectionScope.WATCH_LATER
    val effectiveSelected = remember(selectionState.selectedKeys, visibleKeys) {
        selectionState.selectedKeys.intersect(visibleKeys)
    }
    val currentPayloadIds = remember(effectiveSelected) {
        effectiveSelected.mapNotNull { it.toLongOrNull() }.filter { it > 0L }
    }
    LaunchedEffect(isSelectionActive, visibleKeys) { if (isSelectionActive) onPruneSelection(visibleKeys) }
    LaunchedEffect(pendingBatch != null) { onDialogVisibilityChanged(pendingBatch != null) }
    DisposableEffect(Unit) { onDispose { onDialogVisibilityChanged(false) } }

    if (isLoading && entries.isEmpty()) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            HycoProgressIndicator(modifier = Modifier.size(36.dp))
        }
    } else if (entries.isEmpty() && errorMessage != null) {
        CloudEmptyErrorState(
            errorMessage = errorMessage,
            isRefreshing = isLoading,
            onRetry = onRetry,
            modifier = modifier
        )
    } else if (entries.isEmpty()) {
        HycoPullToRefreshBox(
            isRefreshing = isLoading,
            onRefresh = onRefresh,
            modifier = modifier.fillMaxSize(),
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                item {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        HycoIcon(
                            imageVector = HycoIcons.WatchLater,
                            contentDescription = null,
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(48.dp),
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        HycoText(
                            text = "「あとで見る」に動画はありません",
                            color = colors.onSurfaceVariant,
                            fontSize = 14.sp,
                        )
                    }
                }
            }
        }
    } else {
        Column(modifier = modifier.fillMaxSize()) {
            if (errorMessage != null) {
                CloudInlineErrorBanner(errorMessage = errorMessage, onRetry = onRetry)
            }
            if (isSelectionActive) {
                LibrarySelectionBar(
                    selectedCount = effectiveSelected.size,
                    totalVisibleCount = visibleKeys.size,
                    onClose = onExitSelection,
                    onToggleSelectAll = { onToggleSelectAll(visibleKeys) },
                    onConfirmAction = {
                        if (currentPayloadIds.isNotEmpty()) {
                            pendingBatch = BatchConfirmSnapshot(
                                scope = LibrarySelectionScope.WATCH_LATER,
                                detailId = null,
                                sessionGeneration = sessionGeneration,
                                visibleKeys = visibleKeys,
                                selectedKeys = effectiveSelected,
                                payloadTargets = currentPayloadIds,
                                confirmToken = onIssueConfirmToken(),
                            )
                        }
                    },
                    isBusy = selectionState.isBusy,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )
            } else if (onBatchDownload != null || visibleKeys.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    if (visibleKeys.isNotEmpty()) HycoTextButton(text = "選択", onClick = { onEnterSelection(visibleKeys, null) })
                    if (onBatchDownload != null && playableVideos.isNotEmpty()) BatchDownloadButton(onBatchDownload, enabled = !isLoading)
                }
            }
            if (excludedCount > 0) {
                HycoText(
                    text = "視聴できない動画 ${excludedCount} 件を除外しました",
                    fontSize = 11.sp,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                )
            }
            VideoSortBar(
                selectedSort = selectedSort,
                onSortSelected = onSortSelected,
                sortOptions = VideoSortOrder.MYLIST_SORT_ORDERS,
                totalCount = entries.size,
                isWatchLater = true,
                enabled = !isLoading && !isSelectionActive && !selectionState.isBusy,
            )

            HycoPullToRefreshBox(
                isRefreshing = isLoading,
                onRefresh = onRefresh,
                modifier = Modifier.fillMaxWidth().weight(1f),
            ) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = bottomPadding),
                ) {
                    items(entries, key = { "${it.video.contentId}_${it.cloudItemId ?: 0L}" }) { entry ->
                        val video = entry.video
                        val itemKey = entry.cloudItemId?.takeIf { it > 0L }?.toString()
                        if (entry.isDeleted) {
                            val capturedGeneration = sessionGeneration
                            DeletedCollectionItemCard(
                                entry = entry,
                                isSelectionMode = isSelectionActive,
                                isSelected = itemKey != null && itemKey in effectiveSelected,
                                onToggleSelect = if (itemKey != null) ({ onToggleSelect(itemKey, visibleKeys) }) else null,
                                onDeleteClick = if (itemKey != null && onDeleteVideo != null) ({ onDeleteVideo(itemKey, capturedGeneration) }) else null,
                                onEnterSelection = if (itemKey != null) ({ onEnterSelection(visibleKeys, itemKey) }) else null,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        } else {
                            VideoItemCard(
                                video = video,
                                onClick = {
                                    if (onVideoClickWithQueue != null) {
                                        onVideoClickWithQueue(video, playableVideos)
                                    } else {
                                        onVideoClick(video.contentId)
                                    }
                                },
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                hideWatchLaterAction = true,
                                contextActions = buildList {
                                    if (itemKey != null) {
                                        add(
                                            VideoCardContextAction(
                                                id = "select_watch_later",
                                                label = "選択して削除",
                                                onClick = { onEnterSelection(visibleKeys, itemKey) },
                                            ),
                                        )
                                    }
                                    val capturedGeneration = sessionGeneration
                                    onDeleteVideo?.let { onDelete ->
                                        add(
                                            VideoCardContextAction(
                                                id = "delete_watch_later",
                                                label = "「あとで見る」から削除",
                                                isDestructive = true,
                                                onClick = { onDelete(itemKey.orEmpty(), capturedGeneration) },
                                            ),
                                        )
                                    }
                                },
                                isSelectionMode = isSelectionActive,
                                isSelected = itemKey != null && itemKey in effectiveSelected,
                                onToggleSelect = if (itemKey != null) ({ onToggleSelect(itemKey, visibleKeys) }) else null,
                            )
                        }
                    }
                }
            }
        }
    }

    LibraryVerifiedBatchConfirmDialog(
        snapshot = pendingBatch,
        currentScope = if (isSelectionActive) LibrarySelectionScope.WATCH_LATER else selectionState.scope,
        currentDetailId = null,
        currentSessionGeneration = sessionGeneration,
        currentVisibleKeys = visibleKeys,
        currentEffectiveSelected = effectiveSelected,
        currentPayloadTargets = currentPayloadIds,
        isBusy = selectionState.isBusy,
        title = "「あとで見る」から削除",
        buildMessage = { count, reconfirm -> "選択した ${count} 件の動画を削除しますか？${formatReconfirmNotice(reconfirm, "削除")}" },
        confirmText = "削除",
        onSnapshotChange = { pendingBatch = it },
        onCancelConfirmToken = onCancelConfirmToken,
        onExecute = { ids, token -> if (token != null) onBatchDeleteItems(token, ids) },
    )
}
