package com.github.stm7128.hycohyco.ui.player

import android.os.SystemClock
import android.view.LayoutInflater
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoProgressIndicator
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.github.stm7128.hycohyco.R
import com.github.stm7128.hycohyco.player.danmaku.DanmakuCanvas
import com.github.stm7128.hycohyco.player.danmaku.DanmakuDisplaySettings
import com.github.stm7128.hycohyco.player.danmaku.DanmakuRenderItem
import com.github.stm7128.hycohyco.player.model.PlaybackState
import com.github.stm7128.hycohyco.player.model.isActiveOrBuffering
import com.github.stm7128.hycohyco.player.model.isBuffering
import com.github.stm7128.hycohyco.player.model.isPlaying
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlin.math.roundToInt
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

private const val MINI_ASPECT_RATIO = 16f / 9f
private const val MINI_WIDTH_FRACTION = 0.48f
private val MiniTopClearance = 32.dp
private val MiniBottomClearance = 48.dp
private val MiniInitialBottomMargin = 90.dp
private val MiniInitialEndMargin = 12.dp
private val MiniButtonTouchSize = 48.dp
private val MiniButtonBackgroundSize = 32.dp

/** 再生・閉じる操作とタップによる展開を備えた、ドラッグ移動可能なミニプレイヤー。 */
@OptIn(UnstableApi::class)
@Composable
fun FloatingMiniPlayer(
    exoPlayer: ExoPlayer,
    playbackState: PlaybackState,
    danmakuItems: List<DanmakuRenderItem>,
    danmakuSettings: DanmakuDisplaySettings,
    playbackSpeed: Float,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onClose: () -> Unit,
    containerWidth: Dp,
    containerHeight: Dp,
    modifier: Modifier = Modifier,
    isSurfaceActive: Boolean = true,
    playbackStateFlow: StateFlow<PlaybackState>? = null,
    isPortraitMode: Boolean = false,
) {
    val livePlaybackState = playbackStateFlow?.collectAsStateWithLifecycle()?.value ?: playbackState
    // ホストの制約は IME の余白を差し引いた後のサイズ。
    val density = LocalDensity.current
    val miniWidth = (containerWidth * MINI_WIDTH_FRACTION).coerceIn(180.dp, 240.dp)
        .coerceAtMost(minOf(containerWidth, containerHeight * MINI_ASPECT_RATIO))
    val horizontalTravel = containerWidth - miniWidth
    val verticalTravel = (containerHeight - miniWidth / MINI_ASPECT_RATIO).coerceAtLeast(0.dp)
    val minY = minOf(MiniTopClearance, verticalTravel)
    val maxY = (verticalTravel - MiniBottomClearance).coerceAtLeast(minY)
    val bounds = with(density) { MiniDragBounds(horizontalTravel.toPx(), minY.toPx(), maxY.toPx()) }
    val initialOffset = with(density) {
        Offset((horizontalTravel - MiniInitialEndMargin).toPx(), (verticalTravel - MiniInitialBottomMargin).toPx())
    }
    val latestBounds by rememberUpdatedState(bounds)
    val latestInitialOffset by rememberUpdatedState(initialOffset)
    var draggedOffset by remember { mutableStateOf<Offset?>(null) }
    var isDragging by remember { mutableStateOf(false) }

    // ExoPlayer の実再生位置とフレーム補間クロックに同期する弾幕位置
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
                clock = stepDanmakuClock(
                    clock,
                    exoPlayer.currentPosition.coerceAtLeast(0L),
                    SystemClock.uptimeMillis(),
                    playbackSpeedState,
                )
                animPositionMs = clock.positionMs
            }
        }
    }

    Box(
        modifier = modifier
            .absoluteOffset {
                val offset = bounds.clamp(draggedOffset ?: initialOffset)
                IntOffset(offset.x.roundToInt(), offset.y.roundToInt())
            }
            .width(miniWidth)
            .aspectRatio(MINI_ASPECT_RATIO)
            .shadow(8.dp, RoundedCornerShape(12.dp))
            .clip(RoundedCornerShape(12.dp))
            .background(Color.Black)
            .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(12.dp))
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { isDragging = true },
                    onDragEnd = { isDragging = false },
                    onDragCancel = { isDragging = false },
                ) { change, dragAmount ->
                    change.consume()
                    val currentBounds = latestBounds
                    val currentOffset = currentBounds.clamp(draggedOffset ?: latestInitialOffset)
                    draggedOffset = currentBounds.clamp(currentOffset + dragAmount)
                }
            }
            .reportPipSourceRect(
                source = PipSurfaceSource.MINI,
                isActive = isSurfaceActive,
                pauseUpdates = isDragging,
            )
            .clickable { onExpand() }
    ) {
        val shouldKeepScreenOn = isSurfaceActive && (livePlaybackState.isPlaying || livePlaybackState.isBuffering)
        // 1. ExoPlayer 映像サーフェス (排他アタッチ制御 & リリース時 null 化)
        AndroidView(
            factory = { ctx ->
                (LayoutInflater.from(ctx).inflate(R.layout.view_texture_player, FrameLayout(ctx), false) as PlayerView).apply {
                    keepScreenOn = shouldKeepScreenOn
                    if (isSurfaceActive) player = exoPlayer
                }
            },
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

        // 2. 120fps 弾幕描画レイヤー
        if (danmakuSettings.isEnabled) {
            DanmakuCanvas(
                renderItems = danmakuItems,
                positionProvider = { danmakuPositionMs(livePlaybackState, animPositionMs) },
                settings = danmakuSettings,
                isPortraitMode = isPortraitMode,
                isAnimating = livePlaybackState.isPlaying,
                modifier = Modifier.fillMaxSize()
            )
        }

        // バッファリングインジケーター
        if (livePlaybackState.isBuffering) {
            HycoProgressIndicator(
                modifier = Modifier
                    .size(24.dp)
                    .align(Alignment.Center),
                color = HycoTheme.colors.overVideoContent,
                strokeWidth = 2.dp
            )
        }

        val isControlActive = livePlaybackState.isActiveOrBuffering
        MiniPlayerButton(
            icon = if (isControlActive) HycoIcons.Pause else HycoIcons.PlayArrow,
            description = if (isControlActive) "一時停止" else "再生",
            onClick = onTogglePlayPause,
            modifier = Modifier.align(Alignment.TopStart),
        )
        MiniPlayerButton(
            icon = HycoIcons.Close,
            description = "閉じる",
            onClick = onClose,
            modifier = Modifier.align(Alignment.TopEnd),
        )
    }
}

@Composable
private fun MiniPlayerButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.size(MiniButtonTouchSize).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(MiniButtonBackgroundSize)
                .background(Color.Black.copy(alpha = 0.6f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            HycoIcon(
                imageVector = icon,
                contentDescription = description,
                tint = Color.White,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

private data class MiniDragBounds(val maxX: Float, val minY: Float, val maxY: Float) {
    fun clamp(offset: Offset): Offset = Offset(offset.x.coerceIn(0f, maxX), offset.y.coerceIn(minY, maxY))
}
