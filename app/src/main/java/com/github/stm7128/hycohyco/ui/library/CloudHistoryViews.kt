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
    onDeleteItem: (String) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier,
    loadMoreError: String? = null,
    bottomPadding: Dp = 0.dp
) {
    var showClearDialog by remember { mutableStateOf(false) }

    CloudHistoryStateScaffold(
        isEmpty = items.isEmpty(),
        isLoading = isLoading,
        errorMessage = errorMessage,
        emptyText = "アカウントの視聴履歴はありません",
        onRetry = onRefresh,
        modifier = modifier
    ) {
        val listState = rememberLazyListState()
        EndlessScrollEffect(listState = listState, hasMore = hasMore, isLoadingMore = isLoadingMore, loadMoreError = loadMoreError, onLoadMore = onLoadMore)

        Column(modifier = Modifier.fillMaxSize()) {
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
                    HycoIconButton(onClick = onRefresh) {
                        HycoIcon(HycoIcons.Refresh, contentDescription = "更新", tint = HycoTheme.colors.onBackgroundVariant, modifier = Modifier.size(18.dp))
                    }
                    HycoIconButton(onClick = { showClearDialog = true }) {
                        HycoIcon(HycoIcons.DeleteOutline, contentDescription = "全消去", tint = HycoTheme.colors.error, modifier = Modifier.size(18.dp))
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

                        VideoItemCard(
                            video = item.video.copy(startTime = item.viewedAt.ifBlank { item.video.startTime }),
                            onClick = { onPlayVideo(item.video.contentId, posMs) },
                            progressFraction = item.progressFraction.takeIf { it > 0f },
                            progressDurationText = progressText,
                            contextActions = listOf(
                                VideoCardContextAction(
                                    id = "delete_cloud_history",
                                    label = "クラウド視聴履歴から削除",
                                    isDestructive = true,
                                    onClick = { onDeleteItem(item.video.contentId) }
                                )
                            )
                        )
                    }
                    pagingFooterItem(isLoadingMore = isLoadingMore, hasMore = hasMore, loadMoreError = loadMoreError, onLoadMore = onLoadMore)
                }
            }
        }
    }

    HycoAlertDialog(
        visible = showClearDialog,
        onDismissRequest = { showClearDialog = false },
        title = "アカウント視聴履歴を全削除",
        message = "ニコニコアカウント上の視聴履歴をすべて削除しますか？この操作は元に戻せません。",
        confirmText = "すべて削除",
        onConfirm = {
            showClearDialog = false
            onClearAll()
        },
        dismissText = "キャンセル",
        isDestructive = true
    )
}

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
    onUnlikeVideo: (String) -> Unit,
    modifier: Modifier = Modifier,
    loadMoreError: String? = null,
    bottomPadding: Dp = 0.dp
) {
    var unlikeTarget by remember { mutableStateOf<CloudLikeHistoryItem?>(null) }

    CloudHistoryStateScaffold(
        isEmpty = items.isEmpty(),
        isLoading = isLoading,
        errorMessage = errorMessage,
        emptyText = "「いいね！」した動画はありません",
        onRetry = onRefresh,
        modifier = modifier
    ) {
        val listState = rememberLazyListState()
        EndlessScrollEffect(listState = listState, hasMore = hasMore, isLoadingMore = isLoadingMore, loadMoreError = loadMoreError, onLoadMore = onLoadMore)

        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                HycoText("いいね！履歴 (${items.size}件${if (hasMore) "+" else ""})", fontSize = 12.sp, color = HycoTheme.colors.onBackgroundVariant)
                HycoIconButton(onClick = onRefresh) {
                    HycoIcon(HycoIcons.Refresh, contentDescription = "更新", tint = HycoTheme.colors.onBackgroundVariant, modifier = Modifier.size(18.dp))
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
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(items, key = { it.video.contentId }) { item ->
                        val ownerAccent = HycoTheme.colors.ownerAccent
                        Column(modifier = Modifier.fillMaxWidth()) {
                            VideoItemCard(
                                video = item.video.copy(startTime = item.likedAt.ifBlank { item.video.startTime }),
                                onClick = { onPlayVideo(item.video.contentId, null) },
                                contextActions = listOf(
                                    VideoCardContextAction(
                                        id = "unlike_video",
                                        label = "いいね！を解除",
                                        isDestructive = true,
                                        onClick = { unlikeTarget = item }
                                    )
                                )
                            )
                            // お礼メッセージが存在する場合はカード直下に表示
                            if (!item.thanksMessage.isNullOrBlank()) {
                                HycoSurface(
                                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    color = ownerAccent.copy(alpha = 0.08f),
                                    border = BorderStroke(0.5.dp, ownerAccent.copy(alpha = 0.25f))
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.Top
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

    HycoAnimatedOverlaySlot(targetState = unlikeTarget) { visible, target, onDismissFinished ->
        HycoAlertDialog(
            visible = visible,
            onDismissRequest = { unlikeTarget = null },
            title = "「いいね！」を解除",
            message = "「${target.video.title}」のいいね！を取り消しますか？",
            confirmText = "解除する",
            onConfirm = {
                val vid = target.video.contentId
                unlikeTarget = null
                onUnlikeVideo(vid)
            },
            dismissText = "キャンセル",
            isDestructive = true,
            onDismissFinished = onDismissFinished
        )
    }
}
