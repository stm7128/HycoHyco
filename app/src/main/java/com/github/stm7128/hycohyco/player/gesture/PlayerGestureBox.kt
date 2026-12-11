package com.github.stm7128.hycohyco.player.gesture

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.provider.Settings
import android.view.WindowManager
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private const val SEEK_BAR_ZONE_FRACTION = 0.22f
private const val LEVEL_ADJUSTMENT_TRAVEL_FRACTION = 0.75f
private val FullscreenTopDeadZone = 48.dp
private val FullscreenBottomDeadZone = 44.dp
private val InlineVerticalDeadZone = 28.dp
private val ScreenSwipeThreshold = 45.dp
private val SwipeIndicatorTravel = 36.dp
private val SwipeIndicatorOutline = 8.dp
private val SwipeIndicatorStroke = 4.dp

/** タップ、長押し、縦ドラッグを再生・表示操作に変換する。 */
@Composable
fun PlayerGestureBox(
    onToggleControls: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onSpeedChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    currentSpeed: Float = 1.0f,
    gestureMode: PlayerGestureMode = PlayerGestureMode.FULLSCREEN_ONLY,
    isFullscreen: Boolean = false,
    onMinimize: (() -> Unit)? = null,
    onToggleFullscreen: (() -> Unit)? = null,
    doubleTapSeekSeconds: Int = 10,
    hudOverlay: @Composable BoxScope.(PlayerGestureOverlay) -> Unit = {},
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val windowSize = LocalWindowInfo.current.containerSize
    val coroutineScope = rememberCoroutineScope()
    var hideJob by remember { mutableStateOf<Job?>(null) }
    var overlayState by remember { mutableStateOf<PlayerGestureOverlay>(PlayerGestureOverlay.None) }

    var isLongPress2xActive by remember { mutableStateOf(false) }
    var speedBeforeLongPress by remember { mutableFloatStateOf(1.0f) }
    val currentSpeedState by rememberUpdatedState(currentSpeed)
    val latestOnToggleControls by rememberUpdatedState(onToggleControls)
    val latestOnSeekBy by rememberUpdatedState(onSeekBy)
    val latestOnSpeedChange by rememberUpdatedState(onSpeedChange)
    val latestDoubleTapSeekSeconds by rememberUpdatedState(doubleTapSeekSeconds)
    val latestOnMinimize by rememberUpdatedState(onMinimize)
    val latestOnToggleFullscreen by rememberUpdatedState(onToggleFullscreen)

    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val activity = remember { context as? Activity }
    val systemEdgeInsets = WindowInsets.systemBars
        .union(WindowInsets.displayCutout)
        .union(WindowInsets.mandatorySystemGestures)
    val systemSafeArea by rememberUpdatedState(
        Rect(
            left = systemEdgeInsets.getLeft(density, layoutDirection).toFloat(),
            top = systemEdgeInsets.getTop(density).toFloat(),
            right = (windowSize.width - systemEdgeInsets.getRight(density, layoutDirection)).toFloat(),
            bottom = (windowSize.height - systemEdgeInsets.getBottom(density)).toFloat(),
        )
    )
    var windowPosition by remember { mutableStateOf(Offset.Zero) }
    var screenSwipeProgress by remember { mutableFloatStateOf(0f) }

    fun releaseLongPress2x() {
        if (isLongPress2xActive) {
            isLongPress2xActive = false
            latestOnSpeedChange(speedBeforeLongPress)
            if (overlayState is PlayerGestureOverlay.Speed2x) {
                overlayState = PlayerGestureOverlay.None
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            releaseLongPress2x()
            activity?.setPlayerBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
        }
    }

    fun showOverlayWithTimeout(overlay: PlayerGestureOverlay, timeoutMs: Long = 1000L) {
        overlayState = overlay
        hideJob?.cancel()
        hideJob = coroutineScope.launch {
            delay(timeoutMs)
            overlayState = PlayerGestureOverlay.None
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { windowPosition = it.positionInWindow() }
            .drawWithContent {
                drawContent()
                val progress = screenSwipeProgress
                if (progress != 0f) {
                    val end = center + Offset(0f, SwipeIndicatorTravel.toPx() * progress)
                    drawLine(Color.Black.copy(alpha = 0.7f), center, end, SwipeIndicatorOutline.toPx(), StrokeCap.Round)
                    drawLine(Color.White, center, end, SwipeIndicatorStroke.toPx(), StrokeCap.Round)
                }
            }
            // 1. タップ・ダブルタップ・長押し検知
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { latestOnToggleControls() },
                    onDoubleTap = { offset ->
                        if (!systemSafeArea.contains(offset + windowPosition)) return@detectTapGestures
                        val seekSec = latestDoubleTapSeekSeconds
                        val isLeftSide = offset.x < size.width / 2f
                        val delta = if (isLeftSide) -(seekSec * 1000L) else +(seekSec * 1000L)
                        latestOnSeekBy(delta)
                        showOverlayWithTimeout(
                            PlayerGestureOverlay.Seek(if (isLeftSide) -seekSec else seekSec),
                            timeoutMs = 600L
                        )
                    },
                    onLongPress = {
                        speedBeforeLongPress = currentSpeedState
                        isLongPress2xActive = true
                        latestOnSpeedChange(2.0f)
                        hideJob?.cancel()
                        overlayState = PlayerGestureOverlay.Speed2x
                    },
                    onPress = {
                        try {
                            tryAwaitRelease()
                        } finally {
                            releaseLongPress2x()
                        }
                    }
                )
            }
            // 2. 安全領域で始まった縦ドラッグだけを取得する。
            .pointerInput(gestureMode, isFullscreen, density) {
                val thresholdPx = ScreenSwipeThreshold.toPx()
                val topDeadZonePx = (if (isFullscreen) FullscreenTopDeadZone else InlineVerticalDeadZone).toPx()
                val minBottomDeadZonePx = (if (isFullscreen) FullscreenBottomDeadZone else InlineVerticalDeadZone).toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!systemSafeArea.contains(down.position + windowPosition)) return@awaitEachGesture
                    val width = size.width.toFloat()
                    val height = size.height.toFloat()
                    val isSafe = isInsidePlayerGestureSafeZone(
                        down.position.y, height, topDeadZonePx,
                        maxOf(minBottomDeadZonePx, height * SEEK_BAR_ZONE_FRACTION)
                    )
                    val canSwipe = isScreenSwipeAllowed(down.position.x, width, isSafe) &&
                        (latestOnToggleFullscreen != null || (!isFullscreen && latestOnMinimize != null))
                    val canAdjustLevel = isBrightnessVolumeDragAllowed(
                        gestureMode, isFullscreen, down.position.x, width, isSafe
                    )
                    if (!canSwipe && !canAdjustLevel) return@awaitEachGesture

                    var overSlop = 0f
                    val dragStart = awaitVerticalTouchSlopOrCancellation(down.id) { change, over ->
                        if (!isLongPress2xActive) {
                            change.consume()
                            overSlop = over
                        }
                    } ?: return@awaitEachGesture

                    hideJob?.cancel()
                    overlayState = PlayerGestureOverlay.None
                    if (canSwipe) {
                        var travel = 0f
                        fun updateSwipe(delta: Float) {
                            travel += delta
                            screenSwipeProgress = verticalSwipeTravel(
                                isFullscreen, travel, thresholdPx,
                                latestOnMinimize != null, latestOnToggleFullscreen != null
                            ).coerceIn(-1f, 1f)
                        }
                        // ドラッグ中は表示だけ更新し、正常に指を離した場合だけ画面切替を確定する。
                        val released = try {
                            updateSwipe(dragStart.position.y - down.position.y)
                            verticalDrag(dragStart.id) { change ->
                                updateSwipe(change.positionChange().y)
                                change.consume()
                            }
                        } finally {
                            screenSwipeProgress = 0f
                        }
                        if (released) {
                            when (resolveVerticalSwipeAction(
                                isFullscreen, travel, thresholdPx,
                                latestOnMinimize != null, latestOnToggleFullscreen != null
                            )) {
                                VerticalSwipeAction.MINIMIZE_PLAYER -> latestOnMinimize?.invoke()
                                VerticalSwipeAction.ENTER_FULLSCREEN,
                                VerticalSwipeAction.EXIT_FULLSCREEN -> latestOnToggleFullscreen?.invoke()
                                VerticalSwipeAction.NONE -> Unit
                            }
                        }
                        return@awaitEachGesture
                    }

                    val adjustsBrightness = down.position.x < width / 2f
                    val maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    var level = if (adjustsBrightness) {
                        readBrightness(activity, context)
                    } else {
                        val volume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                        (volume.toFloat() / maxVolume.coerceAtLeast(1)).coerceIn(0f, 1f)
                    }
                    fun adjustLevel(dragAmount: Float) {
                        val delta = -dragAmount / (height * LEVEL_ADJUSTMENT_TRAVEL_FRACTION)
                        if (adjustsBrightness) {
                            level = (level + delta).coerceIn(0.01f, 1f)
                            activity?.setPlayerBrightness(level)
                            overlayState = PlayerGestureOverlay.Brightness((level * 100).roundToInt())
                        } else {
                            level = (level + delta).coerceIn(0f, 1f)
                            val targetVolume = (level * maxVolume).roundToInt().coerceIn(0, maxVolume)
                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVolume, 0)
                            overlayState = PlayerGestureOverlay.Volume((level * 100).roundToInt())
                        }
                    }
                    var released = false
                    try {
                        adjustLevel(overSlop)
                        released = verticalDrag(dragStart.id) { change ->
                            adjustLevel(change.positionChange().y)
                            change.consume()
                        }
                    } finally {
                        if (released) {
                            showOverlayWithTimeout(overlayState, timeoutMs = 600L)
                        } else {
                            overlayState = PlayerGestureOverlay.None
                        }
                    }
                }
            }
    ) {
        content()
        hudOverlay(overlayState)
    }
}

private fun Activity.setPlayerBrightness(level: Float) {
    window.attributes = window.attributes.apply { screenBrightness = level }
}

private fun readBrightness(activity: Activity?, context: Context): Float {
    val windowBrightness = activity?.window?.attributes?.screenBrightness ?: -1f
    if (windowBrightness >= 0f) return windowBrightness
    return runCatching {
        Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f
    }.getOrDefault(0.5f)
}
