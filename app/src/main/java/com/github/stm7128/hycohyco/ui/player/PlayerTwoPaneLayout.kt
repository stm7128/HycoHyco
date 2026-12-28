package com.github.stm7128.hycohyco.ui.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.player.model.PlaybackState
import com.github.stm7128.hycohyco.player.model.currentPositionMs
import com.github.stm7128.hycohyco.player.model.isPlaying
import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.domain.model.CommentNgConfig
import com.github.stm7128.hycohyco.domain.model.VideoDetail
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.ui.common.video.VideoTagActions
import kotlinx.coroutines.flow.StateFlow

private const val MAX_TWO_PANE_VIDEO_HEIGHT_FRACTION = 0.75f
private const val TWO_PANE_VIDEO_ASPECT_RATIO = 16f / 9f

/**
 * 画面幅・向きに応じて2ペイン（横画面・タブレット）または1ペイン（縦画面）レイアウトを選択する
 */
@Composable
fun PlayerResponsiveLayout(
    isWideScreen: Boolean,
    renderSurface: @Composable () -> Unit,
    detail: VideoDetail,
    uiState: PlayerUiState,
    textColor: Color,
    secondaryColor: Color,
    onPlayVideo: (String) -> Unit,
    onSeekTo: (Long) -> Unit,
    onOpenAddToPlaylist: () -> Unit,
    onOpenCommentInput: () -> Unit,
    onShareVideo: () -> Unit,
    onOwnerClick: (Long, String) -> Unit,
    onMylistClick: (Long) -> Unit,
    onSeriesClick: (Long) -> Unit,
    onToggleLike: () -> Unit,
    onToggleFollow: () -> Unit,
    onBottomTabChange: (PlayerBottomTab) -> Unit,
    onUpdateDanmakuAlpha: (Float) -> Unit,
    onUpdateNgConfig: (CommentNgConfig) -> Unit,
    onAddNgUserId: (String) -> Unit,
    onAddNgWord: (String) -> Unit,
    onDeleteComment: (CommentItem) -> Unit,
    onToggleNicoru: (CommentItem) -> Unit,
    onUpdateDanmakuSettings: (com.github.stm7128.hycohyco.player.danmaku.DanmakuDisplaySettings) -> Unit,
    onLoadPastComments: (Long, String) -> Unit,
    onResetToLatestComments: () -> Unit,
    tagActions: VideoTagActions,
    onOpenContentTreeMore: (isParents: Boolean) -> Unit = {},
    onOpenQueueSheet: () -> Unit = {},
    playbackStateFlow: StateFlow<PlaybackState>? = null,
) {
    if (isWideScreen) {
        PlayerTwoPaneLayout(
            renderSurface = renderSurface,
            detail = detail,
            uiState = uiState,
            textColor = textColor,
            secondaryColor = secondaryColor,
            onPlayVideo = onPlayVideo,
            onSeekTo = onSeekTo,
            onOpenAddToPlaylist = onOpenAddToPlaylist,
            onOpenCommentInput = onOpenCommentInput,
            onShareVideo = onShareVideo,
            onOwnerClick = onOwnerClick,
            onMylistClick = onMylistClick,
            onSeriesClick = onSeriesClick,
            onToggleLike = onToggleLike,
            onToggleFollow = onToggleFollow,
            onBottomTabChange = onBottomTabChange,
            onUpdateDanmakuAlpha = onUpdateDanmakuAlpha,
            onUpdateDanmakuSettings = onUpdateDanmakuSettings,
            onUpdateNgConfig = onUpdateNgConfig,
            onAddNgUserId = onAddNgUserId,
            onAddNgWord = onAddNgWord,
            onDeleteComment = onDeleteComment,
            onToggleNicoru = onToggleNicoru,
            onLoadPastComments = onLoadPastComments,
            onResetToLatestComments = onResetToLatestComments,
            tagActions = tagActions,
            contentTree = uiState.contentTree,
            isContentTreeLoading = uiState.isContentTreeLoading,
            onOpenContentTreeMore = onOpenContentTreeMore,
            onOpenQueueSheet = onOpenQueueSheet,
            playbackStateFlow = playbackStateFlow,
        )
    } else {
        PlayerSinglePaneLayout(
            renderSurface = renderSurface,
            detail = detail,
            uiState = uiState,
            textColor = textColor,
            secondaryColor = secondaryColor,
            onPlayVideo = onPlayVideo,
            onSeekTo = onSeekTo,
            onOpenAddToPlaylist = onOpenAddToPlaylist,
            onOpenCommentInput = onOpenCommentInput,
            onShareVideo = onShareVideo,
            onOwnerClick = onOwnerClick,
            onMylistClick = onMylistClick,
            onSeriesClick = onSeriesClick,
            onToggleLike = onToggleLike,
            onToggleFollow = onToggleFollow,
            onBottomTabChange = onBottomTabChange,
            onUpdateDanmakuAlpha = onUpdateDanmakuAlpha,
            onUpdateDanmakuSettings = onUpdateDanmakuSettings,
            onUpdateNgConfig = onUpdateNgConfig,
            onAddNgUserId = onAddNgUserId,
            onAddNgWord = onAddNgWord,
            onDeleteComment = onDeleteComment,
            onToggleNicoru = onToggleNicoru,
            onLoadPastComments = onLoadPastComments,
            onResetToLatestComments = onResetToLatestComments,
            tagActions = tagActions,
            onOpenContentTreeMore = onOpenContentTreeMore,
            onOpenQueueSheet = onOpenQueueSheet,
            playbackStateFlow = playbackStateFlow,
        )
    }
}

/**
 * 横画面・タブレット・大画面端末向けの左右2ペイン展開プレイヤーレイアウト
 */
@Composable
fun PlayerTwoPaneLayout(
    renderSurface: @Composable () -> Unit,
    detail: VideoDetail,
    uiState: PlayerUiState,
    textColor: Color,
    secondaryColor: Color,
    onPlayVideo: (String) -> Unit,
    onSeekTo: (Long) -> Unit,
    onOpenAddToPlaylist: () -> Unit,
    onOpenCommentInput: () -> Unit,
    onShareVideo: () -> Unit,
    onOwnerClick: (Long, String) -> Unit,
    onToggleLike: () -> Unit,
    onToggleFollow: () -> Unit,
    onBottomTabChange: (PlayerBottomTab) -> Unit,
    onUpdateDanmakuAlpha: (Float) -> Unit,
    onUpdateNgConfig: (CommentNgConfig) -> Unit,
    onAddNgUserId: (String) -> Unit,
    onAddNgWord: (String) -> Unit,
    onDeleteComment: (CommentItem) -> Unit,
    onToggleNicoru: (CommentItem) -> Unit,
    modifier: Modifier = Modifier,
    onMylistClick: (Long) -> Unit = {},
    onSeriesClick: (Long) -> Unit = {},
    onUpdateDanmakuSettings: (com.github.stm7128.hycohyco.player.danmaku.DanmakuDisplaySettings) -> Unit = { onUpdateDanmakuAlpha(it.alpha) },
    onLoadPastComments: (Long, String) -> Unit = { _, _ -> },
    onResetToLatestComments: () -> Unit = {},
    tagActions: VideoTagActions = VideoTagActions(),
    contentTree: com.github.stm7128.hycohyco.domain.model.ContentTreeRelatives? = null,
    isContentTreeLoading: Boolean = false,
    onOpenContentTreeMore: (isParents: Boolean) -> Unit = {},
    onOpenQueueSheet: () -> Unit = {},
    playbackStateFlow: StateFlow<PlaybackState>? = null,
) {
    Row(
        modifier = modifier.fillMaxSize()
    ) {
        // 左ペインの上に映像を固定し、残りの高さで概要欄・シリーズをスクロールする。
        Column(
            modifier = Modifier
                .weight(0.55f)
                .fillMaxHeight()
                .padding(end = 8.dp)
        ) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val videoWidth = minOf(maxWidth, maxHeight * MAX_TWO_PANE_VIDEO_HEIGHT_FRACTION * TWO_PANE_VIDEO_ASPECT_RATIO)
                Box(Modifier.align(Alignment.TopCenter).width(videoWidth)) { renderSurface() }
            }

            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)
            ) {
                VideoInfoSection(
                    detail = detail,
                    textColor = textColor,
                    secondaryColor = secondaryColor,
                    isLiked = uiState.isLiked,
                    likeCount = uiState.likeCount,
                    isFollowed = uiState.isOwnerFollowed,
                    isFollowSubmitting = uiState.isFollowSubmitting,
                    isSelfOwner = uiState.isSelfOwner,
                    onToggleLike = onToggleLike,
                    onToggleFollow = onToggleFollow,
                    onPlayVideo = onPlayVideo,
                    onSeekTo = onSeekTo,
                    onOpenAddToPlaylist = onOpenAddToPlaylist,
                    onOpenCommentInput = onOpenCommentInput,
                    onShareVideo = onShareVideo,
                    onOwnerClick = onOwnerClick,
                    onMylistClick = onMylistClick,
                    onSeriesClick = onSeriesClick,
                    currentPositionMs = uiState.playbackState.currentPositionMs,
                    isOfflineMode = uiState.isOfflineMode,
                    tagEditState = uiState.tagEditState,
                    tagActions = tagActions,
                    contentTree = contentTree,
                    isContentTreeLoading = isContentTreeLoading,
                    onOpenContentTreeMore = onOpenContentTreeMore,
                    queueCount = uiState.playbackQueue.size,
                    onOpenQueueSheet = onOpenQueueSheet,
                )

                detail.series?.let { seriesNav ->
                    Spacer(modifier = Modifier.height(16.dp))
                    SeriesSection(
                        series = seriesNav,
                        onPlayVideo = onPlayVideo,
                        textColor = textColor,
                        secondaryColor = secondaryColor,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(1.dp))

        // 右ペイン: コメント一覧 / 関連動画フルハイト (45%幅)
        Column(
            modifier = Modifier
                .weight(0.45f)
                .fillMaxHeight()
                .padding(12.dp)
        ) {
            PlayerBottomTabs(
                selectedTab = uiState.selectedBottomTab,
                commentCount = uiState.comments.size,
                recommendCount = uiState.recommendVideos.size,
                onTabSelected = onBottomTabChange,
            )

            Spacer(modifier = Modifier.height(10.dp))

            when (uiState.selectedBottomTab) {
                PlayerBottomTab.COMMENTS -> {
                    CommentListSection(
                        comments = uiState.comments,
                        videoId = uiState.resolvedCurrentVideoId,
                        isLoading = uiState.isCommentLoading,
                        danmakuSettings = uiState.danmakuSettings,
                        ngConfig = uiState.ngConfig,
                        onSeekTo = onSeekTo,
                        onUpdateAlpha = onUpdateDanmakuAlpha,
                        onUpdateNgConfig = onUpdateNgConfig,
                        onUpdateDanmakuSettings = onUpdateDanmakuSettings,
                        textColor = textColor,
                        secondaryColor = secondaryColor,
                        currentPositionMs = uiState.playbackState.currentPositionMs,
                        isPlaying = uiState.playbackState.isPlaying,
                        playbackStateFlow = playbackStateFlow,
                        onAddNgUserId = onAddNgUserId,
                        onAddNgWord = onAddNgWord,
                        onDeleteComment = onDeleteComment,
                        onToggleNicoru = onToggleNicoru,
                        pastLogDateLabel = uiState.pastLogDateLabel,
                        onLoadPastComments = onLoadPastComments,
                        onResetToLatestComments = onResetToLatestComments,
                        maxHeight = null, highlightPeaks = rememberPlayerHighlightPeaks(uiState),
                        modifier = Modifier.fillMaxSize()
                    )
                }
                PlayerBottomTab.RECOMMENDS -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                    ) {
                        RecommendVideoSection(
                            recommendVideos = uiState.recommendVideos,
                            isLoading = uiState.isRecommendLoading,
                            onPlayVideo = onPlayVideo,
                            secondaryColor = secondaryColor,
                        )
                    }
                }
            }
        }
    }
}
