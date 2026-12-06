package com.github.stm7128.hycohyco.player.gesture

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.provider.Settings
import android.view.WindowManager
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 画面ジェスチャー（輝度・音量・ダブルタップシーク・長押し倍速）を検知・処理するオーバーレイコンテナ
 */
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
    val coroutineScope = rememberCoroutineScope()
    var hideJob by remember { mutableStateOf<Job?>(null) }
    var overlayState by remember { mutableStateOf<PlayerGestureOverlay>(PlayerGestureOverlay.None) }

    // 長押し2倍速状態管理 (通常タップでの 1.0x リセット防止 & 前の再生速度退避)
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
    val latestSystemTopPx by rememberUpdatedState(systemEdgeInsets.getTop(density).toFloat())
    val latestSystemBottomPx by rememberUpdatedState(systemEdgeInsets.getBottom(density).toFloat())

    fun releaseLongPress2x() {
        if (isLongPress2xActive) {
            isLongPress2xActive = false
            latestOnSpeedChange(speedBeforeLongPress)
            if (overlayState is PlayerGestureOverlay.Speed2x) {
                overlayState = PlayerGestureOverlay.None
            }
        }
    }

    // 画面離脱時に画面輝度オーバーライドと長押し倍速状態を確実に解除
    DisposableEffect(Unit) {
        onDispose {
            releaseLongPress2x()
            activity?.let { act ->
                val lp = act.window.attributes
                lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                act.window.attributes = lp
            }
        }
    }

    // ドラッグ中の初期値保持
    var initialBrightness by remember { mutableFloatStateOf(0.5f) }
    var initialVolume by remember { mutableFloatStateOf(0f) }
    var dragStartX by remember { mutableFloatStateOf(0f) }
    var isDragAllowed by remember { mutableStateOf(false) }
    var isScreenSwipeAllowed by remember { mutableStateOf(false) }
    var verticalDragAccumulator by remember { mutableFloatStateOf(0f) }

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
            // 1. タップ・ダブルタップ・長押し検知
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { latestOnToggleControls() },
                    onDoubleTap = { offset ->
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
            // 2. 上下ドラッグ（左右端: 輝度・音量 / 中央 30%〜70% 等: 縦⇔全画面・最小化スワイプ）検知
            .pointerInput(gestureMode, isFullscreen) {
                val swipeThresholdPx = with(density) { 45.dp.toPx() }
                detectVerticalDragGestures(
                    onDragStart = { offset ->
                        verticalDragAccumulator = 0f
                        if (isLongPress2xActive) {
                            isDragAllowed = false
                            isScreenSwipeAllowed = false
                            return@detectVerticalDragGestures
                        }
                        val minTopDeadZonePx = with(density) {
                            if (isFullscreen) 48.dp.toPx() else 28.dp.toPx()
                        }
                        val topDeadZonePx = maxOf(minTopDeadZonePx, latestSystemTopPx)
                        val minBottomDeadZonePx = with(density) {
                            if (isFullscreen) 44.dp.toPx() else 28.dp.toPx()
                        }
                        val bottomDeadZonePx = maxOf(
                            minBottomDeadZonePx,
                            latestSystemBottomPx,
                            size.height * 0.22f
                        )
                        val isInGestureSafeZone = isInsidePlayerGestureSafeZone(
                            startY = offset.y,
                            totalHeight = size.height.toFloat(),
                            topDeadZonePx = topDeadZonePx,
                            bottomDeadZonePx = bottomDeadZonePx
                        )
                        val widthPx = size.width.toFloat()
                        isDragAllowed = isBrightnessVolumeDragAllowed(
                            gestureMode = gestureMode,
                            isFullscreen = isFullscreen,
                            startX = offset.x,
                            totalWidth = widthPx,
                            isAboveSeekBar = isInGestureSafeZone
                        )
                        isScreenSwipeAllowed = isScreenSwipeAllowed(
                            startX = offset.x,
                            totalWidth = widthPx,
                            isInGestureSafeZone = isInGestureSafeZone
                        ) && !isDragAllowed

                        if (!isDragAllowed) return@detectVerticalDragGestures

                        dragStartX = offset.x
                        val currentWindowBrightness = activity?.window?.attributes?.screenBrightness ?: -1f
                        initialBrightness = if (currentWindowBrightness >= 0f) {
                            currentWindowBrightness
                        } else {
                            runCatching {
                                Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / 255f
                            }.getOrDefault(0.5f)
                        }

                        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).toFloat()
                        val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat()
                        initialVolume = (curVol / maxVol.coerceAtLeast(1f)).coerceIn(0f, 1f)
                    },
                    onDragEnd = {
                        verticalDragAccumulator = 0f
                        if (isDragAllowed) {
                            showOverlayWithTimeout(overlayState, timeoutMs = 600L)
                        }
                        isDragAllowed = false
                        isScreenSwipeAllowed = false
                    },
                    onDragCancel = {
                        verticalDragAccumulator = 0f
                        overlayState = PlayerGestureOverlay.None
                        isDragAllowed = false
                        isScreenSwipeAllowed = false
                    },
                    onVerticalDrag = { change, dragAmount ->
                        if (isLongPress2xActive) return@detectVerticalDragGestures
                        if (isScreenSwipeAllowed) {
                            verticalDragAccumulator += dragAmount
                            when (
                                resolveVerticalSwipeAction(
                                    isFullscreen = isFullscreen,
                                    accumulatedDragPx = verticalDragAccumulator,
                                    thresholdPx = swipeThresholdPx,
                                    hasMinimizeHandler = latestOnMinimize != null,
                                    hasFullscreenHandler = latestOnToggleFullscreen != null
                                )
                            ) {
                                VerticalSwipeAction.MINIMIZE_PLAYER -> {
                                    change.consume()
                                    verticalDragAccumulator = 0f
                                    isScreenSwipeAllowed = false
                                    overlayState = PlayerGestureOverlay.None
                                    latestOnMinimize?.invoke()
                                    return@detectVerticalDragGestures
                                }
                                VerticalSwipeAction.ENTER_FULLSCREEN,
                                VerticalSwipeAction.EXIT_FULLSCREEN -> {
                                    change.consume()
                                    verticalDragAccumulator = 0f
                                    isScreenSwipeAllowed = false
                                    overlayState = PlayerGestureOverlay.None
                                    latestOnToggleFullscreen?.invoke()
                                    return@detectVerticalDragGestures
                                }
                                VerticalSwipeAction.NONE -> {
                                    change.consume()
                                    return@detectVerticalDragGestures
                                }
                            }
                        }

                        if (!isDragAllowed) return@detectVerticalDragGestures

                        change.consume()
                        val isLeftSide = dragStartX < size.width / 2f
                        val deltaRatio = -dragAmount / (size.height * 0.75f)

                        if (isLeftSide) {
                            val newBrightness = (initialBrightness + deltaRatio).coerceIn(0.01f, 1.0f)
                            initialBrightness = newBrightness
                            activity?.let { act ->
                                val lp = act.window.attributes
                                lp.screenBrightness = newBrightness
                                act.window.attributes = lp
                            }
                            overlayState = PlayerGestureOverlay.Brightness((newBrightness * 100).roundToInt())
                        } else {
                            val newVolume = (initialVolume + deltaRatio).coerceIn(0f, 1f)
                            initialVolume = newVolume
                            val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                            val targetVol = (newVolume * maxVol).roundToInt().coerceIn(0, maxVol)
                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
                            overlayState = PlayerGestureOverlay.Volume((newVolume * 100).roundToInt())
                        }
                    }
                )
            }
    ) {
        content()

        // ジェスチャーフィードバック HUD スロット
        hudOverlay(overlayState)
    }
}
