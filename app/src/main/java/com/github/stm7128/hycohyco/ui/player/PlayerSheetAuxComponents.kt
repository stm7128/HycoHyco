package com.github.stm7128.hycohyco.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.exoplayer.ExoPlayer
import com.github.stm7128.hycohyco.domain.model.CommentNgFilter
import com.github.stm7128.hycohyco.player.danmaku.DanmakuRenderPipeline
import com.github.stm7128.hycohyco.player.model.PlaybackState
import com.github.stm7128.hycohyco.player.model.durationMs
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import kotlinx.coroutines.flow.StateFlow

/**
 * [PlayerSheetContent] 用の映像サーフェス描画スロット（ヒートマップ計算＋状態接続）
 */
@Composable
internal fun PlayerSheetSurfaceSlot(
    exoPlayer: ExoPlayer,
    uiState: PlayerUiState,
    isInPip: Boolean,
    isFullscreen: Boolean,
    onToggleControls: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onMinimize: () -> Unit,
    onToggleDanmaku: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onSpeedChange: (Float) -> Unit,
    onEnterPip: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleAutoplay: () -> Unit,
    onCancelNextVideoCountdown: () -> Unit,
    onPlayNextVideo: () -> Unit,
    modifier: Modifier = Modifier,
    isSidePanelOpen: Boolean = false,
    isOverviewPanelActive: Boolean = false,
    onToggleSidePanel: () -> Unit = {},
    onOpenOverviewPanel: () -> Unit = {},
    onOpenQueueSheet: () -> Unit = {},
    onPlayPreviousInQueue: () -> Unit = {},
    onPlayNextInQueue: () -> Unit = {},
    previewController: SeekBarPreviewController? = null,
    playbackStateFlow: StateFlow<PlaybackState>? = null,
) {
    val totalMs = (uiState.videoDetail?.durationSeconds ?: 0L) * 1000L
    val effectiveDurationMs = if (uiState.playbackState.durationMs > 0L) {
        uiState.playbackState.durationMs
    } else {
        totalMs
    }
    val filteredComments = remember(uiState.comments, uiState.ngConfig) {
        CommentNgFilter.filter(uiState.comments, uiState.ngConfig)
    }
    val heatmapDensity = remember(filteredComments, effectiveDurationMs) {
        DanmakuHeatmapHelper.calculateHeatmapDensity(filteredComments, effectiveDurationMs)
    }
    val highlightPeaks = remember(heatmapDensity, effectiveDurationMs) {
        DanmakuHeatmapHelper.extractHighlightPeaks(heatmapDensity, effectiveDurationMs)
    }
    val queueNav = remember(uiState.playbackQueue, uiState.resolvedCurrentVideoId) {
        resolveQueueNavigation(uiState.playbackQueue, uiState.resolvedCurrentVideoId)
    }
    val sheetCache = rememberStoryboardSheetCache(previewController)

    val sleepTimerBadgeText = when {
        uiState.sleepTimerRemainingSeconds != null && uiState.sleepTimerRemainingSeconds > 0 ->
            formatDuration(uiState.sleepTimerRemainingSeconds * 1000L)
        uiState.sleepTimerMode == com.github.stm7128.hycohyco.player.SleepTimerMode.END_OF_VIDEO -> "動画終了時"
        else -> null
    }
    VideoPlayerSurface(
        exoPlayer = exoPlayer,
        playbackState = uiState.playbackState,
        playbackStateFlow = playbackStateFlow,
        isControlsVisible = if (isInPip) false else uiState.isControlsVisible,
        isLoading = uiState.isLoading,
        onToggleControls = if (isInPip) ({}) else onToggleControls,
        onTogglePlayPause = onTogglePlayPause,
        onSeekTo = onSeekTo,
        onMinimize = onMinimize,
        danmakuItems = uiState.danmakuRenderItems,
        danmakuSettings = uiState.danmakuSettings,
        onToggleDanmaku = onToggleDanmaku,
        onSeekBy = onSeekBy,
        onSpeedChange = onSpeedChange,
        onEnterPip = onEnterPip,
        isFullscreen = fullscreenToParam(isFullscreen),
        onToggleFullscreen = onToggleFullscreen,
        onOpenSettings = onOpenSettings,
        gestureMode = uiState.gestureMode,
        totalDurationFallbackMs = totalMs,
        playbackSpeed = uiState.playbackSpeed,
        isAutoplayEnabled = uiState.isAutoplayEnabled,
        onToggleAutoplay = onToggleAutoplay,
        nextVideoCountdownSeconds = uiState.nextVideoCountdownSeconds,
        seriesNextVideo = uiState.videoDetail?.series?.next,
        onCancelNextVideoCountdown = onCancelNextVideoCountdown,
        onPlayNextVideo = onPlayNextVideo,
        doubleTapSeekSeconds = uiState.doubleTapSeekSeconds,
        heatmapDensity = heatmapDensity,
        highlightPeaks = highlightPeaks,
        isSurfaceActive = isInPip || uiState.displayMode == PlayerDisplayMode.EXPANDED,
        isSidePanelOpen = isSidePanelOpen,
        isOverviewPanelActive = isOverviewPanelActive,
        onToggleSidePanel = onToggleSidePanel,
        onOpenOverviewPanel = onOpenOverviewPanel,
        queueCount = uiState.playbackQueue.size,
        onOpenQueueSheet = onOpenQueueSheet,
        hasPreviousInQueue = queueNav.previousVideoId != null,
        hasNextInQueue = queueNav.nextVideoId != null,
        onPlayPreviousInQueue = onPlayPreviousInQueue,
        onPlayNextInQueue = onPlayNextInQueue,
        previewController = previewController,
        sheetCache = sheetCache,
        isPortraitMode = DanmakuRenderPipeline.isPortraitVideo(uiState.resolvedCurrentVideoId),
        sleepTimerBadgeText = sleepTimerBadgeText,
        modifier = modifier
    )
}

private fun fullscreenToParam(isFullscreen: Boolean): Boolean = isFullscreen

/**
 * プレイヤー読み込み失敗時のエラー表示オーバーレイ
 */
@Composable
internal fun PlayerErrorOverlay(
    errorMessage: String,
    onRetry: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            HycoText(
                text = errorMessage,
                color = HycoTheme.colors.error,
                fontSize = 14.sp
            )
            Spacer(modifier = Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HycoButton(text = "再試行", onClick = onRetry)
                HycoButton(text = "閉じる", onClick = onClose)
            }
        }
    }
}
