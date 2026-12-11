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
 * 縦方向ドラッグの開始 Y 座標が OS ステータスバー／ナビバー引き出し帯を避けた安全領域内か判定する。
 */
internal fun isInsidePlayerGestureSafeZone(
    startY: Float,
    totalHeight: Float,
    topDeadZonePx: Float,
    bottomDeadZonePx: Float
): Boolean {
    return startY >= topDeadZonePx && startY < totalHeight - bottomDeadZonePx
}

/**
 * ドラッグ開始位置が画面中央エリア（幅 30%〜70%）かどうかを判定する。
 * 中央エリアは縦⇔全画面の縦スワイプ専用とし、左右端の輝度・音量ドラッグと分離する。
 */
internal fun isCenterGestureZone(startX: Float, totalWidth: Float): Boolean {
    if (totalWidth <= 0f) return false
    return startX in (totalWidth * CENTER_ZONE_START_RATIO)..(totalWidth * CENTER_ZONE_END_RATIO)
}

/**
 * 中央縦スワイプ（全画面切替・最小化）の開始を許可するか判定する。
 */
internal fun isScreenSwipeAllowed(
    startX: Float,
    totalWidth: Float,
    isInGestureSafeZone: Boolean
): Boolean = isInGestureSafeZone && isCenterGestureZone(startX = startX, totalWidth = totalWidth)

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
 * 実行可能な方向の移動量を、符号付きのしきい値比で返す。
 */
internal fun verticalSwipeTravel(
    isFullscreen: Boolean,
    accumulatedDragPx: Float,
    thresholdPx: Float,
    hasMinimizeHandler: Boolean,
    hasFullscreenHandler: Boolean
): Float {
    if (thresholdPx <= 0f) return 0f
    val canSwipeDown = if (isFullscreen) hasFullscreenHandler else hasMinimizeHandler
    return when {
        accumulatedDragPx < 0f && !isFullscreen && hasFullscreenHandler -> accumulatedDragPx / thresholdPx
        accumulatedDragPx > 0f && canSwipeDown -> accumulatedDragPx / thresholdPx
        else -> 0f
    }
}

/** 指を離した時点の移動量がしきい値を超えた場合、画面切替を確定する。 */
internal fun resolveVerticalSwipeAction(
    isFullscreen: Boolean,
    accumulatedDragPx: Float,
    thresholdPx: Float,
    hasMinimizeHandler: Boolean,
    hasFullscreenHandler: Boolean
): VerticalSwipeAction {
    val travel = verticalSwipeTravel(
        isFullscreen, accumulatedDragPx, thresholdPx, hasMinimizeHandler, hasFullscreenHandler
    )
    return when {
        travel < -1f -> VerticalSwipeAction.ENTER_FULLSCREEN
        travel > 1f && isFullscreen -> VerticalSwipeAction.EXIT_FULLSCREEN
        travel > 1f -> VerticalSwipeAction.MINIMIZE_PLAYER
        else -> VerticalSwipeAction.NONE
    }
}
