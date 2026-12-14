package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.data.api.NicoApiException
import com.github.stm7128.hycohyco.data.api.NicoCollectionPageApi
import com.github.stm7128.hycohyco.domain.model.CloudMylistAccessScope
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.VideoCollectionTarget
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.session.SessionMismatchException
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.lang.reflect.Proxy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CloudCollectionReaderF2Test {

    @Test
    fun `所有確認で不完全な各種パターンは公開APIへ移らず公開要求数0になる`() = runTest {
        val cases = listOf(
            // 総数80で50件終了
            listOf(404 to "{}", 200 to ownedListJson(80, 1..50, hasNext = false)),
            // 50件の繰り返し (重複)
            listOf(404 to "{}", 200 to ownedListJson(80, 1..50, hasNext = true), 200 to ownedListJson(80, 1..50, hasNext = false)),
            // 不正IDを含む
            listOf(404 to "{}", 200 to """{"meta":{"status":200},"data":{"totalCount":1,"hasNext":false,"mylists":[{"id":0,"name":"bad"}]}}"""),
            // 総数欠損
            listOf(404 to "{}", 200 to """{"meta":{"status":200},"data":{"hasNext":false,"mylists":[{"id":1,"name":"M1"}]}}"""),
            // 総数変動
            listOf(404 to "{}", 200 to ownedListJson(80, 1..50, hasNext = true), 200 to ownedListJson(60, 51..60, hasNext = false)),
            // 2ページ目に対象あり (24L)
            listOf(404 to "{}", 200 to ownedListJson(80, 100..149, hasNext = true), 200 to ownedListJson(80, listOf(24L) + (150L..178L), hasNext = false)),
        )
        for (responses in cases) {
            val paths = mutableListOf<Pair<String, String?>>()
            val reader = createReader(paths, responses, backgroundScope)
            val err = reader.load(VideoCollectionTarget.Mylist(24L, CloudMylistAccessScope.UNKNOWN_OWNER)).exceptionOrNull()
            assertEquals(404, (err as NicoApiException).statusCode)
            assertEquals(0, paths.count { it.first.startsWith("/v2/mylists/") })
        }
    }

    @Test
    fun `所有確認中の429や途中交代と取消では公開へ移らず失敗理由をそのまま返す`() = runTest {
        // 429 は最初の404に戻らず 429 を返す
        val ratePaths = mutableListOf<Pair<String, String?>>()
        val rateReader = createReader(ratePaths, listOf(404 to "{}", 429 to "{}"), backgroundScope)
        val rateErr = rateReader.load(VideoCollectionTarget.Mylist(24L, CloudMylistAccessScope.UNKNOWN_OWNER)).exceptionOrNull()
        assertEquals(429, (rateErr as NicoApiException).statusCode)
        assertEquals(0, ratePaths.count { it.first.startsWith("/v2/mylists/") })

        // 途中交代は SessionMismatchException
        val switchPaths = mutableListOf<Pair<String, String?>>()
        val sessionFlow = MutableStateFlow(UserSession(userId = 1L, userSessionCookie = "user_session=A"))
        val tracker = tracker(sessionFlow, CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler)))
        val guard = tracker.currentGuard()
        val switchClient = HttpClient(MockEngine) {
            engine {
                val queue = ArrayDeque(listOf(404 to "{}", 200 to ownedListJson(80, 100..149, hasNext = true)))
                addHandler { request ->
                    switchPaths += request.url.encodedPath to request.headers["Cookie"]
                    if (request.url.encodedPath == "/v1/users/me/mylists") {
                        sessionFlow.value = UserSession(userId = 2L, userSessionCookie = "user_session=B")
                    }
                    val (code, body) = queue.removeFirst()
                    respond(body, HttpStatusCode.fromValue(code), headersOf(HttpHeaders.ContentType, "application/json"))
                }
            }
        }
        val switchReader = CloudCollectionReader(NicoCollectionPageApi(switchClient), null, tracker)
        val switchErr = switchReader.load(VideoCollectionTarget.Mylist(24L, CloudMylistAccessScope.UNKNOWN_OWNER), expectedSession = guard).exceptionOrNull()
        assertTrue(switchErr is SessionMismatchException)
        assertEquals(0, switchPaths.count { it.first.startsWith("/v2/mylists/") })

        // 取消は CancellationException を再送出
        val cancelPaths = mutableListOf<Pair<String, String?>>()
        val cancelClient = HttpClient(MockEngine) {
            engine {
                addHandler { request ->
                    cancelPaths += request.url.encodedPath to request.headers["Cookie"]
                    if (request.url.encodedPath == "/v1/users/me/mylists") throw CancellationException("cancelled")
                    respond("{}", HttpStatusCode.NotFound, headersOf(HttpHeaders.ContentType, "application/json"))
                }
            }
        }
        val cancelReader = CloudCollectionReader(NicoCollectionPageApi(cancelClient), null, tracker(MutableStateFlow(UserSession(1L, userSessionCookie = "user_session=A")), CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))))
        val cancelCaught = runCatching {
            cancelReader.load(VideoCollectionTarget.Mylist(24L, CloudMylistAccessScope.UNKNOWN_OWNER))
        }.exceptionOrNull()
        assertTrue(cancelCaught is CancellationException)
        assertEquals(0, cancelPaths.count { it.first.startsWith("/v2/mylists/") })
    }

    @Test
    fun `正常な50件プラス30件で対象なしと総数0空一覧のときだけCookieなし公開経路へ移り2ページ目まで維持する`() = runTest {
        val paths = mutableListOf<Pair<String, String?>>()
        val reader = createReader(
            paths,
            listOf(
                404 to "{}",
                200 to ownedListJson(80, 100..149, hasNext = true),
                200 to ownedListJson(80, 150..179, hasNext = false),
                200 to publicMylistJson(page = 1, total = 101, count = 100, hasNext = true),
                200 to publicMylistJson(page = 2, total = 101, count = 1, hasNext = false),
            ),
            backgroundScope,
        )
        val loaded = reader.load(VideoCollectionTarget.Mylist(24L, CloudMylistAccessScope.UNKNOWN_OWNER)).getOrThrow()
        assertEquals(101, loaded.videos.size)
        assertEquals(
            listOf(
                "/v1/users/me/mylists/24" to "user_session=A",
                "/v1/users/me/mylists" to "user_session=A",
                "/v1/users/me/mylists" to "user_session=A",
                "/v2/mylists/24" to null,
                "/v2/mylists/24" to null,
            ),
            paths,
        )

        // 総数0の正規空一覧でも公開経路へ移る
        val emptyPaths = mutableListOf<Pair<String, String?>>()
        val emptyReader = createReader(
            emptyPaths,
            listOf(
                404 to "{}",
                200 to """{"meta":{"status":200},"data":{"totalCount":0,"hasNext":false,"mylists":[]}}""",
                200 to publicMylistJson(page = 1, total = 1, count = 1, hasNext = false),
            ),
            backgroundScope,
        )
        val emptyOk = emptyReader.load(VideoCollectionTarget.Mylist(24L, CloudMylistAccessScope.UNKNOWN_OWNER)).getOrThrow()
        assertEquals(1, emptyOk.videos.size)
        assertEquals(listOf("/v1/users/me/mylists/24" to "user_session=A", "/v1/users/me/mylists" to "user_session=A", "/v2/mylists/24" to null), emptyPaths)
    }

    private fun createReader(paths: MutableList<Pair<String, String?>>, responses: List<Pair<Int, String>>, bgScope: CoroutineScope): CloudCollectionReader {
        val queue = ArrayDeque(responses)
        val client = HttpClient(MockEngine) {
            engine {
                addHandler { request ->
                    paths += request.url.encodedPath to request.headers["Cookie"]
                    val (code, body) = queue.removeFirstOrNull() ?: error("想定外のリクエスト: ${request.url.encodedPath}")
                    respond(body, HttpStatusCode.fromValue(code), headersOf(HttpHeaders.ContentType, "application/json"))
                }
            }
        }
        val sessionFlow = MutableStateFlow(UserSession(userId = 1L, userSessionCookie = "user_session=A"))
        val tracker = tracker(sessionFlow, CoroutineScope(bgScope.coroutineContext + UnconfinedTestDispatcher()))
        return CloudCollectionReader(NicoCollectionPageApi(client), null, tracker)
    }

    private fun tracker(sessionFlow: MutableStateFlow<UserSession>, scope: CoroutineScope): AccountSessionTracker {
        val auth = AuthRepository::class.java.let { cls ->
            cls.cast(Proxy.newProxyInstance(cls.classLoader, arrayOf(cls)) { _, m, _ ->
                if (m.name == "getUserSession") sessionFlow else error(m.name)
            })!!
        }
        return AccountSessionTracker(auth, scope)
    }

    private fun ownedListJson(total: Int, ids: Iterable<Number>, hasNext: Boolean): String {
        val items = ids.joinToString(",") { """{"id":$it,"name":"M$it","isPublic":false}""" }
        return """{"meta":{"status":200},"data":{"totalCount":$total,"hasNext":$hasNext,"mylists":[$items]}}"""
    }

    private fun publicMylistJson(page: Int, total: Int, count: Int, hasNext: Boolean): String {
        val start = (page - 1) * 100 + 1
        val items = (start until start + count).joinToString(",") {
            """{"itemId":$it,"video":{"id":"sm$it","title":"V$it"}}"""
        }
        return """{"meta":{"status":200},"data":{"mylist":{"id":24,"name":"公開","isPublic":true,"totalItemCount":$total,"hasNext":$hasNext,"items":[$items]}}}"""
    }
}
