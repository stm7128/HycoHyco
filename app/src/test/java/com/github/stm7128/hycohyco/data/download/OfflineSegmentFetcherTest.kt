package com.github.stm7128.hycohyco.data.download

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineSegmentFetcherTest {
    @Test
    fun `一時失敗は一度再試行する`() = runTest {
        for (status in listOf(0, 503)) {
            var calls = 0
            val http = http {
                calls++
                if (calls == 1 && status == 0) throw IOException("一時失敗")
                if (calls == 1) status else 200
            }
            assertEquals(1, fetchOfflineSegmentWithRetry(http, URL, "domand_bid=test").size)
            assertEquals(2, calls)
        }
    }

    @Test
    fun `4xxは再試行しない`() = runTest {
        for (status in listOf(400, 401, 403, 404, 429)) {
            var calls = 0
            try {
                fetchOfflineSegmentWithRetry(http { calls++; status }, URL, "")
                throw AssertionError("HTTP 失敗が必要です")
            } catch (error: OfflineHttpStatusException) {
                assertEquals(status, error.statusCode)
            }
            assertEquals(1, calls)
        }
    }

    @Test
    fun `キャンセルは再試行せず再送出する`() = runTest {
        var calls = 0
        val cancellation = CancellationException("中止")
        try {
            fetchOfflineSegmentWithRetry(http { calls++; throw cancellation }, URL, "")
            throw AssertionError("キャンセルが必要です")
        } catch (error: CancellationException) {
            assertTrue(error === cancellation)
        }
        assertEquals(1, calls)
    }

    @Test
    fun `再試行待機中に取り消すと二度目の要求は送らない`() = runTest {
        var calls = 0
        val job = launch {
            fetchOfflineSegmentWithRetry(http { calls++; 503 }, URL, "")
        }
        testScheduler.runCurrent()
        assertEquals(1, calls)
        job.cancelAndJoin()
        assertTrue(job.isCancelled)
        assertEquals(1, calls)
    }

    private fun http(status: () -> Int) = OfflineDownloadHttp(
        OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(status()).message("応答").body(byteArrayOf(1).toResponseBody()).build()
        }.build(),
    )

    private companion object {
        const val URL = "https://delivery.domand.nicovideo.jp/segment.ts"
    }
}
