package com.github.stm7128.hycohyco.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.domain.model.CommentNgConfig
import com.github.stm7128.hycohyco.player.danmaku.DanmakuDisplaySettings
import com.github.stm7128.hycohyco.player.model.PlaybackState
import com.github.stm7128.hycohyco.player.model.currentPositionMs
import com.github.stm7128.hycohyco.player.model.isPlaying
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoHorizontalDivider
import com.github.stm7128.hycohyco.ui.common.video.VideoTagActions
import kotlinx.coroutines.flow.StateFlow

private val SIDE_PANEL_BG = Color(0xFF141414)
private val MUTED_TEXT = Color(0xFFA6A6A6)

/**
 * 全画面再生時に右側から展開されるサイドパネル（概要・コメント一覧・関連動画）
 */
@Composable
fun FullscreenSidePanel(
    uiState: PlayerUiState,
    onClosePanel: () -> Unit,
    onPlayVideo: (String) -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleLike: () -> Unit,
    onOpenCommentInput: () -> Unit,
    onUpdateDanmakuAlpha: (Float) -> Unit,
    onUpdateDanmakuSettings: (DanmakuDisplaySettings) -> Unit,
    onUpdateNgConfig: (CommentNgConfig) -> Unit,
    onAddNgUserId: (String) -> Unit,
    onAddNgWord: (String) -> Unit,
    onDeleteComment: (CommentItem) -> Unit,
    onToggleNicoru: (CommentItem) -> Unit,
    onLoadPastComments: (Long, String) -> Unit,
    onResetToLatestComments: () -> Unit,
    modifier: Modifier = Modifier,
    activeTab: FullscreenSidePanelTab = FullscreenSidePanelTab.RECOMMENDS,
    onSelectTab: (FullscreenSidePanelTab) -> Unit = {},
    onToggleFollow: () -> Unit = {},
    onOpenAddToPlaylist: () -> Unit = {},
    onShareVideo: () -> Unit = {},
    onOwnerClick: (Long, String) -> Unit = { _, _ -> },
    onMylistClick: (Long) -> Unit = {},
    onSeriesClick: (Long) -> Unit = {},
    tagActions: VideoTagActions = VideoTagActions(),
    onOpenContentTreeMore: (isParents: Boolean) -> Unit = {},
    onOpenQueueSheet: () -> Unit = {},
    playbackStateFlow: StateFlow<PlaybackState>? = null,
) {
    val safeEndInsets = WindowInsets.navigationBars.union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.End + WindowInsetsSides.Vertical)
    val overviewScrollState = rememberScrollState()
    LaunchedEffect(uiState.videoDetail?.id) {
        overviewScrollState.scrollTo(0)
    }

    Row(
        modifier = modifier
            .fillMaxHeight()
            .background(SIDE_PANEL_BG)
            .windowInsetsPadding(safeEndInsets)
    ) {
        Box(
            modifier = Modifier
                .width(1.dp)
                .fillMaxHeight()
                .background(Color.White.copy(alpha = 0.1f))
        )

        Column(modifier = Modifier.fillMaxSize()) {
            SidePanelHeader(
                activeTab = activeTab,
                recommendCount = uiState.recommendVideos.size,
                commentCount = uiState.comments.size,
                isLiked = uiState.isLiked,
                onSelectTab = onSelectTab,
                onToggleLike = onToggleLike,
                onOpenCommentInput = onOpenCommentInput,
                onClosePanel = onClosePanel,
            )

            HycoHorizontalDivider(color = Color.White.copy(alpha = 0.08f))

            when (activeTab) {
                FullscreenSidePanelTab.OVERVIEW -> {
                    val detail = uiState.videoDetail
                    if (detail != null) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(overviewScrollState)
                                .padding(12.dp)
                        ) {
                            VideoInfoSection(
                                detail = detail,
                                textColor = Color.White,
                                secondaryColor = MUTED_TEXT,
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
                                contentTree = uiState.contentTree,
                                isContentTreeLoading = uiState.isContentTreeLoading,
                                onOpenContentTreeMore = onOpenContentTreeMore,
                                queueCount = uiState.playbackQueue.size,
                                onOpenQueueSheet = onOpenQueueSheet,
                            )
                            detail.series?.let { seriesNav ->
                                Spacer(modifier = Modifier.height(14.dp))
                                SeriesSection(
                                    series = seriesNav,
                                    onPlayVideo = onPlayVideo,
                                    textColor = Color.White,
                                    secondaryColor = MUTED_TEXT,
                                )
                            }
                        }
                    }
                }

                FullscreenSidePanelTab.RECOMMENDS -> {
                    SidePanelRecommendList(
                        videos = uiState.recommendVideos,
                        isLoading = uiState.isRecommendLoading,
                        onPlayVideo = onPlayVideo,
                        modifier = Modifier.weight(1f)
                    )
                }

                FullscreenSidePanelTab.COMMENTS -> {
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
                        textColor = Color.White,
                        secondaryColor = MUTED_TEXT,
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
                        highlightPeaks = rememberPlayerHighlightPeaks(uiState),
                        maxHeight = null,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(8.dp)
                    )
                }
            }
        }
    }
}
