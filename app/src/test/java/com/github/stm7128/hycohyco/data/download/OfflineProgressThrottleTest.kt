package com.github.stm7128.hycohyco.data.download

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineProgressThrottleTest {
    @Test
    fun `前回の反映から500ミリ秒で小幅な進捗も反映する`() {
        val throttle = OfflineProgressThrottle(startedAtMs = 1_000L)

        assertFalse(throttle.shouldUpdate(4, 1_499L))
        assertTrue(throttle.shouldUpdate(4, 1_500L))
        assertFalse(throttle.shouldUpdate(5, 1_999L))
        assertTrue(throttle.shouldUpdate(5, 2_000L))
    }

    @Test
    fun `5ポイント進むたびに時間を待たずに反映する`() {
        val throttle = OfflineProgressThrottle(startedAtMs = 1_000L)

        assertFalse(throttle.shouldUpdate(4, 1_050L))
        assertTrue(throttle.shouldUpdate(5, 1_100L))
        assertFalse(throttle.shouldUpdate(9, 1_150L))
        assertTrue(throttle.shouldUpdate(10, 1_200L))
    }

    @Test
    fun `100パーセントは直ちに一度だけ反映する`() {
        val throttle = OfflineProgressThrottle(startedAtMs = 1_000L)

        assertTrue(throttle.shouldUpdate(96, 1_100L))
        assertFalse(throttle.shouldUpdate(96, 1_700L))
        assertTrue(throttle.shouldUpdate(100, 1_701L))
        assertFalse(throttle.shouldUpdate(100, 2_300L))
        assertFalse(throttle.shouldUpdate(99, 2_400L))
    }
}
