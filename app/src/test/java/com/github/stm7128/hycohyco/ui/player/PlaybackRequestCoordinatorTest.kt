package com.github.stm7128.hycohyco.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackRequestCoordinatorTest {

    @Test
    fun `動画切替や終了で旧再生チケットを即座に無効化する`() {
        val coordinator = PlaybackRequestCoordinator()
        val first = coordinator.beginPlayback(
            PlaybackStartRequest("sm1", forceOffline = true, initialPositionMs = 12_000L)
        )
        assertTrue(coordinator.isPlaybackCurrent(first))
        assertTrue(coordinator.isQualityCurrent(first))
        assertEquals("sm1", coordinator.retryRequest()?.videoId)

        val second = coordinator.beginPlayback(PlaybackStartRequest("sm2"))
        assertFalse(coordinator.isPlaybackCurrent(first))
        assertFalse(coordinator.isQualityCurrent(first))
        assertTrue(coordinator.isPlaybackCurrent(second))
        assertEquals("sm2", coordinator.retryRequest()?.videoId)

        coordinator.closePlayback()
        assertFalse(coordinator.isPlaybackCurrent(second))
        assertNull(coordinator.activeVideoId)
        assertNull(coordinator.retryRequest())
    }

    @Test
    fun `手動画質変更は初回HLSと先行画質変更のチケットを無効化する`() {
        val coordinator = PlaybackRequestCoordinator()
        val playTicket = coordinator.beginPlayback(PlaybackStartRequest("sm10"))
        val low = coordinator.beginQualityChange("sm10", "360p")
        assertNotNull(low)
        assertFalse(coordinator.isQualityCurrent(playTicket))
        assertTrue(coordinator.isPlaybackCurrent(playTicket))

        val high = coordinator.beginQualityChange("sm10", "1080p")!!
        assertFalse(coordinator.isQualityCurrent(low!!))
        assertTrue(coordinator.isQualityCurrent(high))

        // 別動画に対する画質変更は無視される
        assertNull(coordinator.beginQualityChange("sm999", "720p"))
    }
}
