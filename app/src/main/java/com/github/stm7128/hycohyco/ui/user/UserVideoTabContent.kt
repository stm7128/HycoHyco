package com.github.stm7128.hycohyco.ui.user

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.VideoSortOrder
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.ui.common.video.VideoItemCard
import com.github.stm7128.hycohyco.ui.common.video.VideoSortBar
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoProgressIndicator
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSurface
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * ユーザー詳細の投稿動画・ショートタブ共通一覧表示。
 *
 * サーバー返却順をそのまま表示し、並び替えバー・初回/並び替え/追加失敗の個別表示と手動再試行、
 * 短尺リストや欠損行のみのページにも対応する末尾監視を提供する。
 */
@Composable
fun UserVideoTabContent(
    pagingState: UserVideoPagingState,
    isActiveTab: Boolean,
    emptyMessage: String = "投稿動画がありません",
    listState: LazyListState = rememberLazyListState(),
    manageScrollToTop: Boolean = true,
    onVideoItemClick: (VideoSummary, List<VideoSummary>) -> Unit,
) {
    val colors = HycoTheme.colors
    val videos = pagingState.videos

    if (manageScrollToTop) {
        LaunchedEffect(pagingState.scrollToTopTrigger) {
            if (pagingState.scrollToTopTrigger > 0) {
                listState.scrollToItem(0)
            }
        }
    }

    val shouldLoadMore = remember {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total == 0 || lastVisible >= total - 3
        }
    }

    LaunchedEffect(
        isActiveTab,
        shouldLoadMore.value,
        pagingState.currentPage,
        videos.size,
        pagingState.hasMore,
        pagingState.isLoadingInitial,
        pagingState.isLoadingMore,
        pagingState.isAutoLoadStoppedByAnomaly,
        pagingState.loadMoreErrorMessage,
        pagingState.pendingSort,
    ) {
        if (isActiveTab && shouldLoadMore.value && pagingState.canAutoLoadMore) {
            pagingState.loadMore(auto = true)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        VideoSortBar(
            selectedSort = pagingState.appliedSort,
            onSortSelected = { pagingState.selectSort(it) },
            sortOptions = VideoSortOrder.USER_VIDEO_SORT_ORDERS,
            totalCount = pagingState.totalCount ?: videos.size,
        )

        pagingState.pendingSort?.takeIf { videos.isNotEmpty() }?.let { pending ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HycoProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(8.dp))
                HycoText(
                    text = "「${pending.getLabel()}」を読み込み中...",
                    fontSize = 12.sp,
                    color = colors.onSurfaceVariant,
                )
            }
        }

        pagingState.sortErrorMessage?.let { message ->
            InlineRetryBanner(
                message = message,
                onRetry = { pagingState.retrySortChange() },
            )
        }

        when {
            pagingState.isLoadingInitial && videos.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    HycoProgressIndicator(modifier = Modifier.size(28.dp))
                }
            }

            pagingState.initialErrorMessage != null && videos.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        HycoText(
                            text = pagingState.initialErrorMessage ?: "読み込みに失敗しました",
                            color = colors.error,
                            fontSize = 14.sp,
                        )
                        HycoButton(onClick = { pagingState.retryInitial() }) {
                            HycoIcon(HycoIcons.Refresh, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            HycoText("再試行")
                        }
                    }
                }
            }

            videos.isEmpty() && !pagingState.hasMore && pagingState.loadMoreErrorMessage == null && !pagingState.isLoadingMore -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    HycoText(emptyMessage, color = colors.onSurfaceVariant)
                }
            }

            else -> {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(videos, key = { it.contentId }) { video ->
                        VideoItemCard(
                            video = video,
                            onClick = { onVideoItemClick(video, videos) },
                        )
                    }

                    if (pagingState.isLoadingMore) {
                        item(key = "loading_more_footer") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                HycoProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                            }
                        }
                    } else if (pagingState.loadMoreErrorMessage != null) {
                        item(key = "load_more_error_footer") {
                            InlineRetryBanner(
                                message = pagingState.loadMoreErrorMessage.orEmpty(),
                                retryLabel = if (pagingState.loadMoreRetryKind == LoadMoreRetryKind.RELOAD_FROM_START) "先頭から再取得" else "再試行",
                                onRetry = { pagingState.retryLoadMore() },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InlineRetryBanner(
    message: String,
    retryLabel: String = "再試行",
    onRetry: () -> Unit,
) {
    val colors = HycoTheme.colors
    HycoSurface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        color = colors.error.copy(alpha = 0.08f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            HycoText(
                text = message,
                fontSize = 12.sp,
                color = colors.error,
                modifier = Modifier.weight(1f),
            )
            HycoTextButton(text = retryLabel, onClick = onRetry)
        }
    }
}
