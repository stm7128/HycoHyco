package com.github.stm7128.hycohyco.ui.player

import com.github.stm7128.hycohyco.player.model.PlaybackState
import org.junit.Assert.assertEquals
import org.junit.Test

class DanmakuPositionTest {
    @Test
    fun `一時停止中のシーク位置を古い補間値より優先する`() {
        val paused = PlaybackState.Ready(false, 1_000L, 60_000L, 60_000L)
        val seeked = paused.copy(currentPositionMs = 31_000L)

        assertEquals(1_000L, danmakuPositionMs(paused, 500L))
        assertEquals(31_000L, danmakuPositionMs(seeked, 500L))
    }

    @Test
    fun `再生中は弾幕にフレーム補間した位置を渡す`() {
        val playing = PlaybackState.Ready(true, 1_000L, 60_000L, 60_000L)

        assertEquals(1_100L, danmakuPositionMs(playing, 1_100L))
    }
}
