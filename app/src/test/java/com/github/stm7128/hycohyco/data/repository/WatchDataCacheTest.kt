package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.data.model.WatchDataDto
import com.github.stm7128.hycohyco.data.model.WatchResponseRootDto
import com.github.stm7128.hycohyco.data.model.WatchVideoDto
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class WatchDataCacheTest {
    private val result = WatchResponseRootDto(data = WatchDataDto(video = WatchVideoDto())) to "nicosid"

    @Test(timeout = 5_000)
    fun `先発のキャンセル後に待機中の呼び出しが取得を一回だけ再開する`() = runBlocking {
        var calls = 0
        val replacementStarted = CompletableDeferred<Unit>()
        val releaseReplacement = CompletableDeferred<Unit>()
        val cache = WatchDataCache(fetchWatchData = { _, _ ->
            if (++calls == 1) awaitCancellation()
            replacementStarted.complete(Unit)
            releaseReplacement.await()
            result
        })
        val first = async(start = CoroutineStart.UNDISPATCHED) { cache.getWatchData("sm9", "") }
        val waiting = List(2) {
            async(start = CoroutineStart.UNDISPATCHED) { cache.getWatchData("sm9", "") }
        }
        assertEquals(1, calls)

        first.cancelAndJoin()
        replacementStarted.await()
        releaseReplacement.complete(Unit)

        waiting.forEach { assertEquals(result, it.await()) }
        assertEquals(result, cache.getWatchData("sm9", ""))
        assertEquals(2, calls)
    }

    @Test(timeout = 5_000)
    fun `待機側だけをキャンセルした場合は進行中の取得を継続する`() = runBlocking {
        var calls = 0
        val release = CompletableDeferred<Unit>()
        val cache = WatchDataCache(fetchWatchData = { _, _ ->
            calls++
            release.await()
            result
        })
        val first = async(start = CoroutineStart.UNDISPATCHED) { cache.getWatchData("sm9", "") }
        val waiting = async(start = CoroutineStart.UNDISPATCHED) { cache.getWatchData("sm9", "") }

        waiting.cancelAndJoin()
        assertFalse(first.isCancelled)
        release.complete(Unit)

        assertEquals(result, first.await())
        assertEquals(1, calls)
    }
}
