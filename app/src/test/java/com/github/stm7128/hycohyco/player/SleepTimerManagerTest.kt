package com.github.stm7128.hycohyco.player

import androidx.media3.common.Player
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SleepTimerManagerTest {

    @Test
    fun `動画終了時タイマーは通常終了で一時停止し停止フラグを1回だけ通知する`() {
        var pauseCount = 0
        val manager = SleepTimerManager(
            pausePlaybackAction = { pauseCount++ },
            mainDispatcher = Dispatchers.Unconfined,
        )

        manager.setTimer(SleepTimerMode.END_OF_VIDEO)
        manager.onVideoEnded()

        assertEquals(1, pauseCount)
        assertEquals(SleepTimerMode.OFF, manager.currentMode.value)
        assertTrue(manager.consumePendingVideoEndStop())
        assertFalse(manager.consumePendingVideoEndStop())
    }

    @Test
    fun `動画終了時タイマーは単曲リピート周回でも一時停止し未消費フラグを残さない`() {
        var pauseCount = 0
        val manager = SleepTimerManager(
            pausePlaybackAction = { pauseCount++ },
            mainDispatcher = Dispatchers.Unconfined,
        )

        manager.setTimer(SleepTimerMode.END_OF_VIDEO)
        manager.onRepeatCycleEnded()

        assertEquals(1, pauseCount)
        assertEquals(SleepTimerMode.OFF, manager.currentMode.value)
        assertFalse(manager.consumePendingVideoEndStop())

        // リピート停止後にタイマーOFFで通常終了しても、前回の停止フラグが誤爆しないこと。
        manager.onVideoEnded()
        assertEquals(1, pauseCount)
        assertFalse(manager.consumePendingVideoEndStop())
    }

    @Test
    fun `OFFや時間指定タイマー設定中のリピート周回では一時停止しない`() {
        var pauseCount = 0
        val manager = SleepTimerManager(
            pausePlaybackAction = { pauseCount++ },
            mainDispatcher = Dispatchers.Unconfined,
            elapsedRealtimeMs = { 0L },
        )

        manager.onRepeatCycleEnded()
        assertEquals(0, pauseCount)

        manager.setTimer(SleepTimerMode.MIN_15)
        manager.onRepeatCycleEnded()
        assertEquals(0, pauseCount)
        assertEquals(SleepTimerMode.MIN_15, manager.currentMode.value)
        manager.cancelTimer()
    }

    @Test
    fun `リピート遷移通知判定はREPEAT理由のみtrueを返す`() {
        assertTrue(shouldNotifyRepeatSleepTimer(Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT))
        assertFalse(shouldNotifyRepeatSleepTimer(Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED))
        assertFalse(shouldNotifyRepeatSleepTimer(Player.MEDIA_ITEM_TRANSITION_REASON_SEEK))
        assertFalse(shouldNotifyRepeatSleepTimer(Player.MEDIA_ITEM_TRANSITION_REASON_AUTO))
    }

    @Test
    fun `45分プリセットとカスタム分数クランプと180分上限延長が正しく動作する`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var lastVolume = 1.0f
        val manager = SleepTimerManager(
            pausePlaybackAction = {},
            setVolumeAction = { lastVolume = it },
            mainDispatcher = dispatcher,
            elapsedRealtimeMs = { testScheduler.currentTime },
        )

        manager.setTimer(SleepTimerMode.MIN_45)
        assertEquals(SleepTimerMode.MIN_45, manager.currentMode.value)
        assertEquals(45 * 60, manager.remainingSeconds.value)

        manager.setCustomMinutes(0)
        assertEquals(SleepTimerMode.CUSTOM, manager.currentMode.value)
        assertEquals(SleepTimerManager.MIN_CUSTOM_MINUTES * 60, manager.remainingSeconds.value)

        manager.setCustomMinutes(999)
        assertEquals(SleepTimerManager.MAX_CUSTOM_MINUTES * 60, manager.remainingSeconds.value)

        manager.setCustomMinutes(175)
        manager.extendMinutes(10)
        assertEquals(SleepTimerManager.MAX_CUSTOM_MINUTES * 60, manager.remainingSeconds.value)
        assertEquals(1.0f, lastVolume, 0.001f)

        manager.cancelTimer()
        assertNull(manager.remainingSeconds.value)
        manager.extendMinutes(10)
        assertEquals(SleepTimerMode.OFF, manager.currentMode.value)
        assertNull(manager.remainingSeconds.value)
    }

    @Test
    fun `終了直前10秒で線形フェードアウトし停止直後と解除時と動画終了時に音量1へ復元する`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var pauseCount = 0
        val volumes = mutableListOf<Float>()
        val manager = SleepTimerManager(
            pausePlaybackAction = { pauseCount++ },
            setVolumeAction = { volumes.add(it) },
            mainDispatcher = dispatcher,
            elapsedRealtimeMs = { testScheduler.currentTime },
        )

        manager.setCustomMinutes(1)
        advanceTimeBy(50_000L)
        runCurrent()
        assertEquals(10, manager.remainingSeconds.value)
        assertEquals(1.0f, volumes.last(), 0.001f)

        advanceTimeBy(5_000L)
        runCurrent()
        assertEquals(5, manager.remainingSeconds.value)
        assertEquals(0.5f, volumes.last(), 0.001f)

        // フェードアウト中の +10 分延長で即座に 1.0f へ戻ること
        manager.extendMinutes(10)
        assertEquals(1.0f, volumes.last(), 0.001f)
        assertEquals(605, manager.remainingSeconds.value)

        // 満了まで進めて一時停止直後に 1.0f へ復元されること
        volumes.clear()
        advanceTimeBy(605_000L)
        runCurrent()
        assertEquals(1, pauseCount)
        assertEquals(SleepTimerMode.OFF, manager.currentMode.value)
        assertNull(manager.remainingSeconds.value)
        assertTrue(volumes.contains(0.1f))
        assertEquals(1.0f, volumes.last(), 0.001f)

        // END_OF_VIDEO 停止時・解除時にも 1.0f が復元されること
        volumes.clear()
        manager.setTimer(SleepTimerMode.END_OF_VIDEO)
        assertEquals(1.0f, volumes.last(), 0.001f)
        manager.onVideoEnded()
        assertEquals(2, pauseCount)
        assertEquals(1.0f, volumes.last(), 0.001f)

        volumes.clear()
        manager.setTimer(SleepTimerMode.END_OF_VIDEO)
        manager.onRepeatCycleEnded()
        assertEquals(3, pauseCount)
        assertEquals(1.0f, volumes.last(), 0.001f)

        volumes.clear()
        manager.setCustomMinutes(1)
        advanceTimeBy(55_000L)
        runCurrent()
        assertEquals(0.5f, volumes.last(), 0.001f)
        manager.cancelTimer()
        assertEquals(1.0f, volumes.last(), 0.001f)
    }

    @Test
    fun `フェードアウト中のEND_OF_VIDEO切替と再設定で音量1が復元される`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val volumes = mutableListOf<Float>()
        val manager = SleepTimerManager(
            pausePlaybackAction = {},
            setVolumeAction = { volumes.add(it) },
            mainDispatcher = dispatcher,
            elapsedRealtimeMs = { testScheduler.currentTime },
        )

        manager.setCustomMinutes(1)
        advanceTimeBy(55_000L)
        runCurrent()
        assertEquals(0.5f, volumes.last(), 0.001f)

        manager.setTimer(SleepTimerMode.END_OF_VIDEO)
        assertEquals(SleepTimerMode.END_OF_VIDEO, manager.currentMode.value)
        assertNull(manager.remainingSeconds.value)
        assertEquals(1.0f, volumes.last(), 0.001f)

        manager.setTimer(SleepTimerMode.MIN_15)
        advanceTimeBy(14 * 60_000L + 56_000L)
        runCurrent()
        assertEquals(0.4f, volumes.last(), 0.001f)

        manager.setTimer(SleepTimerMode.MIN_30)
        assertEquals(SleepTimerMode.MIN_30, manager.currentMode.value)
        assertEquals(30 * 60, manager.remainingSeconds.value)
        assertEquals(1.0f, volumes.last(), 0.001f)
        manager.cancelTimer()
    }

    @Test
    fun `extendMinutesは0以下を無視しプリセット延長時はCUSTOMモードへ切り替える`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val manager = SleepTimerManager(
            pausePlaybackAction = {},
            setVolumeAction = {},
            mainDispatcher = dispatcher,
            elapsedRealtimeMs = { testScheduler.currentTime },
        )

        manager.setTimer(SleepTimerMode.MIN_15)
        assertEquals(SleepTimerMode.MIN_15, manager.currentMode.value)
        assertEquals(15 * 60, manager.remainingSeconds.value)

        manager.extendMinutes(0)
        assertEquals(SleepTimerMode.MIN_15, manager.currentMode.value)
        assertEquals(15 * 60, manager.remainingSeconds.value)

        manager.extendMinutes(-5)
        assertEquals(SleepTimerMode.MIN_15, manager.currentMode.value)
        assertEquals(15 * 60, manager.remainingSeconds.value)

        manager.extendMinutes(10)
        assertEquals(SleepTimerMode.CUSTOM, manager.currentMode.value)
        assertEquals(25 * 60, manager.remainingSeconds.value)
        manager.cancelTimer()
    }

    @Test
    fun `単調時計が進行した際に終了予定時刻基準でドリフトせず満了する`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var monotonicMs = 1_000L
        var paused = 0
        val manager = SleepTimerManager(
            pausePlaybackAction = { paused++ },
            setVolumeAction = {},
            mainDispatcher = dispatcher,
            elapsedRealtimeMs = { monotonicMs },
        )

        manager.setCustomMinutes(1)
        monotonicMs += 59_500L
        advanceTimeBy(1_000L)
        runCurrent()
        assertEquals(1, manager.remainingSeconds.value)
        assertEquals(0, paused)

        monotonicMs += 1_000L
        advanceTimeBy(1_000L)
        runCurrent()
        assertEquals(1, paused)
        assertEquals(SleepTimerMode.OFF, manager.currentMode.value)
        assertNull(manager.remainingSeconds.value)
    }
}
