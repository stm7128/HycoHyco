package com.github.stm7128.hycohyco.ui.player

import android.os.SystemClock
import android.view.LayoutInflater
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.github.stm7128.hycohyco.R
import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode
import com.github.stm7128.hycohyco.player.danmaku.DanmakuCanvas
import com.github.stm7128.hycohyco.player.danmaku.DanmakuDisplaySettings
import com.github.stm7128.hycohyco.player.danmaku.DanmakuRenderItem
import com.github.stm7128.hycohyco.player.gesture.PlayerGestureBox
import com.github.stm7128.hycohyco.player.model.PlaybackState
import com.github.stm7128.hycohyco.player.model.bufferedPositionMs
import com.github.stm7128.hycohyco.player.model.currentPositionMs
import com.github.stm7128.hycohyco.player.model.durationMs
import com.github.stm7128.hycohyco.player.model.isActiveOrBuffering
import com.github.stm7128.hycohyco.player.model.isBuffering
import com.github.stm7128.hycohyco.player.model.isPlaying
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive

private const val DANMAKU_RESYNC_THRESHOLD_MS = 300L

internal data class DanmakuClockState(
    val basePlayerPosMs: Long,
    val baseUptimeMs: Long,
    val lastSpeed: Float,
    val positionMs: Long = basePlayerPosMs,
)

/** 速度変化時は現在位置でリベースし、実位置と 300ms 超乖離したときのみ再同期する。 */
internal fun stepDanmakuClock(
    state: DanmakuClockState,
    actualPlayerPosMs: Long,
    uptimeMs: Long,
    playbackSpeed: Float,
): DanmakuClockState {
    val speed = if (playbackSpeed > 0f) playbackSpeed else 1.0f
    val elapsedMs = (uptimeMs - state.baseUptimeMs).coerceAtLeast(0L)
    val expectedPos = state.basePlayerPosMs + (elapsedMs * state.lastSpeed).toLong()
    val resyncedPos = if (kotlin.math.abs(actualPlayerPosMs - expectedPos) > DANMAKU_RESYNC_THRESHOLD_MS) {
        actualPlayerPosMs
    } else {
        expectedPos
    }
    return if (speed != state.lastSpeed || resyncedPos != expectedPos) {
        DanmakuClockState(resyncedPos, uptimeMs, speed, resyncedPos)
    } else {
        state.copy(positionMs = expectedPos)
    }
}

/** 停止中のシーク位置をフレーム補間を待たずに弾幕へ反映する。 */
internal fun danmakuPositionMs(playbackState: PlaybackState, animatedPositionMs: Long): Long =
    if (playbackState.isPlaying) animatedPositionMs else playbackState.currentPositionMs

/** 映像描画サーフェスとオーバーレイ操作コントロール */
@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerSurface(
    exoPlayer: ExoPlayer,
    playbackState: PlaybackState,
    isControlsVisible: Boolean,
    isLoading: Boolean,
    onToggleControls: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onMinimize: () -> Unit,
    modifier: Modifier = Modifier,
    danmakuItems: List<DanmakuRenderItem> = emptyList(),
    danmakuSettings: DanmakuDisplaySettings = DanmakuDisplaySettings(),
    onToggleDanmaku: () -> Unit = {},
    onSeekBy: (Long) -> Unit = {},
    onSpeedChange: (Float) -> Unit = {},
    onEnterPip: () -> Unit = {},
    isFullscreen: Boolean = false,
    onToggleFullscreen: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    gestureMode: PlayerGestureMode = PlayerGestureMode.FULLSCREEN_ONLY,
    totalDurationFallbackMs: Long = 0L,
    playbackSpeed: Float = 1.0f,
    isAutoplayEnabled: Boolean = true,
    onToggleAutoplay: () -> Unit = {},
    nextVideoCountdownSeconds: Int? = null,
    seriesNextVideo: com.github.stm7128.hycohyco.domain.model.VideoSeriesItem? = null,
    onCancelNextVideoCountdown: () -> Unit = {},
    onPlayNextVideo: () -> Unit = {},
    doubleTapSeekSeconds: Int = 10,
    heatmapDensity: FloatArray? = null,
    highlightPeaks: List<DanmakuHighlightPeak> = emptyList(),
    isSurfaceActive: Boolean = true,
    isSidePanelOpen: Boolean = false,
    isOverviewPanelActive: Boolean = false,
    onToggleSidePanel: () -> Unit = {},
    onOpenOverviewPanel: () -> Unit = {},
    queueCount: Int = 0,
    onOpenQueueSheet: () -> Unit = {},
    hasPreviousInQueue: Boolean = false,
    hasNextInQueue: Boolean = false,
    onPlayPreviousInQueue: () -> Unit = {},
    onPlayNextInQueue: () -> Unit = {},
    previewController: SeekBarPreviewController? = null, sheetCache: StoryboardSheetCache? = null,
    playbackStateFlow: StateFlow<PlaybackState>? = null,
    isPortraitMode: Boolean = false, sleepTimerBadgeText: String? = null,
) {
    val livePlaybackState = playbackStateFlow?.collectAsStateWithLifecycle()?.value ?: playbackState
    val context = LocalContext.current
    // TextureView を使うことで SurfaceView の独立レイヤー由来の 30Hz 低下を防ぎ、弾幕の高 FPS を維持する
    val playerView = remember {
        LayoutInflater.from(context).inflate(R.layout.view_texture_player, FrameLayout(context), false) as PlayerView
    }
    var previewPositionMs by remember { mutableStateOf<Long?>(null) }

    DisposableEffect(exoPlayer, isSurfaceActive) {
        if (isSurfaceActive) playerView.player = exoPlayer else if (playerView.player === exoPlayer) playerView.player = null
        onDispose {
            playerView.keepScreenOn = false
            if (playerView.player === exoPlayer) playerView.player = null
        }
    }

    var animPositionMs by remember { mutableLongStateOf(0L) }
    val playbackSpeedState by rememberUpdatedState(playbackSpeed)

    LaunchedEffect(livePlaybackState.isPlaying) {
        if (!livePlaybackState.isPlaying) return@LaunchedEffect
        var clock = DanmakuClockState(
            basePlayerPosMs = exoPlayer.currentPosition.coerceAtLeast(0L),
            baseUptimeMs = SystemClock.uptimeMillis(),
            lastSpeed = if (playbackSpeedState > 0f) playbackSpeedState else 1.0f,
        )
        animPositionMs = clock.positionMs
        while (isActive) {
            withFrameMillis {
                clock = stepDanmakuClock(clock, exoPlayer.currentPosition.coerceAtLeast(0L), SystemClock.uptimeMillis(), playbackSpeedState)
                animPositionMs = clock.positionMs
            }
        }
    }

    LaunchedEffect(isControlsVisible, livePlaybackState.isPlaying, previewPositionMs) {
        if (isControlsVisible && livePlaybackState.isPlaying && previewPositionMs == null) {
            delay(3000L)
            onToggleControls()
        }
    }

    val gestureModifier = if (isFullscreen) {
        modifier.fillMaxSize().clipToBounds().background(Color.Black)
    } else {
        modifier.fillMaxWidth().aspectRatio(16f / 9f).clipToBounds().background(Color.Black)
    }

    PlayerGestureBox(
        onToggleControls = onToggleControls,
        onSeekBy = onSeekBy,
        onSpeedChange = onSpeedChange,
        currentSpeed = playbackSpeed,
        gestureMode = gestureMode,
        isFullscreen = isFullscreen,
        onMinimize = onMinimize,
        onToggleFullscreen = onToggleFullscreen,
        doubleTapSeekSeconds = doubleTapSeekSeconds,
        modifier = gestureModifier,
        hudOverlay = { overlayState -> PlayerGestureHud(overlayState = overlayState, accentColor = HycoTheme.colors.primary) },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .reportPipSourceRect(PipSurfaceSource.MAIN, isActive = isSurfaceActive),
            contentAlignment = Alignment.Center,
        ) {
            val shouldKeepScreenOn = isSurfaceActive && (livePlaybackState.isPlaying || livePlaybackState.isBuffering)
            AndroidView(
                factory = { playerView },
                update = { view ->
                    view.keepScreenOn = shouldKeepScreenOn
                    if (isSurfaceActive) {
                        if (view.player !== exoPlayer) view.player = exoPlayer
                    } else if (view.player === exoPlayer) {
                        view.player = null
                    }
                },
                onRelease = { view ->
                    view.keepScreenOn = false
                    if (view.player === exoPlayer) view.player = null
                },
                modifier = Modifier.fillMaxSize()
            )

            DanmakuCanvas(
                renderItems = danmakuItems,
                positionProvider = { danmakuPositionMs(livePlaybackState, animPositionMs) },
                settings = danmakuSettings,
                isPortraitMode = isPortraitMode,
                isAnimating = livePlaybackState.isPlaying,
                modifier = Modifier.fillMaxSize(),
            )

            VideoPlayerStatusOverlay(
                playbackState = livePlaybackState,
                isLoading = isLoading,
                onRetry = onTogglePlayPause,
            )

            val effectiveDurationMs = if (livePlaybackState.durationMs > 0L) livePlaybackState.durationMs else totalDurationFallbackMs

            // 1. コントロール表示時: フル操作オーバーレイ
            VideoPlayerControlsOverlay(
                isVisible = isControlsVisible,
                isPlaying = livePlaybackState.isActiveOrBuffering,
                currentPositionMs = livePlaybackState.currentPositionMs,
                durationMs = effectiveDurationMs,
                bufferedPositionMs = livePlaybackState.bufferedPositionMs,
                previewPositionMs = previewPositionMs,
                isFullscreen = isFullscreen,
                isAutoplayEnabled = isAutoplayEnabled,
                isDanmakuEnabled = danmakuSettings.isEnabled,
                onToggleFullscreen = onToggleFullscreen,
                onMinimize = onMinimize,
                onToggleAutoplay = onToggleAutoplay,
                onOpenSettings = onOpenSettings,
                onEnterPip = onEnterPip,
                onToggleDanmaku = onToggleDanmaku,
                onTogglePlayPause = onTogglePlayPause,
                onSeekTo = onSeekTo,
                onPreviewPositionMs = { previewPositionMs = it },
                heatmapDensity = heatmapDensity,
                highlightPeaks = highlightPeaks,
                isSidePanelOpen = isSidePanelOpen,
                isOverviewPanelActive = isOverviewPanelActive,
                onToggleSidePanel = onToggleSidePanel,
                onOpenOverviewPanel = onOpenOverviewPanel,
                queueCount = queueCount,
                onOpenQueueSheet = onOpenQueueSheet,
                hasPreviousInQueue = hasPreviousInQueue,
                hasNextInQueue = hasNextInQueue,
                onPlayPreviousInQueue = onPlayPreviousInQueue,
                onPlayNextInQueue = onPlayNextInQueue,
                previewController = previewController, sheetCache = sheetCache, sleepTimerBadgeText = sleepTimerBadgeText,
            )

            // 2. コントロール非表示時: 直接タップ・ドラッグシーク可能なインタラクティブ極細シークバー
            if (!isControlsVisible) {
                InteractiveMiniBottomSeekBar(
                    currentPositionMs = livePlaybackState.currentPositionMs,
                    durationMs = effectiveDurationMs,
                    bufferedPositionMs = livePlaybackState.bufferedPositionMs,
                    onSeekTo = onSeekTo,
                    highlightPeaks = highlightPeaks,
                    previewController = previewController, sheetCache = sheetCache,
                    isFullscreen = isFullscreen,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }

            // 次の動画の自動再生カウントダウンオーバーレイ
            NextVideoCountdownOverlay(
                countdownSeconds = nextVideoCountdownSeconds,
                nextVideo = seriesNextVideo,
                onCancel = onCancelNextVideoCountdown,
                onPlayNow = onPlayNextVideo,
                modifier = Modifier.align(Alignment.BottomEnd).padding(
                    bottom = if (!isControlsVisible) 18.dp else if (isFullscreen) 108.dp else 76.dp
                )
            )
        }
    }
}
