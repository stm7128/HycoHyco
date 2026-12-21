package com.github.stm7128.hycohyco.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WebLoginCookieClearQueueTest {

    @Test
    fun `単一消去は完了コールバック後に1回通知される`() {
        var pendingComplete: ((Boolean) -> Unit)? = null
        var startCount = 0
        var notified = 0
        val queue = WebLoginCookieClearQueue(
            startClear = { onComplete ->
                startCount++
                pendingComplete = onComplete
            },
        )

        queue.enqueue { notified++ }
        assertEquals(1, startCount)
        assertEquals(0, notified)

        pendingComplete?.invoke(true)
        assertEquals(1, notified)
    }

    @Test
    fun `遅延消去中の再ログイン要求は前消去の完了後に再消去してから通知する`() {
        val pending = mutableListOf<(Boolean) -> Unit>()
        val events = mutableListOf<String>()
        val queue = WebLoginCookieClearQueue(
            startClear = { onComplete ->
                events.add("start-${pending.size + 1}")
                pending.add(onComplete)
            },
        )

        queue.enqueue { events.add("done-old") }
        queue.enqueue { events.add("done-new") }

        assertEquals(listOf("start-1"), events)

        pending[0](true)
        assertEquals(listOf("start-1", "done-old", "start-2"), events)

        pending[1](true)
        assertEquals(listOf("start-1", "done-old", "start-2", "done-new"), events)
    }

    @Test
    fun `消去開始に失敗しても待機中コールバックを解放し次回要求で回復する`() {
        var failFirst = true
        var errorReported = false
        var firstNotified = false
        var secondNotified = false
        var pendingSecond: ((Boolean) -> Unit)? = null

        val queue = WebLoginCookieClearQueue(
            startClear = { onComplete ->
                if (failFirst) {
                    failFirst = false
                    throw IllegalStateException("cookie manager unavailable")
                }
                pendingSecond = onComplete
            },
            onStartError = { errorReported = true },
        )

        queue.enqueue { firstNotified = true }
        assertTrue(errorReported)
        assertTrue(firstNotified)

        queue.enqueue { secondNotified = true }
        assertFalse(secondNotified)
        pendingSecond?.invoke(true)
        assertTrue(secondNotified)
    }
}
