package com.github.stm7128.hycohyco.player

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M68-2b の [PlaybackQueueBridge] 単体テスト（P01, P03, P15）および所有権・並行更新回帰テスト。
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

    @Test
    fun `owner切替時に旧ownerの可否が引き継がれず旧ownerの更新と解除が無視される`() {
        val bridge = PlaybackQueueBridge()
        val ownerA = Any()
        val ownerB = Any()
        var ownerBCalled = false
        bridge.attachNavigator(ownerA, onSkipPrevious = { true }, onSkipNext = { true })
        bridge.updateAvailability(
            owner = ownerA,
            availability = QueueSkipAvailability(isQueueActive = true, canSkipPrevious = true, canSkipNext = true),
        )

        bridge.attachNavigator(
            owner = ownerB,
            onSkipPrevious = { false },
            onSkipNext = { ownerBCalled = true; true },
        )

        assertEquals(QueueSkipAvailability(), bridge.availability.value)
        bridge.updateAvailability(
            owner = ownerA,
            availability = QueueSkipAvailability(isQueueActive = true, canSkipPrevious = true, canSkipNext = true),
        )
        assertEquals(QueueSkipAvailability(), bridge.availability.value)

        bridge.detachNavigator(ownerA)
        bridge.updateAvailability(
            owner = ownerB,
            availability = QueueSkipAvailability(isQueueActive = true, canSkipPrevious = false, canSkipNext = true),
        )
        assertTrue(bridge.requestSkipNext())
        assertTrue(ownerBCalled)
    }

    @Test
    fun `updateAvailabilityとdetachNavigatorが並行実行されても解除後に有効状態が復活しない`() {
        val executor = Executors.newFixedThreadPool(2)
        try {
            val resurrected = AtomicBoolean(false)
            val active = QueueSkipAvailability(isQueueActive = true, canSkipPrevious = true, canSkipNext = true)
            repeat(CONCURRENT_ITERATIONS) {
                val bridge = PlaybackQueueBridge()
                val owner = Any()
                bridge.attachNavigator(owner, onSkipPrevious = { true }, onSkipNext = { true })
                val ready = CountDownLatch(2)
                val go = CountDownLatch(1)

                val updater = executor.submit {
                    ready.countDown()
                    go.await()
                    repeat(UPDATES_PER_ITERATION) {
                        bridge.updateAvailability(owner, active)
                    }
                }
                val detacher = executor.submit {
                    ready.countDown()
                    go.await()
                    bridge.detachNavigator(owner)
                }

                ready.await(5, TimeUnit.SECONDS)
                go.countDown()
                updater.get(5, TimeUnit.SECONDS)
                detacher.get(5, TimeUnit.SECONDS)

                if (bridge.availability.value.isQueueActive) {
                    resurrected.set(true)
                }
            }
            assertFalse("detachNavigator 完了後に旧 owner の可否が復活してはいけません", resurrected.get())
        } finally {
            executor.shutdownNow()
        }
    }

    private companion object {
        const val CONCURRENT_ITERATIONS = 500
        const val UPDATES_PER_ITERATION = 50
    }
}
