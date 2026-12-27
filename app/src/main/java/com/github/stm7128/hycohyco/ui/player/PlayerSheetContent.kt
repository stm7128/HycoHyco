package com.github.stm7128.hycohyco.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.ExoPlayer
import com.github.stm7128.hycohyco.domain.model.CommentNgConfig
import com.github.stm7128.hycohyco.domain.model.DownloadType
import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.player.model.PlaybackState
import com.github.stm7128.hycohyco.ui.LocalIsInPipMode
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.common.video.VideoTagActions
import kotlinx.coroutines.flow.StateFlow

/**
 * 展開時のプレイヤー画面全体コンテンツ
 */
@Composable
fun PlayerSheetContent(
    exoPlayer: ExoPlayer,
    uiState: PlayerUiState,
    onToggleControls: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onMinimize: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    onRetry: () -> Unit = {},
    onToggleDanmaku: () -> Unit = {},
    onUpdateDanmakuAlpha: (Float) -> Unit = {},
    onUpdateDanmakuSettings: (com.github.stm7128.hycohyco.player.danmaku.DanmakuDisplaySettings) -> Unit = { onUpdateDanmakuAlpha(it.alpha) },
    onUpdateNgConfig: (CommentNgConfig) -> Unit = {},
    onSeekBy: (Long) -> Unit = {},
    onSpeedChange: (Float) -> Unit = {},
    onEnterPip: () -> Unit = {},
    isFullscreen: Boolean = false,
    hasActiveOverlay: Boolean = false,
    onToggleFullscreen: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onCloseSettings: () -> Unit = {},
    onSpeedSelected: (Float) -> Unit = {},
    onRepeatToggle: (Boolean) -> Unit = {},
    onQualitySelected: (String) -> Unit = {},
    onPlayVideo: (String) -> Unit = {},
    onOpenShort: (String, List<VideoSummary>) -> Unit = { id, _ -> onPlayVideo(id) },
    onAddNgUserId: (String) -> Unit = {},
    onAddNgWord: (String) -> Unit = {},
    onOpenAddToPlaylist: () -> Unit = {},
    onCloseAddToPlaylist: () -> Unit = {},
    onAddToPlaylist: (String) -> Unit = {},
    onCreateAndAddToPlaylist: (String) -> Unit = {},
    onGestureModeSelected: (PlayerGestureMode) -> Unit = {},
    onDownloadVideo: (DownloadType) -> Unit = {},
    onToggleLike: () -> Unit = {},
    onToggleFollow: () -> Unit = {},
    onOwnerFollowChanged: (Long, Boolean) -> Unit = { _, _ -> },
    onDismissLikeThanks: () -> Unit = {},
    onOpenCommentInput: () -> Unit = {},
    onCloseCommentInput: () -> Unit = {},
    onCommentDraftChange: (CommentDraft) -> Unit = {},
    onSubmitComment: (String, List<String>) -> Unit = { _, _ -> },
    onToggleAutoplay: () -> Unit = {},
    onAutoplayToggle: (Boolean) -> Unit = {},
    onResumePlaybackToggle: (Boolean) -> Unit = {},
    onCancelNextVideoCountdown: () -> Unit = {},
    onPlayNextVideo: () -> Unit = {},
    onDeleteComment: (com.github.stm7128.hycohyco.domain.model.CommentItem) -> Unit = {},
    onToggleNicoru: (com.github.stm7128.hycohyco.domain.model.CommentItem) -> Unit = {},
    onDoubleTapSeekSecondsChange: (Int) -> Unit = {},
    onAddToWatchLater: () -> Unit = {},
    onAddToMylist: (Long) -> Unit = {},
    onClearPlaylistMessage: () -> Unit = {},
    onUseNicovideoGayChange: (Boolean) -> Unit = {},
    onTimerModeSelected: (com.github.stm7128.hycohyco.player.SleepTimerMode) -> Unit = {}, onCustomTimerMinutesSelected: (Int) -> Unit = {}, onExtendTimer: () -> Unit = {},
    onCoexistAudioChange: (Boolean) -> Unit = {},
    onAutoEnterPipChange: (Boolean) -> Unit = {},
    onBottomTabChange: (PlayerBottomTab) -> Unit = {},
    onClearUserFeedbackMessage: () -> Unit = {},
    onLoadPastComments: (Long, String) -> Unit = { _, _ -> },
    onResetToLatestComments: () -> Unit = {},
    tagActions: VideoTagActions = VideoTagActions(),
    onOpenMylist: (Long) -> Unit = {},
    onOpenSeries: (Long) -> Unit = {},
    queueActions: PlayerQueueActions = PlayerQueueActions(),
    previewController: SeekBarPreviewController? = null,
    playbackStateFlow: StateFlow<PlaybackState>? = null,
) {
    val isInPip = LocalIsInPipMode.current
    val backgroundColor = HycoTheme.colors.background
    val textColor = HycoTheme.colors.onBackground; val secondaryColor = HycoTheme.colors.onBackgroundVariant
    var selectedOwnerInfo by remember { mutableStateOf<Pair<Long, String>?>(null) }
    var isShareSheetVisible by remember { mutableStateOf(false) }
    var contentTreeSheetTarget by remember { mutableStateOf<ContentTreeSheetTarget?>(null) }
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current

    LaunchedEffect(uiState.videoDetail?.id) { contentTreeSheetTarget = null }

    val openUrlWithPip: (String) -> Unit = { url ->
        PlayerContentTreeOperations.openExternalUrlWithPip(context, uriHandler, uiState.videoDetail, url)
    }
    val openContentTreeMore: (Boolean) -> Unit = { isParents ->
        uiState.videoDetail?.let { d ->
            contentTreeSheetTarget = ContentTreeSheetTarget(
                d.id, d.title, isParents,
                uiState.contentTree?.parentsTotal ?: 0,
                uiState.contentTree?.childrenTotal ?: 0
            )
        }
    }
    val handleShareVideo: () -> Unit = { isShareSheetVisible = true }

    @Composable
    fun RenderSurface(
        fullscreen: Boolean,
        surfMod: Modifier = Modifier,
        isSidePanelOpen: Boolean = false,
        isOverviewPanelActive: Boolean = false,
        onToggleSidePanel: () -> Unit = {},
        onOpenOverviewPanel: () -> Unit = {},
    ) {
        PlayerSheetSurfaceSlot(
            exoPlayer = exoPlayer,
            uiState = uiState,
            isInPip = isInPip,
            isFullscreen = fullscreen,
            onToggleControls = onToggleControls,
            onTogglePlayPause = onTogglePlayPause,
            onSeekTo = onSeekTo,
            onMinimize = onMinimize,
            onToggleDanmaku = onToggleDanmaku,
            onSeekBy = onSeekBy,
            onSpeedChange = onSpeedChange,
            onEnterPip = onEnterPip,
            onToggleFullscreen = onToggleFullscreen,
            onOpenSettings = onOpenSettings,
            onToggleAutoplay = onToggleAutoplay,
            onCancelNextVideoCountdown = onCancelNextVideoCountdown,
            onPlayNextVideo = onPlayNextVideo,
            isSidePanelOpen = isSidePanelOpen,
            isOverviewPanelActive = isOverviewPanelActive,
            onToggleSidePanel = onToggleSidePanel,
            onOpenOverviewPanel = onOpenOverviewPanel,
            onOpenQueueSheet = queueActions.onOpenQueueSheet,
            onPlayPreviousInQueue = queueActions.onPlayPreviousInQueue,
            onPlayNextInQueue = queueActions.onPlayNextInQueue,
            previewController = previewController,
            playbackStateFlow = playbackStateFlow,
            modifier = surfMod
        )
    }

    if (isInPip) {
        RenderSurface(fullscreen = false, surfMod = modifier.fillMaxSize())
        return
    }

    Box(modifier = modifier.fillMaxSize().background(if (isFullscreen) Color.Black else backgroundColor)) {
        if (isFullscreen) {
            FullscreenPlayerContainer(
                isFullscreen = true,
                hasActiveOverlay = hasActiveOverlay,
                uiState = uiState,
                renderSurface = { isSidePanelOpen, isOverviewActive, onToggleSidePanel, onOpenOverview, surfMod ->
                    RenderSurface(
                        fullscreen = true,
                        surfMod = surfMod,
                        isSidePanelOpen = isSidePanelOpen,
                        isOverviewPanelActive = isOverviewActive,
                        onToggleSidePanel = onToggleSidePanel,
                        onOpenOverviewPanel = onOpenOverview
                    )
                },
                onPlayVideo = onPlayVideo,
                onSeekTo = onSeekTo,
                onToggleLike = onToggleLike,
                onOpenCommentInput = onOpenCommentInput,
                onUpdateDanmakuAlpha = onUpdateDanmakuAlpha,
                onUpdateDanmakuSettings = onUpdateDanmakuSettings,
                onUpdateNgConfig = onUpdateNgConfig,
                onAddNgUserId = onAddNgUserId,
                onAddNgWord = onAddNgWord,
                onDeleteComment = onDeleteComment,
                onToggleNicoru = onToggleNicoru,
                onLoadPastComments = onLoadPastComments,
                onResetToLatestComments = onResetToLatestComments,
                onToggleFollow = onToggleFollow,
                onOpenAddToPlaylist = onOpenAddToPlaylist,
                onShareVideo = handleShareVideo,
                onOwnerClick = { id, name -> selectedOwnerInfo = Pair(id, name) },
                onMylistClick = onOpenMylist,
                onSeriesClick = onOpenSeries,
                tagActions = tagActions,
                onOpenContentTreeMore = openContentTreeMore,
                onOpenQueueSheet = queueActions.onOpenQueueSheet,
                playbackStateFlow = playbackStateFlow,
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) {
                if (uiState.errorMessage != null) {
                    PlayerErrorOverlay(
                        errorMessage = uiState.errorMessage,
                        onRetry = onRetry,
                        onClose = onClose
                    )
                } else {
                    val detail = uiState.videoDetail
                    if (detail != null) {
                        val windowSize = LocalWindowInfo.current.containerSize
                        val windowWidthDp = with(LocalDensity.current) { windowSize.width.toDp() }
                        val isWideScreen = windowWidthDp >= 600.dp || windowSize.width > windowSize.height

                        PlayerResponsiveLayout(
                            isWideScreen = isWideScreen,
                            renderSurface = { RenderSurface(fullscreen = false) },
                            detail = detail,
                            uiState = uiState,
                            textColor = textColor,
                            secondaryColor = secondaryColor,
                            onPlayVideo = onPlayVideo,
                            onSeekTo = onSeekTo,
                            onOpenAddToPlaylist = onOpenAddToPlaylist,
                            onOpenCommentInput = onOpenCommentInput,
                            onShareVideo = handleShareVideo,
                            onOwnerClick = { id, name -> selectedOwnerInfo = Pair(id, name) },
                            onMylistClick = onOpenMylist,
                            onSeriesClick = onOpenSeries,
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
                            onOpenContentTreeMore = openContentTreeMore,
                            onOpenQueueSheet = queueActions.onOpenQueueSheet,
                            playbackStateFlow = playbackStateFlow,
                        )
                    }
                }
            }
        }

        PlayerDialogsAndSheets(
            uiState = uiState, selectedOwnerInfo = selectedOwnerInfo, onDismissOwnerSheet = { selectedOwnerInfo = null },
            onOwnerFollowChanged = onOwnerFollowChanged,
            onCloseSettings = onCloseSettings, onSpeedSelected = onSpeedSelected, onRepeatToggle = onRepeatToggle,
            onQualitySelected = onQualitySelected, onGestureModeSelected = onGestureModeSelected, onDownloadVideo = onDownloadVideo,
            onCloseAddToPlaylist = onCloseAddToPlaylist, onAddToPlaylist = onAddToPlaylist, onCreateAndAddToPlaylist = onCreateAndAddToPlaylist,
            onPlayVideo = onPlayVideo, onOpenShort = onOpenShort, onDismissLikeThanks = onDismissLikeThanks,
            onCloseCommentInput = onCloseCommentInput, onCommentDraftChange = onCommentDraftChange,
            onSubmitComment = onSubmitComment, onAutoplayToggle = onAutoplayToggle,
            onResumePlaybackToggle = onResumePlaybackToggle, onDoubleTapSeekSecondsChange = onDoubleTapSeekSecondsChange,
            onAddToWatchLater = onAddToWatchLater, onAddToMylist = onAddToMylist, onClearPlaylistMessage = onClearPlaylistMessage,
            onUseNicovideoGayChange = onUseNicovideoGayChange, onTimerModeSelected = onTimerModeSelected,
            onCustomTimerMinutesSelected = onCustomTimerMinutesSelected, onExtendTimer = onExtendTimer,
            onCoexistAudioChange = onCoexistAudioChange, onAutoEnterPipChange = onAutoEnterPipChange,
            contentTreeSheetTarget = contentTreeSheetTarget, onDismissContentTreeSheet = { contentTreeSheetTarget = null },
            onOpenExternalUrl = openUrlWithPip, queueActions = queueActions,
        )

        PlayerFeedbackOverlay(
            uiState = uiState,
            isShareSheetVisible = isShareSheetVisible,
            onDismissShareSheet = { isShareSheetVisible = false },
            onClearUserFeedbackMessage = onClearUserFeedbackMessage,
            playbackStateFlow = playbackStateFlow,
        )
    }
}
