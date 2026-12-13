package com.github.stm7128.hycohyco.player

import androidx.media3.common.Player
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
