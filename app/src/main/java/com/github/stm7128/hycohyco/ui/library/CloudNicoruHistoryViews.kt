package com.github.stm7128.hycohyco.ui.library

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
import com.github.stm7128.hycohyco.domain.model.NicoruHistoryItem
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAlertDialog
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAnimatedOverlaySlot
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPullToRefreshBox
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSwitch
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * ニコられた / ニコった 履歴統合ビュー
 */
@Composable
fun CloudNicoruHistoryView(
    isPassive: Boolean,
    items: List<NicoruHistoryItem>,
    isLoading: Boolean,
    isLoadingMore: Boolean,
    hasMore: Boolean,
    errorMessage: String?,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onPlayVideoAtPosition: (String, Long?) -> Unit,
    modifier: Modifier = Modifier,
    loadMoreError: String? = null,
    totalReceiveCount: Int? = null,
    byVideoOwner: Boolean = false,
    onToggleByVideoOwner: (Boolean) -> Unit = {},
    onDeleteNicoruSend: (String) -> Unit = {},
    bottomPadding: Dp = 0.dp
) {
    var deleteTarget by remember { mutableStateOf<NicoruHistoryItem?>(null) }

    Column(modifier = modifier.fillMaxSize()) {
        if (isPassive) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HycoIcon(HycoIcons.SentimentSatisfiedAlt, contentDescription = null, tint = HycoTheme.colors.nicoruAccent, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    HycoText(
                        text = if (totalReceiveCount != null) "合計 ${totalReceiveCount}回" else "ニコられた履歴",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = HycoTheme.colors.onBackground
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    HycoText("投稿者のみ", fontSize = 12.sp, color = HycoTheme.colors.onBackgroundVariant)
                    Spacer(modifier = Modifier.width(6.dp))
                    HycoSwitch(checked = byVideoOwner, onCheckedChange = onToggleByVideoOwner)
                    HycoIconButton(onClick = onRefresh) {
                        HycoIcon(HycoIcons.Refresh, contentDescription = "更新", tint = HycoTheme.colors.onBackgroundVariant, modifier = Modifier.size(18.dp))
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                HycoText("ニコった履歴 (${items.size}件${if (hasMore) "+" else ""})", fontSize = 12.sp, color = HycoTheme.colors.onBackgroundVariant)
                HycoIconButton(onClick = onRefresh) {
                    HycoIcon(HycoIcons.Refresh, contentDescription = "更新", tint = HycoTheme.colors.onBackgroundVariant, modifier = Modifier.size(18.dp))
                }
            }
        }

        CloudHistoryStateScaffold(
            isEmpty = items.isEmpty(),
            isLoading = isLoading,
            errorMessage = errorMessage,
            emptyText = if (isPassive) "ニコられた履歴がありません" else "ニコった履歴がありません",
            onRetry = onRefresh,
            modifier = Modifier.weight(1f)
        ) {
            val listState = rememberLazyListState()
            EndlessScrollEffect(
                listState = listState,
                hasMore = hasMore,
                isLoadingMore = isLoadingMore,
                loadMoreError = loadMoreError,
                onLoadMore = onLoadMore
            )

            HycoPullToRefreshBox(
                isRefreshing = isLoading,
                onRefresh = onRefresh,
                modifier = Modifier.fillMaxSize()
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
                    items(items, key = { it.id }) { item ->
                        NicoruHistoryCard(
                            item = item,
                            isPassive = isPassive,
                            onPlayVideo = { onPlayVideoAtPosition(item.video.contentId, null) },
                            onPlayAtCommentTime = {
                                onPlayVideoAtPosition(item.video.contentId, item.commentVposMs.coerceAtLeast(1L))
                            },
                            onDeleteClick = if (!isPassive) ({ deleteTarget = item }) else null
                        )
                    }
                    pagingFooterItem(
                        isLoadingMore = isLoadingMore,
                        hasMore = hasMore,
                        loadMoreError = loadMoreError,
                        onLoadMore = onLoadMore
                    )
                }
            }
        }
    }

    HycoAnimatedOverlaySlot(targetState = deleteTarget) { visible, target, onDismissFinished ->
        HycoAlertDialog(
            visible = visible,
            onDismissRequest = { deleteTarget = null },
            title = "ニコるを取り消す",
            message = "コメント「${target.commentBody}」へのニコるを解除し、履歴から削除しますか？",
            confirmText = "削除する",
            onConfirm = {
                val id = target.id
                deleteTarget = null
                onDeleteNicoruSend(id)
            },
            dismissText = "キャンセル",
            isDestructive = true,
            onDismissFinished = onDismissFinished
        )
    }
}
