package com.github.stm7128.hycohyco.ui.user

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryRepository
import com.github.stm7128.hycohyco.domain.repository.InteractionRepository
import com.github.stm7128.hycohyco.ui.common.HycoShareUtils
import com.github.stm7128.hycohyco.ui.common.HycoUrlShareSheet
import com.github.stm7128.hycohyco.ui.common.openExternalWebLink
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAnimatedOverlaySlot
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoModalBottomSheet
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoExpressiveLoadingIndicator
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTabRow
import com.github.stm7128.hycohyco.ui.main.LocalCollectionQueuePlayHandler
import org.koin.compose.koinInject

private enum class UserDetailTab {
    VIDEOS,
    SHORTS,
    SERIES,
    MYLISTS,
    FOLLOWEES,
    FOLLOWERS
}

/**
 * 投稿者・ユーザー詳細情報ボトムシート（投稿動画・ショート・シリーズ・マイリスト・フォロー中・フォロワー）
 */
@Composable
fun UserDetailSheet(
    visible: Boolean,
    userId: Long,
    initialNickname: String = "",
    onDismissRequest: () -> Unit,
    onVideoClick: (String) -> Unit,
    onShortClick: (videoId: String, queue: List<VideoSummary>) -> Unit = { id, _ -> onVideoClick(id) },
    onCollectionVideoClick: ((VideoSummary, List<VideoSummary>) -> Unit)? = null,
    onFollowChanged: (userId: Long, isFollowed: Boolean) -> Unit = { _, _ -> },
    onDismissFinished: () -> Unit = {},
    cloudLibraryRepository: CloudLibraryRepository = koinInject(),
    interactionRepository: InteractionRepository = koinInject(),
    authRepository: AuthRepository = koinInject()
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val localCollectionPlay = LocalCollectionQueuePlayHandler.current

    var userStack by remember(userId) { mutableStateOf(listOf(userId)) }
    val currentUserId = userStack.lastOrNull() ?: userId

    val state = rememberUserDetailState(
        userId = currentUserId,
        repo = cloudLibraryRepository,
        interactionRepository = interactionRepository,
        authRepository = authRepository
    )
    SideEffect { state.onFollowChanged = onFollowChanged }
    var selectedTab by remember(currentUserId) { mutableIntStateOf(0) }
    var showMylistShareSheet by remember { mutableStateOf(false) }
    var showSeriesShareSheet by remember { mutableStateOf(false) }

    LaunchedEffect(selectedTab) {
        when (UserDetailTab.entries.getOrNull(selectedTab)) {
            UserDetailTab.FOLLOWEES -> state.ensureFolloweesLoaded()
            UserDetailTab.FOLLOWERS -> state.ensureFollowersLoaded()
            else -> Unit
        }
    }

    val openSelectedItem: (VideoSummary, List<VideoSummary>) -> Unit = { video, queue ->
        onDismissRequest()
        if (video.isShort) {
            onShortClick(video.contentId, queue.filter { it.isShort }.ifEmpty { listOf(video) })
        } else {
            onVideoClick(video.contentId)
        }
    }
    val openCollectionDetailItem: (VideoSummary, List<VideoSummary>) -> Unit = { video, queue ->
        onDismissRequest()
        val queuePlayer = onCollectionVideoClick ?: localCollectionPlay
        when {
            video.isShort -> onShortClick(video.contentId, queue.filter { it.isShort }.ifEmpty { listOf(video) })
            queuePlayer != null -> queuePlayer(video, queue)
            else -> onVideoClick(video.contentId)
        }
    }

    val canPopStack = userStack.size > 1
    val hasDrillDown = state.selectedSeries != null || state.selectedMylist != null

    HycoModalBottomSheet(
        visible = visible,
        onDismissRequest = onDismissRequest,
        onDismissFinished = onDismissFinished,
        allowPartialExpand = true
    ) {
        // シリーズ/マイリスト詳細、またはユーザー遷移スタックの戻る処理 (C-10: シート再帰破綻根絶)
        BackHandler(
            enabled = visible && !showMylistShareSheet && !showSeriesShareSheet &&
                (hasDrillDown || canPopStack)
        ) {
            if (state.selectedSeries != null) state.selectSeries(null)
            else if (state.selectedMylist != null) state.selectMylist(null)
            else if (canPopStack) userStack = userStack.dropLast(1)
        }

        Column(modifier = Modifier.fillMaxWidth()) {
            // ユーザープロフィールヘッダー
            UserHeaderSection(
                userId = currentUserId,
                profile = state.profile,
                fallbackName = if (currentUserId == userId) initialNickname else "",
                followeesCount = state.followees.size,
                followersCount = state.followers.size,
                isFollowed = state.isFollowed,
                isFollowSubmitting = state.isFollowSubmitting,
                isSelfUser = state.isSelfUser,
                isLoading = state.isLoading,
                followFeedbackMessage = state.followFeedbackMessage,
                onToggleFollow = { state.toggleFollow() },
                onDismissFollowFeedback = { state.dismissFollowFeedback() },
                onClose = {
                    if (canPopStack) {
                        userStack = userStack.dropLast(1)
                    } else {
                        onDismissRequest()
                    }
                },
                onPlayVideo = { videoId ->
                    onDismissRequest()
                    onVideoClick(videoId)
                },
                onFolloweesClick = {
                    state.selectedSeries = null
                    state.selectedMylist = null
                    selectedTab = UserDetailTab.FOLLOWEES.ordinal
                },
                onFollowersClick = {
                    state.selectedSeries = null
                    state.selectedMylist = null
                    selectedTab = UserDetailTab.FOLLOWERS.ordinal
                },
                onUserClick = { newId -> userStack = userStack + newId },
                onOpenUrl = { url -> openExternalWebLink(context, uriHandler, url) }
            )

            // ドリルダウン表示中でない場合のみタブバーを表示
            if (state.selectedSeries == null && state.selectedMylist == null) {
                val formatLoadedCount = { total: Number?, size: Int, more: Boolean ->
                    total?.toString() ?: if (state.isLoading && size == 0) "-" else "$size${if (more) "+" else ""}"
                }
                val tabs = listOf(
                    "動画 (${formatLoadedCount(state.videosTotalCount, state.videos.size, state.hasMoreVideos)})",
                    "ショート (${formatLoadedCount(state.shortsTotalCount, state.shorts.size, state.hasMoreShorts)})",
                    "シリーズ (${state.seriesList.size})",
                    "マイリスト (${state.mylists.size})",
                    "フォロー中 (${formatLoadedCount(state.profile?.followeeCount, state.followees.size, state.hasMoreFollowees)})",
                    "フォロワー (${formatLoadedCount(state.profile?.followerCount, state.followers.size, state.hasMoreFollowers)})",
                )
                HycoTabRow(
                    tabs = tabs,
                    selectedTabIndex = selectedTab,
                    onTabSelected = { selectedTab = it },
                    scrollable = true,
                    contour = true,
                    edgePadding = 16.dp,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            }

            // タブコンテンツまたはドリルダウン詳細ビュー
            Box(modifier = Modifier.fillMaxSize().weight(1f)) {
                if (state.isLoading) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        HycoExpressiveLoadingIndicator(modifier = Modifier.size(44.dp))
                    }
                } else if (state.selectedSeries != null) {
                    UserItemDetailView(
                        title = state.selectedSeries!!.title,
                        subtitle = "${state.selectedSeries!!.itemsCount} 本の動画",
                        videos = state.detailVideos,
                        isLoading = state.isDetailLoading,
                        onBack = { state.selectSeries(null) },
                        onVideoItemClick = openCollectionDetailItem,
                        onShareClick = { showSeriesShareSheet = true }
                    )
                } else if (state.selectedMylist != null) {
                    UserItemDetailView(
                        title = state.selectedMylist!!.name,
                        subtitle = "${state.selectedMylist!!.itemsCount} 件の動画",
                        videos = state.detailVideos,
                        isLoading = state.isDetailLoading,
                        onBack = { state.selectMylist(null) },
                        onVideoItemClick = openCollectionDetailItem,
                        onShareClick = { showMylistShareSheet = true }
                    )
                } else {
                    when (UserDetailTab.entries.getOrNull(selectedTab)) {
                        UserDetailTab.VIDEOS -> UserVideosTab(
                            videos = state.videos,
                            isLoadingMore = state.isLoadingMoreVideos,
                            hasMore = state.hasMoreVideos,
                            onLoadMore = { state.loadMoreVideos() },
                            onVideoItemClick = openSelectedItem,
                            totalCount = state.videosTotalCount
                        )
                        UserDetailTab.SHORTS -> UserVideosTab(
                            videos = state.shorts,
                            isLoadingMore = state.isLoadingMoreShorts,
                            hasMore = state.hasMoreShorts,
                            onLoadMore = { state.loadMoreShorts() },
                            emptyMessage = "ショート動画がありません",
                            onVideoItemClick = { video, sortedQueue ->
                                onDismissRequest()
                                onShortClick(video.contentId, sortedQueue)
                            },
                            totalCount = state.shortsTotalCount
                        )
                        UserDetailTab.SERIES -> UserSeriesTab(
                            seriesList = state.seriesList,
                            onSeriesClick = { state.selectSeries(it) }
                        )
                        UserDetailTab.MYLISTS -> UserMylistsTab(
                            mylists = state.mylists,
                            onMylistClick = { state.selectMylist(it) }
                        )
                        UserDetailTab.FOLLOWEES -> UserFolloweesTab(
                            followees = state.followees,
                            isLoadingMore = state.isLoadingMoreFollowees,
                            hasMore = state.hasMoreFollowees,
                            onLoadMore = { state.loadMoreFollowees() },
                            onUserClick = { newId -> userStack = userStack + newId }
                        )
                        UserDetailTab.FOLLOWERS -> UserFollowersTab(
                            followers = state.followers,
                            isLoadingMore = state.isLoadingMoreFollowers,
                            hasMore = state.hasMoreFollowers,
                            onLoadMore = { state.loadMoreFollowers() },
                            onUserClick = { newId -> userStack = userStack + newId }
                        )
                        null -> Unit
                    }
                }
            }
        }
    }

    HycoAnimatedOverlaySlot(
        targetState = if (showMylistShareSheet) state.selectedMylist else null
    ) { shareVisible, mylist, onShareDismissFinished ->
        HycoUrlShareSheet(
            visible = shareVisible,
            headerTitle = "マイリストを共有",
            title = mylist.name,
            url = HycoShareUtils.mylistUrl(mylist.id),
            rawId = mylist.id.toString(),
            idLabel = "マイリストID",
            onDismissRequest = { showMylistShareSheet = false },
            onDismissFinished = onShareDismissFinished
        )
    }

    HycoAnimatedOverlaySlot(
        targetState = if (showSeriesShareSheet) state.selectedSeries else null
    ) { shareVisible, series, onShareDismissFinished ->
        HycoUrlShareSheet(
            visible = shareVisible,
            headerTitle = "シリーズを共有",
            title = series.title,
            url = HycoShareUtils.seriesUrl(series.id),
            rawId = series.id.toString(),
            idLabel = "シリーズID",
            onDismissRequest = { showSeriesShareSheet = false },
            onDismissFinished = onShareDismissFinished
        )
    }
}
