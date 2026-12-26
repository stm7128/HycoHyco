package com.github.stm7128.hycohyco.ui.common

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember

/**
 * 末尾スクロール時に次ページを自動取得すべきか判定する純粋関数
 */
fun shouldAutoLoadMore(
    isNearBottom: Boolean,
    hasMore: Boolean,
    isLoadingMore: Boolean,
    loadMoreError: String? = null,
    enabled: Boolean = true,
): Boolean = enabled && isNearBottom && hasMore && !isLoadingMore && loadMoreError == null

/**
 * LazyColumn 末尾スクロールを検知して次ページを自動取得する共通エフェクト
 *
 * @param listState 監視対象の LazyListState
 * @param hasMore 次ページが存在するか
 * @param isLoadingMore 追加読み込み中か
 * @param loadMoreError 追加読み込みエラー（非 null の間は自動再要求を停止）
 * @param enabled 自動読み込み全体の有効フラグ
 * @param threshold 末尾から何件手前で読み込みを開始するか
 * @param loadWhenEmpty totalItemsCount == 0 の場合も読み込みを開始するか
 * @param triggerKey 件数・ページ変化など再評価の契機にする任意のキー
 * @param onLoadMore 追加読み込み実行コールバック
 */
@Composable
fun EndlessScrollEffect(
    listState: LazyListState,
    hasMore: Boolean,
    isLoadingMore: Boolean,
    loadMoreError: String? = null,
    enabled: Boolean = true,
    threshold: Int = 3,
    loadWhenEmpty: Boolean = false,
    triggerKey: Any? = Unit,
    onLoadMore: () -> Unit,
) {
    val shouldLoadMore by remember(listState, threshold, loadWhenEmpty) {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            if (total == 0) {
                loadWhenEmpty
            } else {
                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible >= total - threshold
            }
        }
    }
    LaunchedEffect(enabled, shouldLoadMore, hasMore, isLoadingMore, loadMoreError, triggerKey) {
        if (shouldAutoLoadMore(shouldLoadMore, hasMore, isLoadingMore, loadMoreError, enabled)) {
            onLoadMore()
        }
    }
}
