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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.VideoSortOrder
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.model.applySort
import com.github.stm7128.hycohyco.ui.common.video.VideoCardContextAction
import com.github.stm7128.hycohyco.ui.common.video.VideoItemCard
import com.github.stm7128.hycohyco.ui.common.video.VideoSortBar
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoProgressIndicator
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPullToRefreshBox
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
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
    onDeleteVideo: ((String) -> Unit)? = null,
    onRefresh: () -> Unit = {},
    onBatchDownload: (() -> Unit)? = null,
    errorMessage: String? = null,
    bottomPadding: Dp = 0.dp,
) {
    val colors = HycoTheme.colors

    if (isLoading && videos.isEmpty()) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            HycoProgressIndicator(modifier = Modifier.size(36.dp))
        }
        return
    }

    if (videos.isEmpty() && errorMessage != null) {
        CloudEmptyErrorState(
            errorMessage = errorMessage,
            isRefreshing = isLoading,
            onRetry = onRefresh,
            modifier = modifier
        )
        return
    }

    if (videos.isEmpty()) {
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
        return
    }

    var selectedSort by remember { mutableStateOf(VideoSortOrder.ADDED_AT_DESC) }
    val sortedVideos = remember(videos, selectedSort) {
        videos.applySort(selectedSort)
    }

    Column(modifier = modifier.fillMaxSize()) {
        if (errorMessage != null) {
            CloudInlineErrorBanner(errorMessage = errorMessage, onRetry = onRefresh)
        }
        if (onBatchDownload != null) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.End) {
                BatchDownloadButton(onBatchDownload, enabled = !isLoading)
            }
        }
        VideoSortBar(
            selectedSort = selectedSort,
            onSortSelected = { selectedSort = it },
            sortOptions = VideoSortOrder.MYLIST_SORT_ORDERS,
            totalCount = videos.size,
            isWatchLater = true,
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
                items(sortedVideos, key = { "${it.contentId}_${it.cloudItemId ?: 0L}" }) { video ->
                    VideoItemCard(
                        video = video,
                        onClick = {
                            if (onVideoClickWithQueue != null) {
                                onVideoClickWithQueue(video, sortedVideos)
                            } else {
                                onVideoClick(video.contentId)
                            }
                        },
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        hideWatchLaterAction = true,
                        contextActions = onDeleteVideo?.let { onDelete ->
                            listOf(
                                VideoCardContextAction(
                                    id = "delete_watch_later",
                                    label = "「あとで見る」から削除",
                                    isDestructive = true,
                                    onClick = { onDelete(video.cloudItemId?.toString() ?: video.contentId) },
                                )
                            )
                        } ?: emptyList(),
                    )
                }
            }
        }
    }
}
