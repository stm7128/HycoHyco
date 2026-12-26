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

    @Test
    fun `1倍速から2倍速への切替と継続および復帰でワープや巻き戻りが起きない`() {
        var clock = DanmakuClockState(basePlayerPosMs = 0L, baseUptimeMs = 1_000L, lastSpeed = 1.0f)

        // 10秒間 1.0x で再生した直後に 2.0x へ切替
        clock = stepDanmakuClock(clock, actualPlayerPosMs = 10_000L, uptimeMs = 11_000L, playbackSpeed = 2.0f)
        assertEquals(10_000L, clock.positionMs)
        assertEquals(2.0f, clock.lastSpeed)

        // 2.0x で 16ms 刻みに 400ms 進んでも単調増加し巻き戻らない
        var prev = clock.positionMs
        for (step in 1..25) {
            val uptime = 11_000L + step * 16L
            val actualPos = 10_000L + step * 32L
            clock = stepDanmakuClock(clock, actualPlayerPosMs = actualPos, uptimeMs = uptime, playbackSpeed = 2.0f)
            assertEquals(actualPos, clock.positionMs)
            assert(clock.positionMs > prev)
            prev = clock.positionMs
        }

        // 指を離して 1.0x へ戻した瞬間も現在位置から連続する
        clock = stepDanmakuClock(clock, actualPlayerPosMs = 10_800L, uptimeMs = 11_400L, playbackSpeed = 1.0f)
        assertEquals(10_800L, clock.positionMs)
        clock = stepDanmakuClock(clock, actualPlayerPosMs = 10_816L, uptimeMs = 11_416L, playbackSpeed = 1.0f)
        assertEquals(10_816L, clock.positionMs)
    }

    @Test
    fun `実再生位置が300msを超えて乖離したシーク時は即座に追従する`() {
        val clock = DanmakuClockState(basePlayerPosMs = 5_000L, baseUptimeMs = 1_000L, lastSpeed = 2.0f)
        val afterSeek = stepDanmakuClock(clock, actualPlayerPosMs = 25_000L, uptimeMs = 1_016L, playbackSpeed = 2.0f)

        assertEquals(25_000L, afterSeek.positionMs)
        assertEquals(25_000L, afterSeek.basePlayerPosMs)
    }
}
