package com.github.stm7128.hycohyco.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoProgressIndicator
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoPullToRefreshBox
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText

/**
 * クラウド履歴各ビュー共通の状態表示スキャフォールド (ローディング / エラー / 空状態 / コンテンツ)
 */
@Composable
internal fun CloudHistoryStateScaffold(
    isEmpty: Boolean,
    isLoading: Boolean,
    errorMessage: String?,
    emptyText: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    when {
        isLoading && isEmpty -> Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            HycoProgressIndicator(modifier = Modifier.size(34.dp))
        }
        errorMessage != null && isEmpty -> HycoPullToRefreshBox(
            isRefreshing = isLoading,
            onRefresh = onRetry,
            modifier = modifier.fillMaxSize()
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                item {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                        HycoText(errorMessage, color = HycoTheme.colors.error, fontSize = 13.sp)
                        Spacer(modifier = Modifier.height(8.dp))
                        HycoTextButton(text = "再試行", onClick = onRetry)
                    }
                }
            }
        }
        isEmpty -> HycoPullToRefreshBox(
            isRefreshing = isLoading,
            onRefresh = onRetry,
            modifier = modifier.fillMaxSize()
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                item {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                        HycoText(emptyText, color = HycoTheme.colors.onBackgroundVariant, fontSize = 14.sp)
                        Spacer(modifier = Modifier.height(8.dp))
                        HycoTextButton(text = "更新", onClick = onRetry)
                    }
                }
            }
        }
        else -> content()
    }
}

/**
 * LazyColumn 末尾スクロールを検知して次ページを自動取得する共通エフェクト
 */
internal fun shouldAutoLoadMore(
    isNearBottom: Boolean,
    hasMore: Boolean,
    isLoadingMore: Boolean,
    loadMoreError: String?,
    enabled: Boolean = true,
): Boolean = enabled && isNearBottom && hasMore && !isLoadingMore && loadMoreError == null

@Composable
internal fun EndlessScrollEffect(
    listState: LazyListState,
    hasMore: Boolean,
    isLoadingMore: Boolean,
    loadMoreError: String? = null,
    enabled: Boolean = true,
    onLoadMore: () -> Unit,
) {
    val shouldLoadMore by remember {
        derivedStateOf {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            val total = listState.layoutInfo.totalItemsCount
            total > 0 && lastVisible >= total - 3
        }
    }
    LaunchedEffect(enabled, shouldLoadMore, hasMore, isLoadingMore, loadMoreError) {
        if (shouldAutoLoadMore(shouldLoadMore, hasMore, isLoadingMore, loadMoreError, enabled)) onLoadMore()
    }
}

/**
 * リスト末尾の追加読み込みインジケータ／エラー再試行／「さらに読み込む」ボタンアイテム
 */
internal fun LazyListScope.pagingFooterItem(
    isLoadingMore: Boolean,
    hasMore: Boolean,
    loadMoreError: String? = null,
    onLoadMore: () -> Unit
) {
    if (isLoadingMore) {
        item(key = "_paging_loading_") {
            Box(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
                HycoProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.5.dp)
            }
        }
    } else if (loadMoreError != null) {
        item(key = "_paging_error_") {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                HycoText(loadMoreError, color = HycoTheme.colors.error, fontSize = 12.sp)
                Spacer(modifier = Modifier.height(4.dp))
                HycoTextButton(text = "再試行", onClick = onLoadMore)
            }
        }
    } else if (hasMore) {
        item(key = "_paging_more_") {
            Box(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                HycoTextButton(onClick = onLoadMore) { HycoText("さらに読み込む", fontSize = 13.sp) }
            }
        }
    }
}

/**
 * 公式リストが空のときの取得エラー＋再試行表示
 */
@Composable
internal fun CloudEmptyErrorState(
    errorMessage: String,
    isRefreshing: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    HycoPullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRetry,
        modifier = modifier.fillMaxSize()
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            item {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(24.dp)
                ) {
                    HycoText(errorMessage, color = HycoTheme.colors.error, fontSize = 13.sp)
                    Spacer(modifier = Modifier.height(10.dp))
                    HycoButton(text = "再試行", onClick = onRetry)
                }
            }
        }
    }
}

/**
 * 既存表示を保ったまま更新失敗を知らせるインラインバナー
 */
@Composable
internal fun CloudInlineErrorBanner(
    errorMessage: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HycoText(
            text = errorMessage,
            color = HycoTheme.colors.error,
            fontSize = 12.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        HycoTextButton(text = "再試行", onClick = onRetry)
    }
}
