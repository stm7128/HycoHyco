package com.github.stm7128.hycohyco.ui.common

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody
import okio.BufferedSource
import okio.buffer
import okio.source
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.concurrent.atomic.AtomicInteger

class HycoImageDownloadGuardTest {

    @Test
    fun `上限以内の HTTPS 画像はそのまま取得できる`() = runBlocking {
        val expected = byteArrayOf(1, 2, 3, 4, 5)
        val guard = HycoImageDownloadGuard(maxBytes = 1024, maxConcurrentFetches = 2)
        val client = interceptedClient { chain ->
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .header("Content-Length", expected.size.toString())
                .body(streamBody(expected, omitContentLength = false))
                .build()
        }

        client.use {
            val actual = guard.downloadImageBytes("https://nicovideo.cdn.nimg.jp/thumbnails/1.jpg", it)
            assertArrayEquals(expected, actual)
        }
    }

    @Test
    fun `非 HTTPS と認証情報付き URL は通信前に拒否する`() = runBlocking {
        var calls = 0
        val guard = HycoImageDownloadGuard(maxBytes = 1024, maxConcurrentFetches = 2)
        val client = interceptedClient { chain ->
            calls++
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(streamBody(byteArrayOf(1), omitContentLength = false))
                .build()
        }

        client.use {
            assertNull(guard.downloadImageBytes("http://nicovideo.cdn.nimg.jp/thumbnails/1.jpg", it))
            assertNull(guard.downloadImageBytes("file:///sdcard/thumb.jpg", it))
            assertNull(guard.downloadImageBytes("https://user:pass@nicovideo.cdn.nimg.jp/thumbnails/1.jpg", it))
            assertNull(guard.downloadImageBytes("https://images.example.test/thumbnails/1.jpg", it))
            assertNull(guard.downloadImageBytes("https://nicovideo.cdn.nimg.jp:8443/thumbnails/1.jpg", it))
            assertEquals(0, calls)
        }
    }

    @Test
    fun `許可ホストから外部ホストへのリダイレクトは追跡しない`() = runBlocking {
        var calls = 0
        val guard = HycoImageDownloadGuard(maxBytes = 1024, maxConcurrentFetches = 2)
        val client = interceptedClient { chain ->
            calls++
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(302)
                .message("Found")
                .header("Location", "https://images.example.test/thumb.jpg")
                .body(streamBody(byteArrayOf(), omitContentLength = false))
                .build()
        }

        client.use {
            assertNull(guard.downloadImageBytes("https://nicovideo.cdn.nimg.jp/thumb.jpg", it))
            assertEquals(1, calls)
        }
    }

    @Test
    fun `申告サイズ超過と長さ不明ストリーム超過の両方を中断する`() = runBlocking {
        val guard = HycoImageDownloadGuard(maxBytes = 8, maxConcurrentFetches = 2)
        val client = interceptedClient { chain ->
            val path = chain.request().url.encodedPath
            val payload = ByteArray(32) { 7 }
            val omitLength = path.endsWith("chunked.jpg")
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .apply {
                    if (!omitLength) {
                        header("Content-Length", payload.size.toString())
                    }
                }
                .body(streamBody(payload, omitContentLength = omitLength))
                .build()
        }

        client.use {
            assertNull(guard.downloadImageBytes("https://nicovideo.cdn.nimg.jp/declared.jpg", it))
            assertNull(guard.downloadImageBytes("https://nicovideo.cdn.nimg.jp/chunked.jpg", it))
        }
    }

    @Test
    fun `同時画像取得数はセマフォ上限を超えない`() = runBlocking {
        val maxConcurrent = 2
        val guard = HycoImageDownloadGuard(maxBytes = 1024, maxConcurrentFetches = maxConcurrent)
        val active = AtomicInteger(0)
        val peak = AtomicInteger(0)
        val twoEntered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()

        val client = interceptedClient { chain ->
            val current = active.incrementAndGet()
            peak.updateAndGet { prev -> maxOf(prev, current) }
            if (current >= maxConcurrent) {
                twoEntered.complete(Unit)
            }
            runBlocking { release.await() }
            active.decrementAndGet()
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(streamBody(byteArrayOf(9, 8), omitContentLength = false))
                .build()
        }

        client.use { httpClient ->
            withContext(Dispatchers.Default) {
                val jobs = (1..5).map { idx ->
                    async(Dispatchers.IO) {
                        guard.downloadImageBytes("https://nicovideo.cdn.nimg.jp/img/$idx.jpg", httpClient)
                    }
                }
                twoEntered.await()
                assertTrue(peak.get() <= maxConcurrent)
                release.complete(Unit)
                val results = jobs.awaitAll()
                assertTrue(results.all { it != null && it.size == 2 })
            }
            assertEquals(maxConcurrent, peak.get())
        }
    }

    @Test
    fun `極端なアスペクト比でも長い辺を基準に縮小する`() {
        assertEquals(1, calculateInSampleSize(720, 720, 720, 720))
        assertEquals(4, calculateInSampleSize(4000, 3000, 720, 720))
        // 幅だけ巨大な画像は長い辺が要求寸法の2倍程度に収まるまで縮小する
        val sample = calculateInSampleSize(100_000, 10, 720, 720)
        assertTrue(100_000 / sample <= 1440)
        val tallSample = calculateInSampleSize(10, 100_000, 720, 720)
        assertTrue(100_000 / tallSample <= 1440)
    }

    // 呼び出し側がリダイレクト有効でもガード側で無効化されることを確認するため、ここでは設定しない
    private fun interceptedClient(interceptor: Interceptor): HttpClient = HttpClient(OkHttp) {
        engine { config { addInterceptor(interceptor) } }
    }

    private fun streamBody(bytes: ByteArray, omitContentLength: Boolean): ResponseBody {
        val contentLength = if (omitContentLength) -1L else bytes.size.toLong()
        return object : ResponseBody() {
            override fun contentType() = "image/jpeg".toMediaType()
            override fun contentLength(): Long = contentLength
            override fun source(): BufferedSource {
                return ByteArrayInputStream(bytes).source().buffer()
            }
        }
    }
}
