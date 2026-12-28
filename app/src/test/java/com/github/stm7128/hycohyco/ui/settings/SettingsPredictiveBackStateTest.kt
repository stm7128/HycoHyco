package com.github.stm7128.hycohyco.ui.settings

import androidx.activity.BackEventCompat
import androidx.compose.runtime.MonotonicFrameClock
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [SettingsPredictiveBackState] の進行度クランプ・スワイプ端保持・ジェスチャー判定・リセットの単体テスト。
 */
class SettingsPredictiveBackStateTest {

    private class SteppingMonotonicFrameClock(
        private val stepNanos: Long = 16_000_000L,
    ) : MonotonicFrameClock {
        private var currentNanos = 0L

        override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R {
            currentNanos += stepNanos
            return onFrame(currentNanos)
        }
    }

    @Test
    fun initialStateIsIdleAtZeroOnLeftEdge() {
        val state = SettingsPredictiveBackState()
        assertEquals(0f, state.progress.value, 0.0001f)
        assertEquals(BackEventCompat.EDGE_LEFT, state.swipeEdge)
        assertFalse(state.isGesturing)
    }

    @Test
    fun updateClampsProgressAndTracksSwipeEdgeAndGesturingThreshold() = runTest {
        val state = SettingsPredictiveBackState()

        state.update(value = -0.4f, edge = BackEventCompat.EDGE_RIGHT)
        assertEquals(0f, state.progress.value, 0.0001f)
        assertEquals(BackEventCompat.EDGE_RIGHT, state.swipeEdge)
        assertFalse(state.isGesturing)

        state.update(value = 0.0005f, edge = BackEventCompat.EDGE_RIGHT)
        assertEquals(0.0005f, state.progress.value, 0.0001f)
        assertFalse(state.isGesturing)

        state.update(value = 0.002f, edge = BackEventCompat.EDGE_LEFT)
        assertEquals(0.002f, state.progress.value, 0.0001f)
        assertEquals(BackEventCompat.EDGE_LEFT, state.swipeEdge)
        assertTrue(state.isGesturing)

        state.update(value = 0.48f, edge = BackEventCompat.EDGE_RIGHT)
        assertEquals(0.48f, state.progress.value, 0.0001f)
        assertEquals(BackEventCompat.EDGE_RIGHT, state.swipeEdge)
        assertTrue(state.isGesturing)

        state.update(value = 1.75f, edge = BackEventCompat.EDGE_LEFT)
        assertEquals(1f, state.progress.value, 0.0001f)
        assertEquals(BackEventCompat.EDGE_LEFT, state.swipeEdge)
        assertTrue(state.isGesturing)
    }

    @Test
    fun snapResetImmediatelyClearsProgressAndGesturingFlag() = runTest {
        val state = SettingsPredictiveBackState()
        state.update(value = 0.72f, edge = BackEventCompat.EDGE_RIGHT)
        assertTrue(state.isGesturing)

        state.snapReset()
        assertEquals(0f, state.progress.value, 0.0001f)
        assertFalse(state.isGesturing)
        // スワイプ端の記録自体は最後のイベント端を保持して差し支えないが progress は 0 に戻る
        assertEquals(BackEventCompat.EDGE_RIGHT, state.swipeEdge)
    }

    @Test
    fun resetAnimatesProgressBackToZeroWithFrameClock() = runTest {
        val state = SettingsPredictiveBackState()
        state.update(value = 0.65f, edge = BackEventCompat.EDGE_LEFT)
        assertTrue(state.isGesturing)

        withContext(SteppingMonotonicFrameClock()) {
            state.reset()
        }

        assertEquals(0f, state.progress.value, 0.0001f)
        assertFalse(state.isGesturing)
    }
}
