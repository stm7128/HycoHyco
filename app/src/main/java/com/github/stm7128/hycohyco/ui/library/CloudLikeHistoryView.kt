package com.github.stm7128.hycohyco.ui.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.CloudLikeHistoryItem
import com.github.stm7128.hycohyco.ui.common.EndlessScrollEffect
import com.github.stm7128.hycohyco.ui.common.video.VideoCardContextAction
import com.github.stm7128.hycohyco.ui.common.video.VideoItemCard
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAlertDialog
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAnimatedOverlaySlot
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPullToRefreshBox
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSurface
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * いいね！履歴一覧ビュー (/v1/users/me/likes)
 */
@Composable
fun CloudLikeHistoryView(
    items: List<CloudLikeHistoryItem>,
    isLoading: Boolean,
    isLoadingMore: Boolean,
    hasMore: Boolean,
    errorMessage: String?,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onPlayVideo: (String, Long?) -> Unit,
    onUnlikeVideo: (String, Long) -> Unit,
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
    onBatchUnlike: (Long, List<String>) -> Unit = { _, _ -> },
    onDialogVisibilityChanged: (Boolean) -> Unit = {},
    autoPagingEnabled: Boolean = true,
    sessionGeneration: Long = 0L,
) {
    var unlikeTarget by remember(sessionGeneration) { mutableStateOf<Pair<CloudLikeHistoryItem, Long>?>(null) }
    var pendingBatch by remember(sessionGeneration) { mutableStateOf<BatchConfirmSnapshot<String>?>(null) }
    val visibleKeys = remember(items) { items.map { it.video.contentId }.filter { it.isNotBlank() }.toSet() }
    val isSelectionActive = selectionState.isActive && selectionState.scope == LibrarySelectionScope.CLOUD_LIKE_HISTORY
    val effectiveSelected = remember(selectionState.selectedKeys, visibleKeys) {
        selectionState.selectedKeys.intersect(visibleKeys)
    }
    LaunchedEffect(isSelectionActive, visibleKeys) { if (isSelectionActive) onPruneSelection(visibleKeys) }
    LaunchedEffect(unlikeTarget != null, pendingBatch != null) {
        onDialogVisibilityChanged(unlikeTarget != null || pendingBatch != null)
    }
    DisposableEffect(Unit) { onDispose { onDialogVisibilityChanged(false) } }

    CloudHistoryStateScaffold(
        isEmpty = items.isEmpty(),
        isLoading = isLoading,
        errorMessage = errorMessage,
        emptyText = "「いいね！」した動画はありません",
        onRetry = onRefresh,
        modifier = modifier,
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
                            scope = LibrarySelectionScope.CLOUD_LIKE_HISTORY,
                            detailId = null,
                            sessionGeneration = sessionGeneration,
                            visibleKeys = visibleKeys,
                            selectedKeys = effectiveSelected,
                            payloadTargets = effectiveSelected.toList(),
                            confirmToken = onIssueConfirmToken(),
                        )
                    },
                    actionLabel = "いいね解除",
                    isBusy = selectionState.isBusy,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HycoText("いいね！履歴 (${items.size}件${if (hasMore) "+" else ""})", fontSize = 12.sp, color = HycoTheme.colors.onBackgroundVariant)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (visibleKeys.isNotEmpty()) {
                            HycoTextButton(text = "選択", onClick = { onEnterSelection(visibleKeys, null) })
                        }
                        HycoIconButton(onClick = onRefresh) {
                            HycoIcon(HycoIcons.Refresh, contentDescription = "更新", tint = HycoTheme.colors.onBackgroundVariant, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            HycoPullToRefreshBox(
                isRefreshing = isLoading,
                onRefresh = onRefresh,
                modifier = Modifier.fillMaxWidth().weight(1f),
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 4.dp + bottomPadding),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(items, key = { it.video.contentId }) { item ->
                        val ownerAccent = HycoTheme.colors.ownerAccent
                        Column(modifier = Modifier.fillMaxWidth()) {
                            VideoItemCard(
                                video = item.video.copy(startTime = item.likedAt.ifBlank { item.video.startTime }),
                                onClick = { onPlayVideo(item.video.contentId, null) },
                                contextActions = listOf(
                                    VideoCardContextAction(
                                        id = "select_like_history",
                                        label = "選択していいね解除",
                                        onClick = { onEnterSelection(visibleKeys, item.video.contentId) },
                                    ),
                                    VideoCardContextAction(
                                        id = "unlike_video",
                                        label = "いいね！を解除",
                                        isDestructive = true,
                                        onClick = { unlikeTarget = item to sessionGeneration },
                                    ),
                                ),
                                isSelectionMode = isSelectionActive,
                                isSelected = item.video.contentId in effectiveSelected,
                                onToggleSelect = { onToggleSelect(item.video.contentId, visibleKeys) },
                            )
                            if (!item.thanksMessage.isNullOrBlank()) {
                                HycoSurface(
                                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    color = ownerAccent.copy(alpha = 0.08f),
                                    border = BorderStroke(0.5.dp, ownerAccent.copy(alpha = 0.25f)),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.Top,
                                    ) {
                                        HycoIcon(HycoIcons.Favorite, contentDescription = null, tint = ownerAccent, modifier = Modifier.size(14.dp).padding(top = 2.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Column {
                                            HycoText("投稿者のお礼メッセージ", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = ownerAccent)
                                            HycoText(item.thanksMessage, fontSize = 12.sp, color = HycoTheme.colors.onSurface, lineHeight = 16.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    pagingFooterItem(isLoadingMore = isLoadingMore, hasMore = hasMore, loadMoreError = loadMoreError, onLoadMore = onLoadMore)
                }
            }
        }
    }

    LibraryVerifiedBatchConfirmDialog(
        snapshot = pendingBatch,
        currentScope = if (isSelectionActive) LibrarySelectionScope.CLOUD_LIKE_HISTORY else selectionState.scope,
        currentDetailId = null,
        currentSessionGeneration = sessionGeneration,
        currentVisibleKeys = visibleKeys,
        currentEffectiveSelected = effectiveSelected,
        currentPayloadTargets = effectiveSelected.toList(),
        isBusy = selectionState.isBusy,
        title = "いいねを解除",
        buildMessage = { count, reconfirm -> "選択した ${count} 件のいいねを解除しますか？${formatReconfirmNotice(reconfirm, "解除する")}" },
        confirmText = "解除する",
        onSnapshotChange = { pendingBatch = it },
        onCancelConfirmToken = onCancelConfirmToken,
        onExecute = { ids, token -> if (token != null) onBatchUnlike(token, ids) },
    )

    HycoAnimatedOverlaySlot(targetState = unlikeTarget) { visible, targetPair, onDismissFinished ->
        val (target, capturedGen) = targetPair
        HycoAlertDialog(
            visible = visible,
            onDismissRequest = { unlikeTarget = null },
            title = "「いいね！」を解除",
            message = "「${target.video.title}」のいいね！を取り消しますか？",
            confirmText = "解除する",
            onConfirm = {
                val vid = target.video.contentId
                unlikeTarget = null
                onUnlikeVideo(vid, capturedGen)
            },
            dismissText = "キャンセル",
            isDestructive = true,
            onDismissFinished = onDismissFinished,
        )
    }
}
