package com.github.stm7128.hycohyco.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoProgressIndicator
import org.koin.androidx.compose.koinViewModel

/**
 * ホーム画面（おすすめ / 人気動画ランキング / フォロー新着 / ショート）
 */
@Composable
fun HomeScreen(
    onPlayVideo: (String) -> Unit,
    modifier: Modifier = Modifier,
    onOpenShort: (String, List<VideoSummary>) -> Unit = { id, _ -> onPlayVideo(id) },
    onSearchTag: (String) -> Unit = {},
    contentPadding: PaddingValues = PaddingValues(0.dp),
    viewModel: HomeViewModel = koinViewModel(),
) {
    val tabsState by viewModel.tabsUiState.collectAsStateWithLifecycle()
    val isUserLoggedIn by viewModel.isUserLoggedIn.collectAsStateWithLifecycle()
    val selectedGenre by viewModel.selectedGenre.collectAsStateWithLifecycle()
    val selectedTerm by viewModel.selectedTerm.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isRankingRefreshing by viewModel.isRankingRefreshing.collectAsStateWithLifecycle()
    val recommendFeed by viewModel.recommendFeed.collectAsStateWithLifecycle()
    val isRecommendLoading by viewModel.isRecommendLoading.collectAsStateWithLifecycle()
    val recommendError by viewModel.recommendError.collectAsStateWithLifecycle()
    val followFeed by viewModel.followFeed.collectAsStateWithLifecycle()
    val isFollowLoading by viewModel.isFollowLoading.collectAsStateWithLifecycle()
    val followError by viewModel.followError.collectAsStateWithLifecycle()
    val shortsFeed by viewModel.shortsFeed.collectAsStateWithLifecycle()
    val isShortsLoading by viewModel.isShortsLoading.collectAsStateWithLifecycle()
    val shortsError by viewModel.shortsError.collectAsStateWithLifecycle()
    val tagWatchState by viewModel.tagWatchUiState.collectAsStateWithLifecycle()

    var inputVideoId by remember { mutableStateOf("") }
    var isDirectInputExpanded by remember { mutableStateOf(false) }
    val bottomPadding: Dp = contentPadding.calculateBottomPadding()

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(top = contentPadding.calculateTopPadding()),
    ) {
        if (!tabsState.isLayoutReady) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                HycoProgressIndicator()
            }
            return@Column
        }

        // 1. ホームモード切替（設定された順序・表示対象のみを表示、1件時はタブ列省略）
        HomeTabBar(
            tabsState = tabsState,
            onSelectMode = viewModel::selectHomeMode,
            onRetryLayout = viewModel::retryTabLayoutObservation,
        )

        when (tabsState.selectedMode) {
            HomeMode.RECOMMEND -> HomeRecommendFeedView(
                feed = recommendFeed,
                isUserLoggedIn = isUserLoggedIn,
                isLoading = isRecommendLoading,
                errorMessage = recommendError,
                onRefresh = viewModel::loadRecommendFeed,
                onPlayVideo = onPlayVideo,
                onOpenShort = onOpenShort,
                onTagClick = onSearchTag,
                bottomPadding = bottomPadding,
            )

            HomeMode.SHORTS -> HomeShortsFeedView(
                videos = shortsFeed,
                isLoading = isShortsLoading,
                errorMessage = shortsError,
                onRefresh = viewModel::loadShortsFeed,
                onOpenShort = onOpenShort,
                bottomPadding = bottomPadding,
            )

            HomeMode.FOLLOW -> HomeFollowFeedView(
                isUserLoggedIn = isUserLoggedIn,
                followFeed = followFeed,
                isLoading = isFollowLoading,
                errorMessage = followError,
                onRefresh = viewModel::loadFollowFeed,
                onPlayVideo = onPlayVideo,
                onOpenShort = onOpenShort,
                bottomPadding = bottomPadding,
            )

            HomeMode.RANKING -> HomeRankingContent(
                uiState = uiState,
                selectedGenre = selectedGenre,
                selectedTerm = selectedTerm,
                isRankingRefreshing = isRankingRefreshing,
                isDirectInputExpanded = isDirectInputExpanded,
                inputVideoId = inputVideoId,
                bottomPadding = bottomPadding,
                onToggleDirectInput = { isDirectInputExpanded = !isDirectInputExpanded },
                onInputVideoIdChange = { inputVideoId = it },
                onSelectGenre = viewModel::selectGenre,
                onSelectTerm = viewModel::selectTerm,
                onRefresh = viewModel::refresh,
                onPlayVideo = onPlayVideo,
            )

            HomeMode.TAG_WATCH -> HomeTagWatchView(
                state = tagWatchState,
                onSelectTag = viewModel::selectWatchTag,
                onSelectSort = viewModel::selectTagWatchSort,
                onRefresh = viewModel::refreshTagWatch,
                onLoadMore = viewModel::loadNextTagWatchPage,
                onAddTag = viewModel::addWatchedTag,
                onRemoveTag = viewModel::removeWatchedTag,
                onMoveTag = viewModel::moveWatchedTag,
                onClearFeedback = viewModel::clearTagWatchFeedback,
                onPlayVideo = onPlayVideo,
                onOpenShort = onOpenShort,
                bottomPadding = bottomPadding,
            )
        }
    }
}
