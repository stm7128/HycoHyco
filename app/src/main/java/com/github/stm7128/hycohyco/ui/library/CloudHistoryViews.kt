package com.github.stm7128.hycohyco.ui.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.CloudLikeHistoryItem
import com.github.stm7128.hycohyco.domain.model.CloudWatchHistoryItem
import com.github.stm7128.hycohyco.ui.common.EndlessScrollEffect
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAlertDialog
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAnimatedOverlaySlot
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPullToRefreshBox
import com.github.stm7128.hycohyco.ui.common.video.VideoCardContextAction
import com.github.stm7128.hycohyco.ui.common.video.VideoItemCard
import com.github.stm7128.hycohyco.ui.player.formatDuration
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSurface
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * クラウド視聴履歴一覧ビュー (/v2/users/me/watch/history)
 */
@Composable
fun CloudWatchHistoryView(
    items: List<CloudWatchHistoryItem>,
    isLoading: Boolean,
    isLoadingMore: Boolean,
    hasMore: Boolean,
    errorMessage: String?,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onPlayVideo: (String, Long?) -> Unit,
    onDeleteItem: (String, Long) -> Unit,
    onClearAll: (Long) -> Unit,
    modifier: Modifier = Modifier,
    loadMoreError: String? = null,
    bottomPadding: Dp = 0.dp,
    selectionState: LibrarySelectionState = LibrarySelectionState(),
    onEnterSelection: (Set<String>, String?) -> Unit = { _, _ -> },
    onToggleSelect: (String, Set<String>) -> Unit = { _, _ -> },
    onToggleSelectAll: (Set<String>) -> Unit = {},
    onPruneSelection: (Set<String>) -> Unit = {},
    onExitSelection: () -> Unit = {},
    onIssueConfirmToken: () -> Long = { 0L },
    onCancelConfirmToken: () -> Unit = {},
    onBatchDelete: (Long, List<String>) -> Unit = { _, _ -> },
    onDialogVisibilityChanged: (Boolean) -> Unit = {},
    autoPagingEnabled: Boolean = true,
    sessionGeneration: Long = 0L,
) {
    var clearDialogGeneration by remember(sessionGeneration) { mutableStateOf<Long?>(null) }
    var pendingBatch by remember(sessionGeneration) { mutableStateOf<BatchConfirmSnapshot<String>?>(null) }
    val visibleKeys = remember(items) {
        items.map { it.video.contentId }.filter { it.isNotBlank() && !it.equals("all", ignoreCase = true) }.toSet()
    }
    val isSelectionActive = selectionState.isActive && selectionState.scope == LibrarySelectionScope.CLOUD_WATCH_HISTORY
    val effectiveSelected = remember(selectionState.selectedKeys, visibleKeys) {
        selectionState.selectedKeys.intersect(visibleKeys)
    }
    LaunchedEffect(isSelectionActive, visibleKeys) { if (isSelectionActive) onPruneSelection(visibleKeys) }
    LaunchedEffect(clearDialogGeneration != null, pendingBatch != null) {
        onDialogVisibilityChanged(clearDialogGeneration != null || pendingBatch != null)
    }
    DisposableEffect(Unit) { onDispose { onDialogVisibilityChanged(false) } }

    CloudHistoryStateScaffold(
        isEmpty = items.isEmpty(),
        isLoading = isLoading,
        errorMessage = errorMessage,
        emptyText = "アカウントの視聴履歴はありません",
        onRetry = onRefresh,
        modifier = modifier
    ) {
        val listState = rememberLazyListState()
        EndlessScrollEffect(
            listState = listState,
            hasMore = hasMore,
            isLoadingMore = isLoadingMore,
            loadMoreError = loadMoreError,
            enabled = autoPagingEnabled && !isLoading && !selectionState.isBusy,
            onLoadMore = onLoadMore,
        )

        Column(modifier = Modifier.fillMaxSize()) {
            if (isSelectionActive) {
                LibrarySelectionBar(
                    selectedCount = effectiveSelected.size,
                    totalVisibleCount = visibleKeys.size,
                    onClose = onExitSelection,
                    onToggleSelectAll = { onToggleSelectAll(visibleKeys) },
                    onConfirmAction = {
                        pendingBatch = BatchConfirmSnapshot(
                            scope = LibrarySelectionScope.CLOUD_WATCH_HISTORY,
                            detailId = null,
                            sessionGeneration = sessionGeneration,
                            visibleKeys = visibleKeys,
                            selectedKeys = effectiveSelected,
                            payloadTargets = effectiveSelected.toList(),
                            confirmToken = onIssueConfirmToken(),
                        )
                    },
                    isBusy = selectionState.isBusy,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HycoText(
                        text = "アカウント視聴履歴 (${items.size}件${if (hasMore) "+" else ""})",
                        fontSize = 12.sp,
                        color = HycoTheme.colors.onBackgroundVariant
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (visibleKeys.isNotEmpty()) {
                            HycoTextButton(text = "選択", onClick = { onEnterSelection(visibleKeys, null) })
                        }
                        HycoIconButton(onClick = onRefresh) {
                            HycoIcon(HycoIcons.Refresh, contentDescription = "更新", tint = HycoTheme.colors.onBackgroundVariant, modifier = Modifier.size(18.dp))
                        }
                        HycoIconButton(onClick = { clearDialogGeneration = sessionGeneration }) {
                            HycoIcon(HycoIcons.DeleteOutline, contentDescription = "全消去", tint = HycoTheme.colors.error, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            HycoPullToRefreshBox(
                isRefreshing = isLoading,
                onRefresh = onRefresh,
                modifier = Modifier.fillMaxWidth().weight(1f)
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 4.dp,
                        bottom = 4.dp + bottomPadding
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(items, key = { it.itemId }) { item ->
                        val posMs = (item.playbackPositionSec * 1000L).takeIf { item.playbackPositionSec > 5L }
                        val durMs = item.video.lengthSeconds * 1000L
                        val progressText = if (item.playbackPositionSec > 0L && durMs > 0L) {
                            "${formatDuration(item.playbackPositionSec * 1000L)} / ${formatDuration(durMs)}"
                        } else null

                        val canSelectItem = item.video.contentId in visibleKeys
                        val capturedGeneration = sessionGeneration
                        VideoItemCard(
                            video = item.video.copy(startTime = item.viewedAt.ifBlank { item.video.startTime }),
                            onClick = { onPlayVideo(item.video.contentId, posMs) },
                            progressFraction = item.progressFraction.takeIf { it > 0f },
                            progressDurationText = progressText,
                            contextActions = listOf(
                                VideoCardContextAction(
                                    id = "select_cloud_history",
                                    label = "選択して削除",
                                    onClick = { if (canSelectItem) onEnterSelection(visibleKeys, item.video.contentId) },
                                ),
                                VideoCardContextAction(
                                    id = "delete_cloud_history",
                                    label = "クラウド視聴履歴から削除",
                                    isDestructive = true,
                                    onClick = { onDeleteItem(item.video.contentId, capturedGeneration) }
                                )
                            ),
                            isSelectionMode = isSelectionActive,
                            isSelected = item.video.contentId in effectiveSelected,
                            onToggleSelect = if (canSelectItem) ({ onToggleSelect(item.video.contentId, visibleKeys) }) else null,
                        )
                    }
                    pagingFooterItem(isLoadingMore = isLoadingMore, hasMore = hasMore, loadMoreError = loadMoreError, onLoadMore = onLoadMore)
                }
            }
        }
    }

    LibraryVerifiedBatchConfirmDialog(
        snapshot = pendingBatch,
        currentScope = if (isSelectionActive) LibrarySelectionScope.CLOUD_WATCH_HISTORY else selectionState.scope,
        currentDetailId = null,
        currentSessionGeneration = sessionGeneration,
        currentVisibleKeys = visibleKeys,
        currentEffectiveSelected = effectiveSelected,
        currentPayloadTargets = effectiveSelected.toList(),
        isBusy = selectionState.isBusy,
        title = "クラウド視聴履歴を削除",
        buildMessage = { count, reconfirm -> "選択した ${count} 件の動画を視聴履歴から削除しますか？${formatReconfirmNotice(reconfirm, "削除")}" },
        confirmText = "削除",
        onSnapshotChange = { pendingBatch = it },
        onCancelConfirmToken = onCancelConfirmToken,
        onExecute = { ids, token -> if (token != null) onBatchDelete(token, ids) },
    )

    HycoAlertDialog(
        visible = clearDialogGeneration != null,
        onDismissRequest = { clearDialogGeneration = null },
        title = "アカウント視聴履歴を全削除",
        message = "ニコニコアカウント上の視聴履歴をすべて削除しますか？この操作は元に戻せません。",
        confirmText = "すべて削除",
        onConfirm = {
            val capturedGen = clearDialogGeneration
            clearDialogGeneration = null
            if (capturedGen != null) onClearAll(capturedGen)
        },
        dismissText = "キャンセル",
        isDestructive = true
    )
}
