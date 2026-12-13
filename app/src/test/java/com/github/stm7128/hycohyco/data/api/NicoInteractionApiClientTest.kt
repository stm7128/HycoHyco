package com.github.stm7128.hycohyco.data.api

import com.github.stm7128.hycohyco.data.local.AuthPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.SessionCipher
import com.github.stm7128.hycohyco.data.repository.InteractionRepositoryImpl
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import java.util.Base64
import com.github.stm7128.hycohyco.data.local.SessionJsonCodec

class NicoInteractionApiClientTest {

    @Test
    fun `コメント変更系で非公式や HTTP などの不正サーバー URL を通信前に拒否する`() = runBlocking {
        var calls = 0
        val client = interceptedClient { chain ->
            calls++
            okJson(chain.request(), """{"meta":{"status":200},"data":{}}""")
        }

        val invalidServers = listOf(
            "http://public.nvcomment.nicovideo.jp",
            "https://evil.example.test",
            "https://user:pass@public.nvcomment.nicovideo.jp",
            "https://public.nvcomment.nicovideo.jp:8443",
            "https://public.nvcomment.nicovideo.jp?redirect=evil",
            "https://public.nvcomment.nicovideo.jp#frag",
        )

        client.use { httpClient ->
            val api = NicoInteractionApiClient(httpClient)
            for (server in invalidServers) {
                assertTrue(api.postComment(server, 1L, "sm9", "hi", listOf("184"), 0L, "pk", "sess").isFailure)
                assertTrue(api.deleteComment(server, 1L, "sm9", "c1", 1L, "dk", "sess").isFailure)
                assertTrue(api.postNicoru(server, 1L, "sm9", 1L, "nice", "nk", "main").isFailure)
            }
            assertEquals(0, calls)
        }
    }

    @Test
    fun `正規公式サーバーへのコメント投稿・削除・ニコるは受理され 307 転送を追従しない`() = runBlocking {
        val seenUrls = mutableListOf<String>()
        val client = interceptedClient { chain ->
            val url = chain.request().url.toString()
            seenUrls += "${chain.request().method} $url"
            val json = when {
                url.endsWith("/comments") ->
                    """{"meta":{"status":200},"data":{"id":"c-1","no":42}}"""
                url.endsWith("/comment-comment-owner-deletions") ->
                    """{"meta":{"status":200}}"""
                url.contains("/nicorus") ->
                    """{"meta":{"status":200},"data":{"nicoruId":"n-1","nicoruCount":3}}"""
                else -> """{"meta":{"status":404}}"""
            }
            okJson(chain.request(), json)
        }

        client.use { httpClient ->
            val api = NicoInteractionApiClient(httpClient)
            val posted = api.postComment("https://public.nvcomment.nicovideo.jp/", 10L, "sm9", "草", emptyList(), 100L, "pk", "sess")
            assertEquals(42L, posted.getOrThrow().no)

            val deleted = api.deleteComment("https://nvcomment.nicovideo.jp/prefix", 10L, "sm9", "c-1", 42L, "dk", "sess")
            assertTrue(deleted.isSuccess)

            val nicorued = api.postNicoru("https://public.nvcomment.nicovideo.jp", 10L, "sm9", 42L, "草", "nk", "main")
            assertEquals("n-1" to 3, nicorued.getOrThrow())

            assertEquals(
                listOf(
                    "POST https://public.nvcomment.nicovideo.jp/v1/threads/10/comments",
                    "PUT https://nvcomment.nicovideo.jp/prefix/v1/threads/10/comment-comment-owner-deletions",
                    "POST https://public.nvcomment.nicovideo.jp/v1/threads/10/nicorus?pc=1",
                ),
                seenUrls
            )
        }

        var redirectCalls = 0
        val redirectClient = interceptedClient { chain ->
            redirectCalls++
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(307)
                .message("Redirect")
                .header("Location", "https://evil.example.test/")
                .body("".toResponseBody())
                .build()
        }
        redirectClient.use { httpClient ->
            val api = NicoInteractionApiClient(httpClient)
            val res = api.postComment("https://public.nvcomment.nicovideo.jp", 10L, "sm9", "test", emptyList(), 0L, "pk", "sess")
            assertTrue(res.isFailure)
            assertEquals(1, redirectCalls)
        }
    }

    @Test
    fun `Repository 層は不正サーバー URL 時に投稿キー取得自体を実行せず中止する`() = runBlocking {
        var calls = 0
        val client = interceptedClient { chain ->
            calls++
            okJson(chain.request(), """{"meta":{"status":200}}""")
        }
        val authStore = createLoggedInAuthStore()
        val trackerScope = CoroutineScope(Job() + Dispatchers.Unconfined)
        val tracker = AccountSessionTracker().apply {
            bindSessionFlow(authStore.userSession, trackerScope)
        }
        val repo = InteractionRepositoryImpl(NicoInteractionApiClient(client), authStore, tracker)

        try {
            client.use {
                val bad = "https://evil.example.test"
                assertTrue(repo.postComment("sm9", 1L, bad, "hi", emptyList(), 0L).isFailure)
                assertTrue(repo.deleteComment("sm9", 1L, bad, "c1", 1L).isFailure)
                assertTrue(repo.postNicoru("sm9", 1L, bad, 1L, "hi", "main").isFailure)
                assertEquals(0, calls)
            }
        } finally {
            trackerScope.cancel()
        }
    }

    private suspend fun createLoggedInAuthStore(): AuthPreferencesDataSource {
        val fakeCipher = object : SessionCipher {
            override fun encrypt(session: UserSession): String =
                Base64.getEncoder().encodeToString(SessionJsonCodec.encode(session))

            override fun decrypt(encoded: String): UserSession =
                SessionJsonCodec.decode(Base64.getDecoder().decode(encoded))
        }
        val state = MutableStateFlow(emptyPreferences())
        val ds = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = state
            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
                val next = transform(state.value)
                state.value = next
                return next
            }
        }
        return AuthPreferencesDataSource(ds, fakeCipher).apply {
            saveSession(UserSession(userSessionCookie = "user_session_test", userId = 100L))
        }
    }

    private fun okJson(request: okhttp3.Request, body: String): Response = Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(200)
        .message("OK")
        .body(body.toResponseBody())
        .build()

    private fun interceptedClient(interceptor: Interceptor): HttpClient = HttpClient(OkHttp) {
        engine { config { addInterceptor(interceptor) } }
        install(ContentNegotiation) { json() }
    }
}
