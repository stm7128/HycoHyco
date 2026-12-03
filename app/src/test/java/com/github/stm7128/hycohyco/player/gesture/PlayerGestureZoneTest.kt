package com.github.stm7128.hycohyco.player.gesture

import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 縦画面⇔全画面スワイプ領域・方向判定の純粋ロジック単体テスト
 */
class PlayerGestureZoneTest {

    @Test
    fun `中央30から70パーセントのみ中央ゾーンとして判定される`() {
        assertFalse(isCenterGestureZone(startX = 290f, totalWidth = 1000f))
        assertTrue(isCenterGestureZone(startX = 300f, totalWidth = 1000f))
        assertTrue(isCenterGestureZone(startX = 500f, totalWidth = 1000f))
        assertTrue(isCenterGestureZone(startX = 700f, totalWidth = 1000f))
        assertFalse(isCenterGestureZone(startX = 710f, totalWidth = 1000f))
    }

    @Test
    fun `全画面では左右端のみ輝度音量ドラッグを許可し中央では拒否する`() {
        assertTrue(
            isBrightnessVolumeDragAllowed(
                gestureMode = PlayerGestureMode.FULLSCREEN_ONLY,
                isFullscreen = true,
                startX = 150f,
                totalWidth = 1000f,
                isAboveSeekBar = true
            )
        )
        assertFalse(
            isBrightnessVolumeDragAllowed(
                gestureMode = PlayerGestureMode.FULLSCREEN_ONLY,
                isFullscreen = true,
                startX = 500f,
                totalWidth = 1000f,
                isAboveSeekBar = true
            )
        )
        assertTrue(
            isBrightnessVolumeDragAllowed(
                gestureMode = PlayerGestureMode.ALWAYS,
                isFullscreen = false,
                startX = 850f,
                totalWidth = 1000f,
                isAboveSeekBar = true
            )
        )
    }

    @Test
    fun `縦画面は上スワイプで全画面化・下スワイプで最小化し全画面は下スワイプで縦復帰する`() {
        assertEquals(
            VerticalSwipeAction.ENTER_FULLSCREEN,
            resolveVerticalSwipeAction(
                isFullscreen = false,
                accumulatedDragPx = -120f,
                thresholdPx = 90f,
                hasMinimizeHandler = true,
                hasFullscreenHandler = true
            )
        )
        assertEquals(
            VerticalSwipeAction.MINIMIZE_PLAYER,
            resolveVerticalSwipeAction(
                isFullscreen = false,
                accumulatedDragPx = 120f,
                thresholdPx = 90f,
                hasMinimizeHandler = true,
                hasFullscreenHandler = true
            )
        )
        assertEquals(
            VerticalSwipeAction.EXIT_FULLSCREEN,
            resolveVerticalSwipeAction(
                isFullscreen = true,
                accumulatedDragPx = 120f,
                thresholdPx = 90f,
                hasMinimizeHandler = true,
                hasFullscreenHandler = true
            )
        )
        assertEquals(
            VerticalSwipeAction.NONE,
            resolveVerticalSwipeAction(
                isFullscreen = true,
                accumulatedDragPx = -120f,
                thresholdPx = 90f,
                hasMinimizeHandler = true,
                hasFullscreenHandler = true
            )
        )
    }
}
