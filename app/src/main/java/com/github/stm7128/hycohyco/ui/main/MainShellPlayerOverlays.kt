package com.github.stm7128.hycohyco.ui.main

import android.app.Activity
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.player.danmaku.DanmakuRenderPipeline
import com.github.stm7128.hycohyco.player.model.isPlaying
import com.github.stm7128.hycohyco.ui.common.NotificationPermissionFeature
import com.github.stm7128.hycohyco.ui.common.rememberNotificationPermissionAction
import com.github.stm7128.hycohyco.ui.common.video.VideoTagActions
import com.github.stm7128.hycohyco.ui.player.*

/**
 * メインシェル画面上の通常展開プレイヤーおよびフローティングミニプレイヤーのオーバーレイ
 */
@Composable
internal fun MainShellPlayerOverlays(
    playerViewModel: PlayerViewModel,
    playerUiState: PlayerUiState,
    isInPip: Boolean,
    isFullscreen: Boolean,
    hasActiveOverlay: Boolean = false,
    onToggleFullscreen: () -> Unit,
    onPlayVideo: (String) -> Unit,
    onOpenShort: (String, List<VideoSummary>) -> Unit = { id, _ -> onPlayVideo(id) },
    onSearchTag: (String) -> Unit,
    onOpenMylist: (Long) -> Unit = {},
    onOpenSeries: (Long) -> Unit = {},
    context: Context
) {
    val requestNotificationPermission = rememberNotificationPermissionAction()
    LaunchedEffect(playerUiState.displayMode) {
        if (playerUiState.displayMode != PlayerDisplayMode.HIDDEN && !isInPip) {
            requestNotificationPermission(NotificationPermissionFeature.PLAYBACK) {}
        }
    }
    // Android 14/15 予測型戻る（Predictive Back）によるプレイヤー縮小制御
    val predictiveBackState = rememberPlayerPredictiveBackState()
    LaunchedEffect(playerUiState.displayMode, isFullscreen) {
        if (playerUiState.displayMode == PlayerDisplayMode.EXPANDED || isFullscreen) {
            predictiveBackState.snapReset()
        }
    }
    val isPredictiveBackEnabled = !hasActiveOverlay && !isFullscreen && !isInPip &&
        playerUiState.displayMode == PlayerDisplayMode.EXPANDED
    PlayerPredictiveBackHandler(
        enabled = isPredictiveBackEnabled,
        state = predictiveBackState,
        onComplete = { playerViewModel.minimizePlayer() }
    )

    val queueActions = remember(playerViewModel, context) {
        PlayerQueueActions(
            onOpenQueueSheet = { playerViewModel.toggleQueueSheet(true) },
            onCloseQueueSheet = { playerViewModel.toggleQueueSheet(false) },
            onPlayQueueItem = { id -> playerViewModel.playQueueVideo(id, context) },
            onPlayPreviousInQueue = { playerViewModel.playPreviousInQueue(context) },
            onPlayNextInQueue = { playerViewModel.playNextInQueue(context) },
            onMoveQueueItem = { from, to -> playerViewModel.moveQueueItem(from, to) },
            onMoveQueueItemToNext = { index -> playerViewModel.moveQueueItemToNext(index) },
            onRemoveQueueItem = { index -> playerViewModel.removeQueueItem(index) },
            onClearQueue = { playerViewModel.clearPlaybackQueue() },
            onRepeatToggle = { enabled -> playerViewModel.setRepeatOne(enabled) },
        )
    }

    val tagActions = remember(playerViewModel, onSearchTag) {
        VideoTagActions(
            onTagClick = onSearchTag,
            onAddTag = playerViewModel::addTag,
            onDeleteTag = playerViewModel::deleteTag,
            onToggleTagLock = playerViewModel::toggleTagLock,
            onBatchOperations = playerViewModel::executeTagBatch,
            onClearEditFeedback = playerViewModel::clearTagEditFeedback
        )
    }

    val previewController = remember(playerViewModel, playerUiState.storyboard) {
        val storyboardVideoId = playerUiState.storyboard?.videoId
        SeekBarPreviewController(
            storyboard = playerUiState.storyboard,
            loadSheetBytes = playerViewModel::loadStoryboardSheetBytes,
            onRefreshStoryboard = storyboardVideoId?.let { videoId ->
                { playerViewModel.refreshStoryboardIfCurrent(videoId) }
            },
        )
    }

    // 展開プレイヤー（EXPANDED モードまたは PiP モード時に表示）
    AnimatedVisibility(
        visible = (playerUiState.displayMode == PlayerDisplayMode.EXPANDED || isInPip) &&
            (playerUiState.isLoading || playerUiState.videoDetail != null || playerUiState.errorMessage != null),
        enter = if (isInPip) EnterTransition.None else slideInVertically { it } + fadeIn(),
        exit = when {
            isInPip -> ExitTransition.None
            playerUiState.displayMode != PlayerDisplayMode.EXPANDED -> fadeOut()
            else -> slideOutVertically { it } + fadeOut()
        },
        modifier = Modifier.fillMaxSize(),
    ) {
        PlayerSheetContent(
            exoPlayer = requireNotNull(playerViewModel.playbackManager.platformPlayer),
            uiState = playerUiState,
            playbackStateFlow = playerViewModel.playbackState,
            hasActiveOverlay = hasActiveOverlay,
            modifier = Modifier.playerPredictiveBackGraphics(predictiveBackState),
            onToggleControls = { playerViewModel.toggleControlsVisibility() },
            onTogglePlayPause = { playerViewModel.togglePlayPause() },
            onSeekTo = { pos -> playerViewModel.seekTo(pos) },
            onSeekBy = { delta -> playerViewModel.seekBy(delta) },
            onSpeedChange = { speed -> playerViewModel.setPlaybackSpeed(speed) },
            onEnterPip = {
                (context as? Activity)?.let { act ->
                    val (w, h) = PipHelper.resolvePipAspectRatio(
                        isPortraitVideo = playerUiState.videoDetail?.isPortraitVideo == true,
                    )
                    PipHelper.enterPip(
                        activity = act,
                        aspectRatioWidth = w,
                        aspectRatioHeight = h,
                        isPlaying = playerViewModel.playbackManager.playbackState.value.isPlaying,
                    )
                }
            },
            onMinimize = { playerViewModel.minimizePlayer() },
            onClose = { playerViewModel.closePlayer() },
            onRetry = { playerViewModel.retryCurrentVideo(context) },
            onToggleDanmaku = { playerViewModel.toggleDanmaku() },
            onUpdateDanmakuAlpha = { alpha -> playerViewModel.setDanmakuAlpha(alpha) },
            onUpdateDanmakuSettings = { settings -> playerViewModel.updateDanmakuSettings(settings) },
            onUpdateNgConfig = { config -> playerViewModel.updateNgConfig(config) },
            isFullscreen = isFullscreen,
            onToggleFullscreen = onToggleFullscreen,
            onOpenSettings = { playerViewModel.toggleSettingsSheet(true) },
            onCloseSettings = { playerViewModel.toggleSettingsSheet(false) },
            onSpeedSelected = { speed -> playerViewModel.setSpeed(speed) },
            onRepeatToggle = { enabled -> playerViewModel.setRepeatOne(enabled) },
            onQualitySelected = { qId -> playerViewModel.changeQuality(qId) },
            onPlayVideo = onPlayVideo,
            onOpenShort = onOpenShort,
            onOpenMylist = onOpenMylist,
            onOpenSeries = onOpenSeries,
            onAddNgUserId = { userId -> playerViewModel.addNgUserId(userId) },
            onAddNgWord = { word -> playerViewModel.addNgWord(word) },
            onOpenAddToPlaylist = { playerViewModel.toggleAddToPlaylistSheet(true) },
            onCloseAddToPlaylist = { playerViewModel.toggleAddToPlaylistSheet(false) },
            onAddToPlaylist = { playerViewModel.addCurrentVideoToPlaylist(it) },
            onCreateAndAddToPlaylist = { playerViewModel.createPlaylistAndAddCurrentVideo(it) },
            onAddToWatchLater = { playerViewModel.addCurrentVideoToWatchLater() },
            onAddToMylist = { playerViewModel.addCurrentVideoToMylist(it) },
            onClearPlaylistMessage = { playerViewModel.clearPlaylistMessage() },
            onGestureModeSelected = { mode -> playerViewModel.setGestureMode(mode) },
            onDownloadVideo = { type ->
                requestNotificationPermission(NotificationPermissionFeature.DOWNLOAD) {
                    playerViewModel.downloadCurrentVideo(type)
                }
            },
            onToggleLike = { playerViewModel.toggleLike() },
            onToggleFollow = { playerViewModel.toggleFollowOwner() },
            onOwnerFollowChanged = { id, followed -> playerViewModel.updateOwnerFollowState(id, followed) },
            onDismissLikeThanks = { playerViewModel.dismissLikeThanksMessage() },
            onOpenCommentInput = { playerViewModel.toggleCommentInputSheet(true) },
            onCloseCommentInput = { playerViewModel.toggleCommentInputSheet(false) },
            onCommentDraftChange = { draft -> playerViewModel.updateCommentDraft(draft) },
            onSubmitComment = { body, commands -> playerViewModel.submitComment(body, commands) },
            onToggleAutoplay = { playerViewModel.toggleAutoplay() },
            onAutoplayToggle = { enabled -> playerViewModel.setAutoplayEnabled(enabled) },
            onResumePlaybackToggle = { playerViewModel.setResumePlaybackEnabled(it) },
            onCancelNextVideoCountdown = { playerViewModel.cancelNextVideoCountdown() },
            onPlayNextVideo = { playerViewModel.playNextSeriesVideo(context) },
            onDeleteComment = { playerViewModel.deleteComment(it) },
            onToggleNicoru = { playerViewModel.toggleNicoru(it) },
            onDoubleTapSeekSecondsChange = { playerViewModel.setDoubleTapSeekSeconds(it) },
            onUseNicovideoGayChange = { playerViewModel.setUseNicovideoGay(it) },
            onTimerModeSelected = { playerViewModel.setSleepTimerMode(it) },
            onCustomTimerMinutesSelected = { playerViewModel.setSleepTimerCustomMinutes(it) },
            onExtendTimer = { playerViewModel.extendSleepTimer() },
            onCoexistAudioChange = { playerViewModel.setCoexistAudio(it) },
            onAutoEnterPipChange = { playerViewModel.setAutoEnterPip(it) },
            onBottomTabChange = { playerViewModel.setBottomTab(it) },
            onClearUserFeedbackMessage = { playerViewModel.clearUserFeedbackMessage() },
            onLoadPastComments = { ts, label -> playerViewModel.loadPastComments(ts, label) },
            onResetToLatestComments = { playerViewModel.resetToLatestComments() },
            tagActions = tagActions,
            queueActions = queueActions,
            previewController = previewController,
        )
    }

    // ドラッグ移動可能なフローティング・ミニプレイヤー小窓
    AnimatedVisibility(
        visible = !isInPip && !isFullscreen && playerUiState.displayMode == PlayerDisplayMode.MINI &&
            (playerUiState.isLoading || playerUiState.videoDetail != null),
        enter = fadeIn(),
        exit = if (isInPip) ExitTransition.None else fadeOut()
    ) {
        BoxWithConstraints(Modifier.fillMaxSize().imePadding()) {
            FloatingMiniPlayer(
                exoPlayer = requireNotNull(playerViewModel.playbackManager.platformPlayer),
                playbackState = playerUiState.playbackState,
                playbackStateFlow = playerViewModel.playbackState,
                danmakuItems = playerUiState.danmakuRenderItems,
                danmakuSettings = playerUiState.danmakuSettings,
                playbackSpeed = playerUiState.playbackSpeed,
                onExpand = { playerViewModel.expandPlayer() },
                onTogglePlayPause = { playerViewModel.togglePlayPause() },
                onClose = { playerViewModel.closePlayer() },
                containerWidth = maxWidth,
                containerHeight = maxHeight,
                isSurfaceActive = !isInPip && playerUiState.displayMode == PlayerDisplayMode.MINI,
                isPortraitMode = DanmakuRenderPipeline.isPortraitVideo(playerUiState.resolvedCurrentVideoId),
            )
        }
    }
}
