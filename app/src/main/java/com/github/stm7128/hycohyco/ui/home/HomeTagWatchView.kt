package com.github.stm7128.hycohyco.ui.home

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.TagWatchSortOption
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.ui.common.EndlessScrollEffect
import com.github.stm7128.hycohyco.ui.common.video.VideoItemCard
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoFilterChip
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoProgressIndicator
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPullToRefreshBox
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton

/**
 * ホーム画面「タグ」タブ（タグウォッチ）表示ビュー。
 */
@Composable
fun HomeTagWatchView(
    state: HomeTagWatchUiState,
    onSelectTag: (String) -> Unit,
    onSelectSort: (TagWatchSortOption) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onAddTag: (String) -> Unit,
    onRemoveTag: (String) -> Unit,
    onMoveTag: (Int, Int) -> Unit,
    onClearFeedback: () -> Unit,
    onPlayVideo: (String) -> Unit,
    onOpenShort: (String, List<VideoSummary>) -> Unit,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = 0.dp,
) {
    val colors = HycoTheme.colors
    var isManageSheetVisible by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        if (state.watchedTags.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    HycoText(
                        text = "気になるタグを登録すると、新着や人気動画をここからすぐ見られます",
                        color = colors.onBackgroundVariant,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center,
                    )
                    HycoButton(
                        text = "タグを追加",
                        onClick = { isManageSheetVisible = true },
                    )
                }
            }
        } else {
            // 1段目: 登録タグ横スクロールチップ + 管理ボタン
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    state.watchedTags.forEach { tag ->
                        HycoFilterChip(
                            selected = tag == state.selectedTag,
                            onClick = { onSelectTag(tag) },
                            label = tag,
                        )
                    }
                }
                HycoTextButton(
                    text = "＋管理",
                    onClick = { isManageSheetVisible = true },
                )
            }

            // 2段目: 並び替えチップ + 更新ボタン
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TagWatchSortOption.entries.forEach { sort ->
                        HycoFilterChip(
                            selected = state.sortOption == sort,
                            onClick = { onSelectSort(sort) },
                            label = sort.shortLabel,
                        )
                    }
                }
                HomeRefreshButton(
                    isLoading = state.isLoading || state.isRefreshing,
                    onClick = onRefresh,
                )
            }

            HycoPullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = onRefresh,
                modifier = Modifier.fillMaxWidth().weight(1f),
            ) {
                when {
                    state.isLoading && state.videos.isEmpty() -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            HycoProgressIndicator(modifier = Modifier.size(36.dp))
                        }
                    }

                    state.errorMessage != null && state.videos.isEmpty() -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            item {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    HycoText(state.errorMessage, color = colors.error, fontSize = 13.sp)
                                    Spacer(modifier = Modifier.height(8.dp))
                                    HycoTextButton(text = "再試行", onClick = onRefresh)
                                }
                            }
                        }
                    }

                    state.videos.isEmpty() -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize().padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            item {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    HycoText("該当する動画がありません", color = colors.onBackgroundVariant, fontSize = 14.sp)
                                    Spacer(modifier = Modifier.height(8.dp))
                                    HycoTextButton(text = "更新する", onClick = onRefresh)
                                }
                            }
                        }
                    }

                    else -> {
                        val listState = rememberLazyListState()
                        LaunchedEffect(state.selectedTag, state.sortOption) {
                            listState.scrollToItem(0)
                        }
                        EndlessScrollEffect(
                            listState = listState,
                            hasMore = state.hasMore,
                            isLoadingMore = state.isLoadingMore,
                            loadMoreError = state.loadMoreError,
                            triggerKey = state.videos.size,
                            onLoadMore = onLoadMore,
                        )
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 8.dp,
                                bottom = 8.dp + bottomPadding,
                            ),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(state.videos, key = { it.contentId }) { video ->
                                VideoItemCard(
                                    video = video,
                                    onClick = {
                                        if (video.isShort) {
                                            onOpenShort(video.contentId, state.videos.filter { it.isShort })
                                        } else {
                                            onPlayVideo(video.contentId)
                                        }
                                    },
                                )
                            }
                            if (state.isLoadingMore) {
                                item(key = "tag_watch_loading_more") {
                                    Box(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        HycoProgressIndicator(modifier = Modifier.size(24.dp))
                                    }
                                }
                            }
                            if (state.loadMoreError != null) {
                                item(key = "tag_watch_load_more_error") {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        HycoText(state.loadMoreError, color = colors.error, fontSize = 12.sp)
                                        HycoTextButton(text = "再読み込み", onClick = onLoadMore)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    HomeTagWatchManageSheet(
        visible = isManageSheetVisible,
        watchedTags = state.watchedTags,
        feedbackMessage = state.feedbackMessage,
        onDismissRequest = { isManageSheetVisible = false },
        onAddTag = onAddTag,
        onRemoveTag = onRemoveTag,
        onMoveTag = onMoveTag,
        onClearFeedback = onClearFeedback,
    )
}
