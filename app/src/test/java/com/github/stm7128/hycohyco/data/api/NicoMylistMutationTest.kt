package com.github.stm7128.hycohyco.data.api

import com.github.stm7128.hycohyco.data.repository.CloudCollectionReader
import com.github.stm7128.hycohyco.domain.model.CloudMylistAccessScope
import com.github.stm7128.hycohyco.domain.model.CollectionMetadata
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.VideoCollectionTarget
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.lang.reflect.Proxy
import java.net.URLDecoder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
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
    fun `作成は必須ヘッダーとフォームデータを送り実測形式からマイリストを作る`() = runBlocking {
        val transport = TestTransport(StubResponse(200, CREATED))
        transport.client.use { client ->
            val mylist = NicoMylistMutationApiClient(client).createMylist("test-session", "名前", "説明", true).getOrThrow()
            val request = transport.requests.single()

            assertEquals("POST", request.method)
            assertEquals("/v1/users/me/mylists", request.url.encodedPath)
            assertHeaders(request)
            assertEquals("x-www-form-urlencoded", request.body?.contentType()?.subtype)
            assertEquals(
                mapOf(
                    "name" to "名前",
                    "description" to "説明",
                    "isPublic" to "true",
                    "defaultSortKey" to "addedAt",
                    "defaultSortOrder" to "desc"
                ),
                request.formParams()
            )
            assertEquals(42L, mylist.id)
            assertEquals("名前", mylist.name)
            assertFalse(mylist.isPublic)
            assertEquals(3, mylist.itemsCount)
        }
    }

    @Test
    fun `更新は既存の既定順を保持しフォームデータを送信する`() = runBlocking {
        val transport = TestTransport(
            StubResponse(200, """{"data":{"mylist":{"id":42,"defaultSortKey":"title","defaultSortOrder":"asc"}}}"""),
            StubResponse(200, UPDATED)
        )
        transport.client.use { client ->
            NicoMylistMutationApiClient(client).updateMylist("test-session", 42, "新しい名前", "a+b & c", true).getOrThrow()
            assertEquals(listOf("GET", "PUT"), transport.requests.map { it.method })
            assertTrue(transport.requests.all { it.url.encodedPath == "/v1/users/me/mylists/42" })
            transport.requests.forEach(::assertHeaders)
            val update = transport.requests.last()
            assertEquals("x-www-form-urlencoded", update.body?.contentType()?.subtype)
            assertEquals(
                mapOf(
                    "name" to "新しい名前",
                    "description" to "a+b & c",
                    "isPublic" to "true",
                    "defaultSortKey" to "title",
                    "defaultSortOrder" to "asc"
                ),
                update.formParams()
            )
        }
    }

    @Test
    fun `APIエラー時はNicoApiExceptionを返してリトライしない`() = runBlocking {
        val rejected = TestTransport(StubResponse(400))
        rejected.client.use { client ->
            val result = NicoMylistMutationApiClient(client).createMylist("test-session", "名前", "", false)
            assertEquals(400, (result.exceptionOrNull() as NicoApiException).statusCode)
            assertEquals(1, rejected.requests.size)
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
            StubResponse(200, """{"meta":{"status":200},"data":{"mylist":{"id":42,"name":"名前","items":[],"totalItemCount":0,"hasNext":false}}}"""),
            StubResponse(200, """{"meta":{"status":200},"data":{"mylists":[{"id":42,"name":"名前","isPublic":true}]}}""")
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val auth = AuthRepository::class.java.let { cls ->
            cls.cast(Proxy.newProxyInstance(cls.classLoader, arrayOf(cls)) { _, m, _ ->
                if (m.name == "getUserSession") MutableStateFlow(UserSession(userId = 1L, userSessionCookie = "test-session")) else error(m.name)
            })!!
        }
        val tracker = AccountSessionTracker(auth, scope)
        try {
            transport.client.use { client ->
                val loaded = CloudCollectionReader(NicoCollectionPageApi(client), null, tracker)
                    .load(VideoCollectionTarget.Mylist(42L, CloudMylistAccessScope.OWNED))
                    .getOrThrow()
                val meta = loaded.metadata as CollectionMetadata.Mylist
                assertTrue(meta.isPublicKnown)
                assertTrue(meta.mylist.isPublic)
                assertEquals(
                    listOf("/v1/users/me/mylists/42", "/v1/users/me/mylists"),
                    transport.requests.map { it.url.encodedPath }
                )
            }
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `N-07_あとで見るとマイリスト削除は正の数値アイテムIDのみを受理し非数値や0は通信しない`() = runBlocking {
        val transport = TestTransport(
            StubResponse(200, """{"meta":{"status":200}}"""),
            StubResponse(200, """{"meta":{"status":200}}"""),
        )
        transport.client.use { client ->
            val api = NicoCloudApiClient(client)
            listOf("", "0", "-1", "sm12345", "123a").forEach { badId ->
                assertTrue(api.deleteWatchLater("test-session", badId).exceptionOrNull() is IllegalArgumentException)
                assertTrue(api.deleteMylistItem("test-session", 42L, badId).exceptionOrNull() is IllegalArgumentException)
            }
            assertEquals(0, transport.requests.size)

            api.deleteWatchLater("test-session", "101").getOrThrow()
            api.deleteMylistItem("test-session", 42L, "202").getOrThrow()
            assertEquals(listOf("101", "202"), transport.requests.map { it.url.queryParameter("itemIds") })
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

    private fun Request.formParams(): Map<String, String> = text()
        .split('&')
        .filter { it.isNotEmpty() }
        .associate { pair ->
            val (key, value) = pair.split('=', limit = 2)
            URLDecoder.decode(key, Charsets.UTF_8.name()) to URLDecoder.decode(value, Charsets.UTF_8.name())
        }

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
