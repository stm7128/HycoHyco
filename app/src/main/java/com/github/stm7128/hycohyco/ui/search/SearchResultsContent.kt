package com.github.stm7128.hycohyco.ui.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.SearchHistoryItem
import com.github.stm7128.hycohyco.domain.model.SearchTarget
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoProgressIndicator
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPullToRefreshBox
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import com.github.stm7128.hycohyco.ui.common.video.VideoItemCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText

private const val VIDEO_LOAD_MORE_THRESHOLD = 3

/**
 * 検索画面のコンテンツ領域（初期履歴・ローディング・空/エラー・動画/ユーザー結果＆Pull-to-Refresh）
 */
@Composable
internal fun SearchResultsContent(
    uiState: SearchUiState,
    isRefreshing: Boolean,
    target: SearchTarget,
    searchHistory: List<SearchHistoryItem>,
    onSelectKeyword: (String) -> Unit,
    onClearAllHistory: () -> Unit,
    onSelectPopularTag: (String) -> Unit,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onPlayVideo: (String) -> Unit,
    onOpenShort: (String, List<VideoSummary>) -> Unit,
    onUserClick: (Long, String) -> Unit,
    modifier: Modifier = Modifier,
    bottomPadding: Dp = 0.dp
) {
    val results = uiState as? SearchUiState.Results
    val listError = results?.listError
    val canLoadMore = results?.hasMore == true && !isRefreshing && listError == null
    SearchResultsLayout(listError, onRefresh, onLoadMore, modifier) {
        when (uiState) {
            is SearchUiState.Idle -> {
                SearchHistorySection(
                    searchHistory = searchHistory,
                    onSelectKeyword = onSelectKeyword,
                    onClearAllHistory = onClearAllHistory,
                    onSelectPopularTag = onSelectPopularTag,
                    bottomPadding = bottomPadding,
                    modifier = Modifier.fillMaxSize()
                )
            }

            is SearchUiState.Loading -> {
                HycoProgressIndicator(modifier = Modifier.align(Alignment.Center))
            }

            is SearchUiState.Empty -> {
                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    HycoText(
                        text = if (target == SearchTarget.USER) {
                            "該当するユーザーが見つかりませんでした"
                        } else {
                            "該当する動画が見つかりませんでした"
                        },
                        style = HycoTheme.typography.bodyLarge,
                        color = HycoTheme.colors.onSurfaceVariant
                    )
                }
            }

            is SearchUiState.Error -> {
                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    HycoText(
                        text = uiState.message,
                        style = HycoTheme.typography.bodyMedium,
                        color = HycoTheme.colors.error
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    HycoTextButton(text = "再試行", onClick = onRetry)
                }
            }

            is SearchUiState.Success -> {
                val listState = rememberLazyListState()
                val shouldLoadMore by remember {
                    derivedStateOf {
                        val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                        val totalItems = listState.layoutInfo.totalItemsCount
                        totalItems > 0 && lastVisible >= totalItems - VIDEO_LOAD_MORE_THRESHOLD
                    }
                }
                LaunchedEffect(shouldLoadMore, uiState.videos.size) {
                    if (shouldLoadMore && canLoadMore && !uiState.isLoadingMore) {
                        onLoadMore()
                    }
                }

                HycoPullToRefreshBox(
                    isRefreshing = isRefreshing,
                    onRefresh = onRefresh,
                    modifier = Modifier.fillMaxSize()
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 8.dp,
                            bottom = 8.dp + bottomPadding
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(uiState.videos, key = { it.contentId }) { video ->
                            VideoItemCard(
                                video = video,
                                onClick = {
                                    if (target == SearchTarget.SHORTS || video.isShort) {
                                        onOpenShort(video.contentId, uiState.videos)
                                    } else {
                                        onPlayVideo(video.contentId)
                                    }
                                }
                            )
                        }

                        if (uiState.isLoadingMore) {
                            item {
                                Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                                    HycoProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                                }
                            }
                        } else if (canLoadMore) {
                            item {
                                Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                                    HycoTextButton(onClick = onLoadMore) {
                                        HycoText("さらに読み込む", fontSize = 13.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            is SearchUiState.UserSuccess -> {
                HycoPullToRefreshBox(
                    isRefreshing = isRefreshing,
                    onRefresh = onRefresh,
                    modifier = Modifier.fillMaxSize()
                ) {
                    UserSearchResultList(
                        users = uiState.users,
                        onUserClick = onUserClick,
                        bottomPadding = bottomPadding,
                        hasMore = canLoadMore,
                        isLoadingMore = uiState.isLoadingMore,
                        onLoadMore = onLoadMore,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

/** 一覧のスクロール位置を保ったまま、更新・追加取得の失敗と再試行を表示する。 */
@Composable
private fun SearchResultsLayout(
    error: SearchListError?,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Column(modifier = modifier) {
        if (error != null) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HycoText(
                    text = error.message,
                    modifier = Modifier.weight(1f),
                    style = HycoTheme.typography.bodyMedium,
                    color = HycoTheme.colors.error
                )
                HycoTextButton(
                    text = "再試行",
                    onClick = if (error == SearchListError.REFRESH) onRefresh else onLoadMore
                )
            }
        }
        Box(modifier = Modifier.weight(1f), content = content)
    }
}
