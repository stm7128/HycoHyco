package com.github.stm7128.hycohyco.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M68-2b の [PlaybackQueueBridge] 単体テスト（P01, P03, P15）。
 */
class PlaybackQueueBridgeTest {

    @Test
    fun `P01_キュー有効時に前後スキップ要求がハンドラへ委譲される`() {
        val bridge = PlaybackQueueBridge()
        val owner = Any()
        var prevCount = 0
        var nextCount = 0
        bridge.attachNavigator(
            owner = owner,
            onSkipPrevious = { prevCount++; true },
            onSkipNext = { nextCount++; true },
        )

        bridge.updateAvailability(
            owner = owner,
            availability = QueueSkipAvailability(
                isQueueActive = true,
                canSkipPrevious = true,
                canSkipNext = false,
            ),
        )

        assertTrue(bridge.requestSkipPrevious())
        assertFalse(bridge.requestSkipNext())
        assertEquals(1, prevCount)
        assertEquals(0, nextCount)
    }

    @Test
    fun `P03_別ownerからの更新と解除は無視され一致するownerのみ無効化できる`() {
        val bridge = PlaybackQueueBridge()
        val ownerA = Any()
        val ownerB = Any()
        bridge.attachNavigator(ownerA, onSkipPrevious = { true }, onSkipNext = { true })
        bridge.updateAvailability(
            owner = ownerA,
            availability = QueueSkipAvailability(isQueueActive = true, canSkipPrevious = true, canSkipNext = true),
        )

        bridge.updateAvailability(owner = ownerB, availability = QueueSkipAvailability())
        bridge.detachNavigator(owner = ownerB)
        assertTrue(bridge.availability.value.isQueueActive)
        assertTrue(bridge.requestSkipNext())

        bridge.detachNavigator(owner = ownerA)
        assertFalse(bridge.availability.value.isQueueActive)
        assertFalse(bridge.requestSkipNext())
    }

    @Test
    fun `P15_外部再生クリア後は残留キュー操作が拒否される`() {
        val bridge = PlaybackQueueBridge()
        val owner = Any()
        var skipped = false
        bridge.attachNavigator(owner, onSkipPrevious = { skipped = true; true }, onSkipNext = { skipped = true; true })
        bridge.updateAvailability(
            owner = owner,
            availability = QueueSkipAvailability(isQueueActive = true, canSkipPrevious = true, canSkipNext = true),
        )

        bridge.clearAvailabilityForExternalPlayback()

        assertFalse(bridge.availability.value.isQueueActive)
        assertFalse(bridge.requestSkipPrevious())
        assertFalse(bridge.requestSkipNext())
        assertFalse(skipped)
    }
}
