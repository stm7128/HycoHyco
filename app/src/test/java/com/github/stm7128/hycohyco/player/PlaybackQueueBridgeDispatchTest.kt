package com.github.stm7128.hycohyco.player

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M74-F1a（R01・R02）：[PlaybackQueueBridge] の外部再生抑止・要求世代検証・
 * スキップ可否とハンドラ取得の原子的整合性・再入耐性の回帰テスト。
 */
class PlaybackQueueBridgeDispatchTest {

    @Test
    fun `外部再生クリア後は同じownerから異なる有効可否が通知されても復活しない`() {
        val bridge = PlaybackQueueBridge()
        val owner = Any()
        var skipCount = 0
        bridge.attachNavigator(owner, onSkipPrevious = { skipCount++; true }, onSkipNext = { skipCount++; true })
        bridge.updateAvailability(owner, ACTIVE_BOTH)

        bridge.clearAvailabilityForExternalPlayback()
        bridge.updateAvailability(owner, ACTIVE_NEXT_ONLY)
        bridge.updateAvailability(owner, ACTIVE_PREV_ONLY)
        bridge.updateAvailability(owner, ACTIVE_BOTH)

        assertEquals(QueueSkipAvailability(), bridge.availability.value)
        assertFalse(bridge.isOwnerActive(owner))
        assertFalse(bridge.requestSkipPrevious())
        assertFalse(bridge.requestSkipNext())
        assertEquals(0, skipCount)
    }

    @Test
    fun `古い通常再生世代のactivateAvailabilityは外部クリア後や所有者交代後に拒否される`() {
        val bridge = PlaybackQueueBridge()
        val ownerA = Any()
        val ownerB = Any()
        bridge.attachNavigator(ownerA, onSkipPrevious = { true }, onSkipNext = { true })

        val staleEpoch = bridge.beginOwnerPlayback(ownerA)
        bridge.clearAvailabilityForExternalPlayback()

        assertFalse(bridge.activateAvailability(ownerA, ACTIVE_BOTH, staleEpoch))
        assertEquals(QueueSkipAvailability(), bridge.availability.value)
        assertFalse(bridge.isOwnerActive(ownerA))

        // 同じ owner が新たに通常再生を開始すると同一可否でも再有効化できる
        val resumedEpoch = bridge.beginOwnerPlayback(ownerA)
        assertTrue(bridge.activateAvailability(ownerA, ACTIVE_BOTH, resumedEpoch))
        assertEquals(ACTIVE_BOTH, bridge.availability.value)
        assertTrue(bridge.isOwnerActive(ownerA))

        // 所有者が B に切り替わると A の旧世代および通常更新は無視される
        val epochBeforeSwitch = bridge.beginOwnerPlayback(ownerA)
        bridge.attachNavigator(ownerB, onSkipPrevious = { false }, onSkipNext = { true })
        assertFalse(bridge.activateAvailability(ownerA, ACTIVE_BOTH, epochBeforeSwitch))
        bridge.updateAvailability(ownerA, ACTIVE_BOTH)
        assertEquals(QueueSkipAvailability(), bridge.availability.value)
        assertFalse(bridge.isOwnerActive(ownerA))
        assertTrue(bridge.isOwnerActive(ownerB))
    }

    @Test
    fun `未登録ownerはbeginOwnerPlaybackで無効トークンを受け取る`() {
        val bridge = PlaybackQueueBridge()
        val ownerA = Any()
        val ownerB = Any()
        bridge.attachNavigator(ownerA, onSkipPrevious = { true }, onSkipNext = { true })

        val invalidToken = bridge.beginOwnerPlayback(ownerB)
        assertEquals(PlaybackQueueBridge.INVALID_PLAYBACK_EPOCH, invalidToken)
        assertFalse(bridge.activateAvailability(ownerB, ACTIVE_BOTH, invalidToken))
        assertEquals(QueueSkipAvailability(), bridge.availability.value)
    }

    @Test
    fun `所有者交代直後の前後操作では可否が無効な新ownerのハンドラは呼ばれない`() {
        val bridge = PlaybackQueueBridge()
        val ownerA = Any()
        val ownerB = Any()
        val ownerBCalls = AtomicInteger(0)

        bridge.attachNavigator(ownerA, onSkipPrevious = { true }, onSkipNext = { true })
        bridge.updateAvailability(ownerA, ACTIVE_BOTH)

        bridge.attachNavigator(
            owner = ownerB,
            onSkipPrevious = { ownerBCalls.incrementAndGet(); true },
            onSkipNext = { ownerBCalls.incrementAndGet(); true },
        )

        assertFalse(bridge.requestSkipPrevious())
        assertFalse(bridge.requestSkipNext())
        assertEquals(0, ownerBCalls.get())
    }

    @Test
    fun `非対称な前後可否が正しく判定される`() {
        val bridge = PlaybackQueueBridge()
        val owner = Any()
        val prevCalls = AtomicInteger(0)
        val nextCalls = AtomicInteger(0)
        bridge.attachNavigator(
            owner = owner,
            onSkipPrevious = { prevCalls.incrementAndGet(); true },
            onSkipNext = { nextCalls.incrementAndGet(); true },
        )

        bridge.updateAvailability(owner, ACTIVE_PREV_ONLY)
        assertTrue(bridge.requestSkipPrevious())
        assertFalse(bridge.requestSkipNext())

        bridge.updateAvailability(owner, ACTIVE_NEXT_ONLY)
        assertFalse(bridge.requestSkipPrevious())
        assertTrue(bridge.requestSkipNext())

        assertEquals(1, prevCalls.get())
        assertEquals(1, nextCalls.get())
    }

    @Test
    fun `スキップハンドラ内からBridge状態を更新してもデッドロックしない`() {
        val bridge = PlaybackQueueBridge()
        val owner = Any()
        bridge.attachNavigator(
            owner = owner,
            onSkipPrevious = {
                bridge.updateAvailability(owner, QueueSkipAvailability())
                true
            },
            onSkipNext = {
                bridge.updateAvailability(owner, ACTIVE_PREV_ONLY)
                true
            },
        )
        bridge.updateAvailability(owner, ACTIVE_NEXT_ONLY)

        assertTrue(bridge.requestSkipNext())
        assertEquals(ACTIVE_PREV_ONLY, bridge.availability.value)
        assertTrue(bridge.requestSkipPrevious())
        assertEquals(QueueSkipAvailability(), bridge.availability.value)
        assertFalse(bridge.requestSkipPrevious())
    }

    @Test
    fun `ownerAからownerBへの切替とスキップ要求が並行実行されても可否無効なBは呼ばれない`() {
        val executor = Executors.newFixedThreadPool(2)
        try {
            val invalidOwnerBCall = AtomicBoolean(false)
            val ownerBCalls = AtomicInteger(0)
            repeat(CONCURRENT_ITERATIONS) {
                val bridge = PlaybackQueueBridge()
                val ownerA = Any()
                val ownerB = Any()
                bridge.attachNavigator(ownerA, onSkipPrevious = { true }, onSkipNext = { true })
                bridge.updateAvailability(ownerA, ACTIVE_BOTH)
                ownerBCalls.set(0)

                val ready = CountDownLatch(2)
                val go = CountDownLatch(1)
                val switcher = executor.submit {
                    ready.countDown()
                    go.await()
                    bridge.attachNavigator(
                        owner = ownerB,
                        onSkipPrevious = {
                            ownerBCalls.incrementAndGet()
                            invalidOwnerBCall.set(true)
                            true
                        },
                        onSkipNext = {
                            ownerBCalls.incrementAndGet()
                            invalidOwnerBCall.set(true)
                            true
                        },
                    )
                }
                val skipper = executor.submit {
                    ready.countDown()
                    go.await()
                    repeat(SKIPS_PER_ITERATION) {
                        bridge.requestSkipPrevious()
                        bridge.requestSkipNext()
                    }
                }

                ready.await(5, TimeUnit.SECONDS)
                go.countDown()
                switcher.get(5, TimeUnit.SECONDS)
                skipper.get(5, TimeUnit.SECONDS)
            }
            assertFalse("可否が無効な新 ownerB のハンドラが呼ばれてはいけません", invalidOwnerBCall.get())
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun `detachNavigatorとスキップ要求が並行実行されても例外や不整合が起きない`() {
        val executor = Executors.newFixedThreadPool(2)
        try {
            val activeAfterDetach = AtomicBoolean(false)
            repeat(CONCURRENT_ITERATIONS) {
                val bridge = PlaybackQueueBridge()
                val owner = Any()
                val detachCompleted = AtomicBoolean(false)
                bridge.attachNavigator(
                    owner = owner,
                    onSkipPrevious = {
                        if (detachCompleted.get() && bridge.isOwnerActive(owner)) {
                            activeAfterDetach.set(true)
                        }
                        true
                    },
                    onSkipNext = {
                        if (detachCompleted.get() && bridge.isOwnerActive(owner)) {
                            activeAfterDetach.set(true)
                        }
                        true
                    },
                )
                bridge.updateAvailability(owner, ACTIVE_BOTH)

                val ready = CountDownLatch(2)
                val go = CountDownLatch(1)
                val detacher = executor.submit {
                    ready.countDown()
                    go.await()
                    bridge.detachNavigator(owner)
                    detachCompleted.set(true)
                }
                val skipper = executor.submit {
                    ready.countDown()
                    go.await()
                    repeat(SKIPS_PER_ITERATION) {
                        bridge.requestSkipPrevious()
                        bridge.requestSkipNext()
                    }
                }

                ready.await(5, TimeUnit.SECONDS)
                go.countDown()
                detacher.get(5, TimeUnit.SECONDS)
                skipper.get(5, TimeUnit.SECONDS)
                assertFalse(bridge.isOwnerActive(owner))
                assertEquals(QueueSkipAvailability(), bridge.availability.value)
                assertFalse(bridge.requestSkipPrevious())
                assertFalse(bridge.requestSkipNext())
            }
            assertFalse("detachNavigator 完了後に owner が active になってはいけません", activeAfterDetach.get())
        } finally {
            executor.shutdownNow()
        }
    }

    private companion object {
        val ACTIVE_BOTH = QueueSkipAvailability(isQueueActive = true, canSkipPrevious = true, canSkipNext = true)
        val ACTIVE_PREV_ONLY = QueueSkipAvailability(isQueueActive = true, canSkipPrevious = true, canSkipNext = false)
        val ACTIVE_NEXT_ONLY = QueueSkipAvailability(isQueueActive = true, canSkipPrevious = false, canSkipNext = true)
        const val CONCURRENT_ITERATIONS = 400
        const val SKIPS_PER_ITERATION = 20
    }
}
