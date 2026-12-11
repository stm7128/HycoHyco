package com.github.stm7128.hycohyco.data.api

import com.github.stm7128.hycohyco.data.model.NvCommentParamsDto
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NicoCommentApiClientTest {
    @Test
    fun `日時指定と認証ヘッダを送信しコメント JSON を読み取る`() = runBlocking {
        val client = interceptedClient { chain ->
            val request = chain.request()
            assertEquals("https://public.nvcomment.nicovideo.jp/v1/threads", request.url.toString())
            assertEquals("user_session=unit-test", request.header("Cookie"))
            val body = Buffer().apply { requireNotNull(request.body).writeTo(this) }.readUtf8()
            assertTrue(body.contains("\"when\":1234"))
            assertTrue(body.contains("\"threadKey\":\"test-key\""))
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body("""{"meta":{"status":200},"data":{"threads":[{"id":"1"}]},"unrecognized":true}""".toResponseBody())
                .build()
        }
        client.use {
            val result = NicoCommentApiClient(it).fetchThreads(
                server = "https://public.nvcomment.nicovideo.jp",
                threadKey = "test-key",
                params = NvCommentParamsDto(),
                userSessionCookie = "unit-test",
                whenTimestampSec = 1234L,
            )
            assertEquals("1", result.data?.threads?.single()?.id)
        }
    }

    @Test
    fun `コメントの転送応答で認証情報を別の接続先へ送信しない`() = runBlocking {
        var calls = 0
        val client = interceptedClient { chain ->
            calls++
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(307)
                .message("転送")
                .header("Location", "https://other.example.test/")
                .body("".toResponseBody())
                .build()
        }
        client.use {
            val result = runCatching {
                NicoCommentApiClient(it).fetchThreads(
                    server = "https://public.nvcomment.nicovideo.jp",
                    threadKey = "test-key",
                    params = NvCommentParamsDto(),
                    userSessionCookie = "unit-test",
                )
            }
            assertEquals(307, (result.exceptionOrNull() as? NicoApiException)?.statusCode)
            assertEquals(1, calls)
        }
    }

    private fun interceptedClient(interceptor: Interceptor): HttpClient = HttpClient(OkHttp) {
        engine { config { addInterceptor(interceptor) } }
        install(ContentNegotiation) { json() }
    }
}
