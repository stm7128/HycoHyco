package com.github.stm7128.hycohyco.ui.user

import androidx.compose.runtime.Composable
import com.github.stm7128.hycohyco.domain.model.VideoSummary

/**
 * 投稿者詳細シート内のシリーズ／公開マイリストドリルダウン表示配線。
 */
@Composable
internal fun UserDetailDrillDownContent(
    state: UserDetailState,
    onCollectionVideoClick: (VideoSummary, List<VideoSummary>) -> Unit,
    onShareSeries: () -> Unit,
    onShareMylist: () -> Unit,
) {
    val detailState = state.detailState
    val selectedSeries = state.selectedSeries
    val selectedMylist = state.selectedMylist
    when {
        selectedSeries != null -> {
            val resolved = detailState.seriesMetadata?.series ?: selectedSeries
            UserItemDetailView(
                title = resolved.title,
                subtitle = "${resolved.itemsCount} 本の動画",
                videos = detailState.videos,
                isLoading = detailState.isLoading,
                onBack = { state.selectSeries(null) },
                onVideoItemClick = onCollectionVideoClick,
                onShareClick = onShareSeries,
                selectedSort = detailState.selectedSort,
                sortOptions = detailState.availableSortOrders,
                onSortSelected = { detailState.changeSort(it) },
                sortEnabled = !detailState.isLoading && !detailState.isSorting,
                errorMessage = detailState.errorMessage,
                onRetry = { detailState.retry() },
                excludedCount = detailState.excludedCount,
            )
        }

        selectedMylist != null -> {
            val mylistMeta = detailState.mylistMetadata
            val resolved = mylistMeta?.mylist ?: selectedMylist
            val allowShare = mylistMeta?.let { it.isPublicKnown && it.mylist.isPublic } ?: selectedMylist.isPublic
            UserItemDetailView(
                title = resolved.name,
                subtitle = "${resolved.itemsCount} 件の動画",
                videos = detailState.videos,
                isLoading = detailState.isLoading,
                onBack = { state.selectMylist(null) },
                onVideoItemClick = onCollectionVideoClick,
                onShareClick = onShareMylist.takeIf { allowShare },
                selectedSort = detailState.selectedSort,
                sortOptions = detailState.availableSortOrders,
                onSortSelected = { detailState.changeSort(it) },
                sortEnabled = !detailState.isLoading && !detailState.isSorting,
                errorMessage = detailState.errorMessage,
                onRetry = { detailState.retry() },
                excludedCount = detailState.excludedCount,
            )
        }
    }
}
