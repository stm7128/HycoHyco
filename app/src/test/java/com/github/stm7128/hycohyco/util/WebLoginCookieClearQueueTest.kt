package com.github.stm7128.hycohyco.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WebLoginCookieClearQueueTest {

    @Test
    fun `単一消去は完了コールバック後に1回通知される`() {
        var pendingComplete: ((WebLoginCookieClearResult) -> Unit)? = null
        var startCount = 0
        val results = mutableListOf<WebLoginCookieClearResult>()
        val queue = WebLoginCookieClearQueue(
            startClear = { onComplete ->
                startCount++
                pendingComplete = onComplete
            },
        )

        queue.enqueue { results += it }
        assertEquals(1, startCount)
        assertTrue(results.isEmpty())

        pendingComplete?.invoke(WebLoginCookieClearResult.CLEARED)
        assertEquals(listOf(WebLoginCookieClearResult.CLEARED), results)
    }

    @Test
    fun `遅延消去中の再ログイン要求は前消去の完了後に再消去してから通知する`() {
        val pending = mutableListOf<(WebLoginCookieClearResult) -> Unit>()
        val events = mutableListOf<String>()
        val queue = WebLoginCookieClearQueue(
            startClear = { onComplete ->
                events.add("start-${pending.size + 1}")
                pending.add(onComplete)
            },
        )

        queue.enqueue { events.add("done-old:$it") }
        queue.enqueue { events.add("done-new:$it") }

        assertEquals(listOf("start-1"), events)

        pending[0](WebLoginCookieClearResult.COOKIES_REMAIN)
        assertEquals(listOf("start-1", "done-old:COOKIES_REMAIN", "start-2"), events)

        pending[1](WebLoginCookieClearResult.CLEARED)
        assertEquals(
            listOf("start-1", "done-old:COOKIES_REMAIN", "start-2", "done-new:CLEARED"),
            events,
        )
    }

    @Test
    fun `消去開始に失敗しても待機中コールバックを失敗通知で解放し次回要求で回復する`() {
        var failFirst = true
        var errorReported = false
        val firstResults = mutableListOf<WebLoginCookieClearResult>()
        val secondResults = mutableListOf<WebLoginCookieClearResult>()
        var pendingSecond: ((WebLoginCookieClearResult) -> Unit)? = null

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

        queue.enqueue { firstResults += it }
        assertTrue(errorReported)
        assertEquals(listOf(WebLoginCookieClearResult.START_FAILED), firstResults)

        queue.enqueue { secondResults += it }
        assertTrue(secondResults.isEmpty())
        pendingSecond?.invoke(WebLoginCookieClearResult.CLEARED)
        assertEquals(listOf(WebLoginCookieClearResult.CLEARED), secondResults)
    }

    @Test
    fun `元からCookieがない場合は正常扱いとし残留やflush失敗は停止扱いにする`() {
        val warnings = mutableListOf<String>()
        val results = mutableListOf<WebLoginCookieClearResult>()

        // 元から Cookie なし: removed=false でも残留なしなら CLEARED
        executeCookieManagerClear(
            removeAllCookies = { it(false) },
            flushCookies = {},
            hasCookies = { false },
            onComplete = { results += it },
            onWarning = { warnings += it },
        )
        // 残留あり: removed=true でも消去後に残っていたら COOKIES_REMAIN
        executeCookieManagerClear(
            removeAllCookies = { it(true) },
            flushCookies = {},
            hasCookies = { true },
            onComplete = { results += it },
            onWarning = { warnings += it },
        )
        // flush 失敗: 永続化未確認のため START_FAILED
        executeCookieManagerClear(
            removeAllCookies = { it(true) },
            flushCookies = { throw IllegalStateException("flush failed") },
            hasCookies = { false },
            onComplete = { results += it },
            onWarning = { warnings += it },
        )
        // hasCookies 確認失敗: 状態不明のため START_FAILED
        executeCookieManagerClear(
            removeAllCookies = { it(true) },
            flushCookies = {},
            hasCookies = { throw IllegalStateException("check failed") },
            onComplete = { results += it },
            onWarning = { warnings += it },
        )

        assertEquals(
            listOf(
                WebLoginCookieClearResult.CLEARED,
                WebLoginCookieClearResult.COOKIES_REMAIN,
                WebLoginCookieClearResult.START_FAILED,
                WebLoginCookieClearResult.START_FAILED,
            ),
            results,
        )
        assertEquals(3, warnings.size)
    }
}
