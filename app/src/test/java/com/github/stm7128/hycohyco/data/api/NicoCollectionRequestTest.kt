package com.github.stm7128.hycohyco.data.api

import com.github.stm7128.hycohyco.domain.model.VideoSortOrder
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * コレクション・投稿者一覧 API の既定リクエスト（URL・ページ・short 指定・ヘッダー）検査。
 *
 * 既知の制限や不具合（10ページ固定打ち切り等）は正解として固定せず、
 * 1 ページ完結の正常系リクエスト契約と基本デコードのみを検証する。
 */
class NicoCollectionRequestTest {

    @Test
    fun `投稿者動画は既定URLとページ25件と登録日時降順をCookieなしで送る`() = runBlocking {
        val requests = mutableListOf<RecordedRequest>()
        val client = mockJsonClient(requests, USER_VIDEOS_RESPONSE)

        client.use { httpClient ->
            val page = NicoUserApiClient(httpClient).fetchUserVideos(userId = 1582258L).getOrThrow()
            val req = requests.single()

            assertEquals(HttpMethod.Get, req.method)
            assertEquals("nvapi.nicovideo.jp", req.host)
            assertEquals("/v3/users/1582258/videos", req.path)
            assertEquals("25", req.params["pageSize"])
            assertEquals("1", req.params["page"])
            assertEquals("registeredAt", req.params["sortKey"])
            assertEquals("desc", req.params["sortOrder"])
            assertNull(req.params["selectContentType"])
            assertCommonHeaders(req, expectedCookie = null)

            assertEquals(281, page.totalCount)
            assertEquals(listOf("sm100"), page.videos.map { it.contentId })
        }
    }

    @Test
    fun `投稿者ショートはselectContentTypeにshortを明示し並び替え指定を引き継ぐ`() = runBlocking {
        val requests = mutableListOf<RecordedRequest>()
        val client = mockJsonClient(requests, USER_SHORTS_RESPONSE)

        client.use { httpClient ->
            val page = NicoUserApiClient(httpClient).fetchUserShorts(
                userId = 58474000L,
                page = 2,
                pageSize = 10,
                sortOrder = VideoSortOrder.VIEW_COUNT_ASC,
            ).getOrThrow()
            val req = requests.single()

            assertEquals("/v3/users/58474000/videos", req.path)
            assertEquals("short", req.params["selectContentType"])
            assertEquals("2", req.params["page"])
            assertEquals("10", req.params["pageSize"])
            assertEquals("viewCount", req.params["sortKey"])
            assertEquals("asc", req.params["sortOrder"])
            assertNull(req.headers["Cookie"])

            assertEquals(18, page.totalCount)
            assertEquals(listOf("ss200"), page.videos.map { it.contentId })
            assertTrue(page.videos.single().isShort)
        }
    }

    @Test
    fun `シリーズ詳細と動画一覧はv1シリーズURLをページ未指定で呼び出す`() = runBlocking {
        val requests = mutableListOf<RecordedRequest>()
        val client = mockJsonClient(requests, SERIES_DETAIL_RESPONSE, SERIES_DETAIL_RESPONSE)

        client.use { httpClient ->
            val api = NicoUserApiClient(httpClient)
            val (series, videos) = api.fetchSeriesDetail(seriesId = 321570L).getOrThrow()
            val videosOnly = api.fetchSeriesVideos(seriesId = 321570L).getOrThrow()

            assertEquals(2, requests.size)
            requests.forEach { req ->
                assertEquals(HttpMethod.Get, req.method)
                assertEquals("nvapi.nicovideo.jp", req.host)
                assertEquals("/v1/series/321570", req.path)
                assertNull(req.params["page"])
                assertNull(req.params["pageSize"])
                assertCommonHeaders(req, expectedCookie = null)
            }
            assertEquals(321570L, series.id)
            assertEquals(107, series.itemsCount)
            assertEquals(listOf("sm300"), videos.map { it.contentId })
            assertEquals(listOf("sm300"), videosOnly.map { it.contentId })
        }
    }

    @Test
    fun `あとで見るはpage1とpageSize100およびuser_session付きCookieを送信する`() = runBlocking {
        val requests = mutableListOf<RecordedRequest>()
        val client = mockJsonClient(requests, WATCH_LATER_RESPONSE)

        client.use { httpClient ->
            val videos = NicoCloudApiClient(httpClient).fetchWatchLater(
                userSessionCookie = "sample_token",
            ).getOrThrow()
            val req = requests.single()

            assertEquals(HttpMethod.Get, req.method)
            assertEquals("nvapi.nicovideo.jp", req.host)
            assertEquals("/v1/users/me/watch-later", req.path)
            assertEquals("1", req.params["page"])
            assertEquals("100", req.params["pageSize"])
            assertCommonHeaders(req, expectedCookie = "user_session=sample_token")
            assertEquals(listOf("sm400"), videos.map { it.contentId })
        }
    }

    @Test
    fun `公開マイリストは未ログイン時v2経路をCookieなしで呼び出す`() = runBlocking {
        val requests = mutableListOf<RecordedRequest>()
        val client = mockJsonClient(requests, MYLIST_DETAIL_RESPONSE, MYLIST_DETAIL_RESPONSE)

        client.use { httpClient ->
            val api = NicoCloudApiClient(httpClient)
            val (mylist, detailVideos) = api.fetchMylistDetail(
                userSessionCookie = "",
                mylistId = 24972054L,
            ).getOrThrow()
            val listVideos = api.fetchMylistVideos(
                userSessionCookie = "",
                mylistId = 24972054L,
            ).getOrThrow()

            assertEquals(2, requests.size)
            requests.forEach { req ->
                assertEquals(HttpMethod.Get, req.method)
                assertEquals("nvapi.nicovideo.jp", req.host)
                assertEquals("/v2/mylists/24972054", req.path)
                assertEquals("1", req.params["page"])
                assertEquals("100", req.params["pageSize"])
                assertCommonHeaders(req, expectedCookie = null)
            }
            assertEquals(24972054L, mylist.id)
            assertTrue(mylist.isPublic)
            assertEquals(listOf("sm500"), detailVideos.map { it.contentId })
            assertEquals(listOf("sm500"), listVideos.map { it.contentId })
        }
    }

    @Test
    fun `ログイン中のマイリスト取得はまず自分用v1経路へCookie付きで送信する`() = runBlocking {
        val requests = mutableListOf<RecordedRequest>()
        val client = mockJsonClient(requests, MYLIST_DETAIL_RESPONSE, MYLIST_DETAIL_RESPONSE)

        client.use { httpClient ->
            val api = NicoCloudApiClient(httpClient)
            val (mylist, detailVideos) = api.fetchMylistDetail(userSessionCookie = "user_session=abc", mylistId = 42L).getOrThrow()
            val listVideos = api.fetchMylistVideos(userSessionCookie = "abc", mylistId = 42L).getOrThrow()

            assertEquals(2, requests.size)
            requests.forEach { req ->
                assertEquals("/v1/users/me/mylists/42", req.path)
                assertEquals("1", req.params["page"])
                assertEquals("100", req.params["pageSize"])
                assertCommonHeaders(req, expectedCookie = "user_session=abc")
            }
            assertEquals(24972054L, mylist.id)
            assertEquals(listOf("sm500"), detailVideos.map { it.contentId })
            assertEquals(listOf("sm500"), listVideos.map { it.contentId })
        }
    }

    private fun assertCommonHeaders(req: RecordedRequest, expectedCookie: String?) {
        assertEquals(NicoApiConstants.FRONTEND_ID, req.headers["X-Frontend-Id"])
        assertEquals(NicoApiConstants.FRONTEND_VERSION, req.headers["X-Frontend-Version"])
        assertEquals(NicoApiConstants.REQUEST_WITH, req.headers["X-Request-With"])
        assertEquals(NicoApiConstants.REQUEST_WITH, req.headers["Origin"])
        assertEquals(expectedCookie, req.headers["Cookie"])
    }

    private fun mockJsonClient(
        requests: MutableList<RecordedRequest>,
        vararg bodies: String,
    ): HttpClient {
        val queue = ArrayDeque(bodies.toList())
        return HttpClient(MockEngine) {
            engine {
                addHandler { request ->
                    requests += RecordedRequest(
                        method = request.method,
                        host = request.url.host,
                        path = request.url.encodedPath,
                        params = request.url.parameters.entries()
                            .associate { it.key to it.value.firstOrNull().orEmpty() },
                        headers = request.headers.entries()
                            .associate { it.key to it.value.firstOrNull().orEmpty() },
                    )
                    val body = queue.removeFirstOrNull()
                        ?: error("想定外の HTTP リクエスト: ${request.url}")
                    respond(
                        content = body,
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                }
            }
        }
    }

    private data class RecordedRequest(
        val method: HttpMethod,
        val host: String,
        val path: String,
        val params: Map<String, String>,
        val headers: Map<String, String>,
    )

    private companion object {
        const val USER_VIDEOS_RESPONSE =
            """{"meta":{"status":200},"data":{"totalCount":281,"items":[{"essential":{"id":"sm100","title":"通常動画","registeredAt":"2025-01-01T00:00:00+09:00","duration":120}}]}}"""

        const val USER_SHORTS_RESPONSE =
            """{"meta":{"status":200},"data":{"totalCount":18,"items":[{"essential":{"id":"ss200","contentType":"short","title":"ショート動画","registeredAt":"2026-01-01T00:00:00+09:00","duration":30}}]}}"""

        const val SERIES_DETAIL_RESPONSE =
            """{"meta":{"status":200},"data":{"detail":{"id":321570,"title":"シリーズ"},"totalCount":107,"items":[{"video":{"id":"sm300","title":"シリーズ動画","registeredAt":"2024-01-01T00:00:00+09:00","duration":90}}]}}"""

        const val WATCH_LATER_RESPONSE =
            """{"meta":{"status":200},"data":{"watchLater":{"totalCount":1,"hasNext":false,"items":[{"itemId":10,"addedAt":"2026-01-01T00:00:00+09:00","video":{"id":"sm400","title":"あとで見る動画"}}]}}}"""

        const val MYLIST_DETAIL_RESPONSE =
            """{"meta":{"status":200},"data":{"mylist":{"id":24972054,"name":"公開マイリスト","isPublic":true,"totalItemCount":1,"hasNext":false,"items":[{"itemId":20,"addedAt":"2026-01-01T00:00:00+09:00","video":{"id":"sm500","title":"マイリスト動画"}}]}}}"""
    }
}
