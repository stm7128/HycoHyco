package com.github.stm7128.hycohyco.data.api

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.net.URLDecoder
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NicoMylistMutationTest {
    @Test
    fun `作成は必須ヘッダーと JSON を送り実測形式からマイリストを作る`() = runBlocking {
        val transport = TestTransport(StubResponse(200, CREATED))
        transport.client.use { client ->
            val mylist = NicoMylistMutationApiClient(client).createMylist("test-session", "名前", "説明", false).getOrThrow()
            val request = transport.requests.single()

            assertEquals("POST", request.method)
            assertEquals("/v1/users/me/mylists", request.url.encodedPath)
            assertHeaders(request)
            assertEquals("json", request.body?.contentType()?.subtype)
            val body = NicoApiConstants.sharedJsonParser.parseToJsonElement(request.text()).jsonObject
            assertEquals("名前", body.getValue("name").jsonPrimitive.content)
            assertEquals("説明", body.getValue("description").jsonPrimitive.content)
            assertFalse(body.getValue("isPublic").jsonPrimitive.isString)
            assertEquals("false", body.getValue("isPublic").jsonPrimitive.content)
            assertEquals("addedAt", body.getValue("defaultSortKey").jsonPrimitive.content)
            assertEquals("desc", body.getValue("defaultSortOrder").jsonPrimitive.content)
            assertEquals(42L, mylist.id)
            assertEquals("名前", mylist.name)
            assertFalse(mylist.isPublic)
            assertEquals(3, mylist.itemsCount)
        }
    }

    @Test
    fun `更新は既存の既定順を保持し 400 と 415 で一度だけフォームを送る`() = runBlocking {
        for (status in listOf(400, 415)) {
            val transport = TestTransport(
                StubResponse(200, """{"data":{"mylist":{"id":42,"defaultSortKey":"title","defaultSortOrder":"asc"}}}"""),
                StubResponse(status),
                StubResponse(200, UPDATED)
            )
            transport.client.use { client ->
                NicoMylistMutationApiClient(client).updateMylist("test-session", 42, "新しい名前", "a+b & c", true).getOrThrow()
                assertEquals(listOf("GET", "PUT", "PUT"), transport.requests.map { it.method })
                assertTrue(transport.requests.all { it.url.encodedPath == "/v1/users/me/mylists/42" })
                transport.requests.forEach(::assertHeaders)
                assertEquals("json", transport.requests[1].body?.contentType()?.subtype)
                val fallback = transport.requests.last()
                assertEquals("x-www-form-urlencoded", fallback.body?.contentType()?.subtype)
                val form = fallback.text().split('&').associate { pair ->
                    val (key, value) = pair.split('=', limit = 2)
                    key to URLDecoder.decode(value, Charsets.UTF_8.name())
                }
                assertEquals(
                    mapOf(
                        "name" to "新しい名前",
                        "description" to "a+b & c",
                        "isPublic" to "true",
                        "defaultSortKey" to "title",
                        "defaultSortOrder" to "asc"
                    ),
                    form
                )
            }
        }
    }

    @Test
    fun `作成の形式切替は一回で終了し認証エラーは再送しない`() = runBlocking {
        val rejected = TestTransport(StubResponse(400), StubResponse(415))
        rejected.client.use { client ->
            val result = NicoMylistMutationApiClient(client).createMylist("test-session", "名前", "", false)
            assertEquals(415, (result.exceptionOrNull() as NicoApiException).statusCode)
            assertEquals(2, rejected.requests.size)
        }
        val unauthorized = TestTransport(StubResponse(401))
        unauthorized.client.use { client ->
            val result = NicoMylistMutationApiClient(client).createMylist("test-session", "名前", "", false)
            assertEquals(401, (result.exceptionOrNull() as NicoApiException).statusCode)
            assertEquals(1, unauthorized.requests.size)
        }
    }

    @Test
    fun `削除はボディを送らず JSON のメタステータスも検証する`() = runBlocking {
        val transport = TestTransport(
            StubResponse(200, """{"meta":{"status":200}}"""),
            StubResponse(200, """{"meta":{"status":403}}""")
        )
        transport.client.use { client ->
            val api = NicoMylistMutationApiClient(client)
            api.deleteMylist("test-session", 42).getOrThrow()
            val error = api.deleteMylist("test-session", 42).exceptionOrNull() as NicoApiException
            assertEquals(403, error.statusCode)
            transport.requests.forEach {
                assertEquals("DELETE", it.method)
                assertEquals("/v1/users/me/mylists/42", it.url.encodedPath)
                assertHeaders(it)
                assertEquals("", it.text())
            }
        }
    }

    @Test
    fun `自分の詳細から公開設定が欠けていれば一覧から補完する`() = runBlocking {
        val transport = TestTransport(
            StubResponse(200, """{"data":{"mylist":{"id":42,"name":"名前"}}}"""),
            StubResponse(200, """{"data":{"mylists":[{"id":42,"name":"名前","isPublic":true}]}}""")
        )
        transport.client.use { client ->
            val (mylist, _) = NicoCloudApiClient(client).fetchMylistDetail("test-session", 42).getOrThrow()
            assertTrue(mylist.isPublic)
            assertEquals(
                listOf("/v1/users/me/mylists/42", "/v1/users/me/mylists"),
                transport.requests.map { it.url.encodedPath }
            )
        }
    }

    private fun assertHeaders(request: Request) {
        assertEquals("6", request.header("X-Frontend-Id"))
        assertEquals("0", request.header("X-Frontend-Version"))
        assertEquals("https://www.nicovideo.jp", request.header("X-Request-With"))
        assertEquals("https://www.nicovideo.jp", request.header("Origin"))
        assertEquals("https://www.nicovideo.jp/my/mylist", request.header("Referer"))
        assertEquals("user_session=test-session", request.header("Cookie"))
    }

    private fun Request.text(): String = Buffer().also { body?.writeTo(it) }.readUtf8()

    private data class StubResponse(val code: Int, val body: String = "{}")

    private class TestTransport(vararg responses: StubResponse) {
        val requests = mutableListOf<Request>()
        private val replies = ArrayDeque(responses.toList())
        val client = HttpClient(OkHttp) {
            engine {
                preconfigured = OkHttpClient.Builder().addInterceptor { chain ->
                    val request = chain.request()
                    requests += request
                    val response = replies.removeFirstOrNull() ?: error("想定外の HTTP リクエスト")
                    Response.Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(response.code)
                        .message("テスト応答")
                        .body(response.body.toResponseBody("application/json".toMediaType()))
                        .build()
                }.build()
            }
        }
    }

    private companion object {
        const val CREATED = """{"meta":{"status":200},"data":{"mylistId":42,"mylist":{"id":42,"name":"名前","description":"説明","isPublic":false,"totalItemCount":3}}}"""
        const val UPDATED = """{"meta":{"status":200},"data":{"mylist":{"id":42,"name":"新しい名前","isPublic":true}}}"""
    }
}
