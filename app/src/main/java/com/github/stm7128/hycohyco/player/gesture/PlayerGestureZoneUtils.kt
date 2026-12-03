package com.github.stm7128.hycohyco.player.gesture

import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode

internal enum class VerticalSwipeAction {
    NONE,
    MINIMIZE_PLAYER,
    ENTER_FULLSCREEN,
    EXIT_FULLSCREEN
}

private const val CENTER_ZONE_START_RATIO = 0.30f
private const val CENTER_ZONE_END_RATIO = 0.70f

/**
 * ドラッグ開始位置が画面中央エリア（幅 30%〜70%）かどうかを判定する。
 * 中央エリアは縦⇔全画面の縦スワイプ専用とし、左右端の輝度・音量ドラッグと分離する。
 */
internal fun isCenterGestureZone(startX: Float, totalWidth: Float): Boolean {
    if (totalWidth <= 0f) return false
    return startX in (totalWidth * CENTER_ZONE_START_RATIO)..(totalWidth * CENTER_ZONE_END_RATIO)
}

/**
 * 輝度・音量の上下ドラッグを許可するかを判定する。
 */
internal fun isBrightnessVolumeDragAllowed(
    gestureMode: PlayerGestureMode,
    isFullscreen: Boolean,
    startX: Float,
    totalWidth: Float,
    isAboveSeekBar: Boolean
): Boolean {
    if (!isAboveSeekBar) return false
    val isModeEnabled = when (gestureMode) {
        PlayerGestureMode.ALWAYS -> true
        PlayerGestureMode.FULLSCREEN_ONLY -> isFullscreen
        PlayerGestureMode.DISABLED -> false
    }
    if (!isModeEnabled) return false
    return !isCenterGestureZone(startX = startX, totalWidth = totalWidth)
}

/**
 * 中央エリアまたは輝度・音量調整無効時の累積垂直ドラッグ量から全画面・最小化アクションを解決する。
 */
internal fun resolveVerticalSwipeAction(
    isFullscreen: Boolean,
    accumulatedDragPx: Float,
    thresholdPx: Float,
    hasMinimizeHandler: Boolean,
    hasFullscreenHandler: Boolean
): VerticalSwipeAction {
    if (thresholdPx <= 0f) return VerticalSwipeAction.NONE
    return if (!isFullscreen) {
        when {
            accumulatedDragPx > thresholdPx && hasMinimizeHandler -> VerticalSwipeAction.MINIMIZE_PLAYER
            accumulatedDragPx < -thresholdPx && hasFullscreenHandler -> VerticalSwipeAction.ENTER_FULLSCREEN
            else -> VerticalSwipeAction.NONE
        }
    } else {
        if (accumulatedDragPx > thresholdPx && hasFullscreenHandler) {
            VerticalSwipeAction.EXIT_FULLSCREEN
        } else {
            VerticalSwipeAction.NONE
        }
    }
}
