package com.github.stm7128.hycohyco.ui.user

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.ui.common.openExternalWebLink
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoExpressiveLoadingIndicator
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoModalBottomSheet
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
    authRepository: AuthRepository = koinInject(),
    accountSessionTracker: AccountSessionTracker = koinInject(),
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val localCollectionPlay = LocalCollectionQueuePlayHandler.current

    var userStack by remember(userId) { mutableStateOf(listOf(userId)) }
    val currentUserId = userStack.lastOrNull() ?: userId
    val sessionGeneration by accountSessionTracker.state.collectAsStateWithLifecycle()

    val state = rememberUserDetailState(
        userId = currentUserId,
        repo = cloudLibraryRepository,
        interactionRepository = interactionRepository,
        authRepository = authRepository,
        accountSessionTracker = accountSessionTracker,
        visible = visible,
    )
    SideEffect { state.onFollowChanged = onFollowChanged }
    var selectedTab by remember(currentUserId, sessionGeneration.generation) { mutableIntStateOf(0) }
    val listKey = if (visible) "${currentUserId}_${sessionGeneration.generation}" else "closed"
    val videoListState = remember(listKey) { LazyListState() }
    val shortListState = remember(listKey) { LazyListState() }
    var consumedVideoScrollTrigger by remember(listKey) { mutableIntStateOf(0) }
    var consumedShortScrollTrigger by remember(listKey) { mutableIntStateOf(0) }
    var showMylistShareSheet by remember { mutableStateOf(false) }
    var showSeriesShareSheet by remember { mutableStateOf(false) }

    LaunchedEffect(visible, currentUserId, sessionGeneration.generation) {
        if (!visible) {
            showMylistShareSheet = false
            showSeriesShareSheet = false
        } else {
            showMylistShareSheet = false
            showSeriesShareSheet = false
        }
    }

    LaunchedEffect(selectedTab, visible, currentUserId, sessionGeneration.generation) {
        if (!visible) return@LaunchedEffect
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
        BackHandler(
            enabled = visible && !showMylistShareSheet && !showSeriesShareSheet &&
                (hasDrillDown || canPopStack)
        ) {
            if (state.selectedSeries != null) state.selectSeries(null)
            else if (state.selectedMylist != null) state.selectMylist(null)
            else if (canPopStack) {
                state.clearDrillDown()
                userStack = userStack.dropLast(1)
            }
        }

        Column(modifier = Modifier.fillMaxWidth()) {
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
                        state.clearDrillDown()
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
                    state.clearDrillDown()
                    selectedTab = UserDetailTab.FOLLOWEES.ordinal
                },
                onFollowersClick = {
                    state.clearDrillDown()
                    selectedTab = UserDetailTab.FOLLOWERS.ordinal
                },
                onUserClick = { newId ->
                    state.clearDrillDown()
                    userStack = userStack + newId
                },
                onOpenUrl = { url -> openExternalWebLink(context, uriHandler, url) }
            )

            if (!hasDrillDown) {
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

            val activeTab = UserDetailTab.entries.getOrNull(selectedTab)
            LaunchedEffect(visible, activeTab, state.videoPaging.scrollToTopTrigger) {
                if (visible && activeTab == UserDetailTab.VIDEOS && state.videoPaging.scrollToTopTrigger > consumedVideoScrollTrigger) {
                    consumedVideoScrollTrigger = state.videoPaging.scrollToTopTrigger
                    videoListState.scrollToItem(0)
                }
            }
            LaunchedEffect(visible, activeTab, state.shortPaging.scrollToTopTrigger) {
                if (visible && activeTab == UserDetailTab.SHORTS && state.shortPaging.scrollToTopTrigger > consumedShortScrollTrigger) {
                    consumedShortScrollTrigger = state.shortPaging.scrollToTopTrigger
                    shortListState.scrollToItem(0)
                }
            }
            Box(modifier = Modifier.fillMaxSize().weight(1f)) {
                if (hasDrillDown) {
                    UserDetailDrillDownContent(
                        state = state,
                        onCollectionVideoClick = openCollectionDetailItem,
                        onShareSeries = { showSeriesShareSheet = true },
                        onShareMylist = { showMylistShareSheet = true },
                    )
                } else {
                    when (activeTab) {
                        UserDetailTab.VIDEOS -> UserVideoTabContent(
                            pagingState = state.videoPaging,
                            isActiveTab = visible && activeTab == UserDetailTab.VIDEOS,
                            listState = videoListState,
                            manageScrollToTop = false,
                            onVideoItemClick = openSelectedItem,
                        )
                        UserDetailTab.SHORTS -> UserVideoTabContent(
                            pagingState = state.shortPaging,
                            isActiveTab = visible && activeTab == UserDetailTab.SHORTS,
                            emptyMessage = "ショート動画がありません",
                            listState = shortListState,
                            manageScrollToTop = false,
                            onVideoItemClick = openSelectedItem,
                        )
                        UserDetailTab.SERIES -> if (state.isLoading) {
                            CenteredLoader()
                        } else {
                            UserSeriesTab(seriesList = state.seriesList, onSeriesClick = { state.selectSeries(it) })
                        }
                        UserDetailTab.MYLISTS -> if (state.isLoading) {
                            CenteredLoader()
                        } else {
                            UserMylistsTab(mylists = state.mylists, onMylistClick = { state.selectMylist(it) })
                        }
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

    UserDetailShareSheets(
        showMylistShareSheet = showMylistShareSheet,
        selectedMylist = state.selectedMylist,
        onDismissMylistShare = { showMylistShareSheet = false },
        showSeriesShareSheet = showSeriesShareSheet,
        selectedSeries = state.selectedSeries,
        onDismissSeriesShare = { showSeriesShareSheet = false },
    )
}

@Composable
private fun CenteredLoader() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        HycoExpressiveLoadingIndicator(modifier = Modifier.size(44.dp))
    }
}
