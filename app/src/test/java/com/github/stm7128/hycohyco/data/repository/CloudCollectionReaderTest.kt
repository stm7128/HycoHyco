package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.data.api.NicoApiException
import com.github.stm7128.hycohyco.data.api.NicoCollectionPageApi
import com.github.stm7128.hycohyco.domain.model.CloudMylistAccessScope
import com.github.stm7128.hycohyco.domain.model.CollectionMetadata
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.VideoCollectionTarget
import com.github.stm7128.hycohyco.domain.model.VideoSortOrder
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CloudCollectionReaderTest {

    @Test
    fun `T04_OWNED経路はv1固定で他経路へフォールバックせずPUBLICはCookieなしでv2を使う`() = runTest {
        val paths = mutableListOf<Pair<String, String?>>()
        val client = mockHttp(paths, listOf(200 to OWNED_MYLIST_42_JSON, 200 to PUBLIC_MYLIST_24_JSON))
        val sessionFlow = MutableStateFlow(UserSession(userId = 1L, userSessionCookie = "user_session=A"))
        val tracker = tracker(sessionFlow, CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler)))
        val reader = CloudCollectionReader(NicoCollectionPageApi(client), null, tracker)

        val owned = reader.load(VideoCollectionTarget.Mylist(42L, CloudMylistAccessScope.OWNED), VideoSortOrder.VIEW_COUNT_DESC).getOrThrow()
        assertEquals(listOf("sm1"), owned.videos.map { it.contentId })
        assertTrue((owned.metadata as CollectionMetadata.Mylist).isOwned)

        val publicRes = reader.load(VideoCollectionTarget.Mylist(24L, CloudMylistAccessScope.PUBLIC), VideoSortOrder.REGISTERED_AT_DESC).getOrThrow()
        assertEquals(listOf("sm2"), publicRes.videos.map { it.contentId })
        assertFalse((publicRes.metadata as CollectionMetadata.Mylist).isOwned)
        assertEquals(listOf("/v1/users/me/mylists/42" to "user_session=A", "/v2/mylists/24" to null), paths)
    }

    @Test
    fun `T04_UNKNOWN_OWNERで404かつ所有リスト完全一致で非所有確定時のみv2へ切り替える`() = runTest {
        val paths = mutableListOf<Pair<String, String?>>()
        val ownedPageSizes = mutableListOf<String?>()
        val client = HttpClient(MockEngine) {
            engine {
                val queue = ArrayDeque(listOf(404 to "{}", 200 to OWNED_LIST_COMPLETE_42, 200 to PUBLIC_MYLIST_24_JSON))
                addHandler { request ->
                    paths += request.url.encodedPath to request.headers["Cookie"]
                    if (request.url.encodedPath == "/v1/users/me/mylists") {
                        ownedPageSizes += request.url.parameters["pageSize"]
                    }
                    val (code, body) = queue.removeFirst()
                    respond(body, HttpStatusCode.fromValue(code), headersOf(HttpHeaders.ContentType, "application/json"))
                }
            }
        }
        val sessionFlow = MutableStateFlow(UserSession(userId = 1L, userSessionCookie = "user_session=A"))
        val tracker = tracker(sessionFlow, CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler)))
        val reader = CloudCollectionReader(NicoCollectionPageApi(client), null, tracker)

        val res = reader.load(VideoCollectionTarget.Mylist(24L, CloudMylistAccessScope.UNKNOWN_OWNER), VideoSortOrder.ADDED_AT_DESC).getOrThrow()
        assertEquals(listOf("sm2"), res.videos.map { it.contentId })
        assertEquals(listOf("50"), ownedPageSizes)
        assertEquals(
            listOf("/v1/users/me/mylists/24" to "user_session=A", "/v1/users/me/mylists" to "user_session=A", "/v2/mylists/24" to null),
            paths,
        )
    }

    @Test
    fun `T04_UNKNOWN_OWNERで401や403や429や5xxまたは所有一覧不完全時はv2へ切り替えない`() = runTest {
        for (status in listOf(401, 403, 429, 500)) {
            val paths = mutableListOf<Pair<String, String?>>()
            val client = mockHttp(paths, listOf(status to "{}"))
            val sessionFlow = MutableStateFlow(UserSession(userId = 1L, userSessionCookie = "user_session=A"))
            val tracker = tracker(sessionFlow, CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler)))
            val reader = CloudCollectionReader(NicoCollectionPageApi(client), null, tracker)

            val err = reader.load(VideoCollectionTarget.Mylist(24L, CloudMylistAccessScope.UNKNOWN_OWNER)).exceptionOrNull()
            assertEquals(status, (err as NicoApiException).statusCode)
            assertEquals(listOf("/v1/users/me/mylists/24" to "user_session=A"), paths)
        }

        val incompletePaths = mutableListOf<Pair<String, String?>>()
        val incompleteClient = mockHttp(incompletePaths, listOf(404 to "{}", 200 to OWNED_LIST_NO_TOTAL))
        val sessionFlow = MutableStateFlow(UserSession(userId = 1L, userSessionCookie = "user_session=A"))
        val tracker = tracker(sessionFlow, CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler)))
        val incompleteReader = CloudCollectionReader(NicoCollectionPageApi(incompleteClient), null, tracker)

        val notFoundErr = incompleteReader.load(VideoCollectionTarget.Mylist(24L, CloudMylistAccessScope.UNKNOWN_OWNER)).exceptionOrNull()
        assertEquals(404, (notFoundErr as NicoApiException).statusCode)
        assertEquals(listOf("/v1/users/me/mylists/24" to "user_session=A", "/v1/users/me/mylists" to "user_session=A"), incompletePaths)
    }

    @Test
    fun `T06_複数ページ取得中にアカウント切替されると次ページ送信前に中断される`() = runTest {
        val paths = mutableListOf<Pair<String, String?>>()
        val sessionFlow = MutableStateFlow(UserSession(userId = 1L, userSessionCookie = "user_session=A"))
        val tracker = tracker(sessionFlow, CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler)))
        val client = HttpClient(MockEngine) {
            engine {
                addHandler { request ->
                    paths += request.url.encodedPath to request.headers["Cookie"]
                    sessionFlow.value = UserSession(userId = 2L, userSessionCookie = "user_session=B")
                    respond(WATCH_LATER_PAGE1_HAS_NEXT, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                }
            }
        }
        val guard = tracker.currentGuard()
        val reader = CloudCollectionReader(NicoCollectionPageApi(client), null, tracker)

        val err = reader.load(VideoCollectionTarget.WatchLater, VideoSortOrder.ADDED_AT_DESC, expectedSession = guard).exceptionOrNull()
        assertTrue(err is SessionMismatchException)
        assertEquals(1, paths.size)
    }

    private fun tracker(sessionFlow: MutableStateFlow<UserSession>, scope: CoroutineScope): AccountSessionTracker {
        val auth = AuthRepository::class.java.let { cls ->
            cls.cast(Proxy.newProxyInstance(cls.classLoader, arrayOf(cls)) { _, m, _ ->
                if (m.name == "getUserSession") sessionFlow else error(m.name)
            })!!
        }
        return AccountSessionTracker(auth, scope)
    }

    private fun mockHttp(paths: MutableList<Pair<String, String?>>, responses: List<Pair<Int, String>>): HttpClient {
        val queue = ArrayDeque(responses)
        return HttpClient(MockEngine) {
            engine {
                addHandler { request ->
                    paths += request.url.encodedPath to request.headers["Cookie"]
                    val (code, body) = queue.removeFirstOrNull() ?: error("想定外のリクエスト: ${request.url.encodedPath}")
                    respond(body, HttpStatusCode.fromValue(code), headersOf(HttpHeaders.ContentType, "application/json"))
                }
            }
        }
    }

    private companion object {
        const val OWNED_MYLIST_42_JSON =
            """{"meta":{"status":200},"data":{"mylist":{"id":42,"name":"自分用","isPublic":false,"totalItemCount":1,"hasNext":false,"items":[{"itemId":1,"addedAt":"2026-01-01T00:00:00Z","video":{"id":"sm1","title":"V1"}}]}}}"""
        const val PUBLIC_MYLIST_24_JSON =
            """{"meta":{"status":200},"data":{"mylist":{"id":24,"name":"公開","isPublic":true,"totalItemCount":1,"hasNext":false,"items":[{"itemId":2,"addedAt":"2026-01-02T00:00:00Z","video":{"id":"sm2","title":"V2"}}]}}}"""
        const val OWNED_LIST_COMPLETE_42 =
            """{"meta":{"status":200},"data":{"totalCount":1,"mylists":[{"id":42,"name":"自分用","isPublic":false}]}}"""
        const val OWNED_LIST_NO_TOTAL =
            """{"meta":{"status":200},"data":{"mylists":[{"id":42,"name":"自分用","isPublic":false}]}}"""
        const val WATCH_LATER_PAGE1_HAS_NEXT =
            """{"meta":{"status":200},"data":{"watchLater":{"totalCount":2,"hasNext":true,"items":[{"itemId":1,"addedAt":"2026-01-01T00:00:00Z","video":{"id":"sm1","title":"V1"}}]}}}"""
    }
}
