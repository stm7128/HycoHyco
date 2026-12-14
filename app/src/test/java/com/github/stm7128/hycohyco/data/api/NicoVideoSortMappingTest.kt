package com.github.stm7128.hycohyco.data.api

import com.github.stm7128.hycohyco.domain.model.VideoSortOrder
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [NicoVideoSortMapping] および [NicoUserApiClient] の並び替え送信値テスト。
 */
class NicoVideoSortMappingTest {

    @Test
    fun `投稿者動画14種すべての並び順が期待するAPIクエリ文字列へ変換される`() {
        val expected = mapOf(
            VideoSortOrder.REGISTERED_AT_DESC to NicoApiSortParam("registeredAt", "desc"),
            VideoSortOrder.REGISTERED_AT_ASC to NicoApiSortParam("registeredAt", "asc"),
            VideoSortOrder.VIEW_COUNT_DESC to NicoApiSortParam("viewCount", "desc"),
            VideoSortOrder.VIEW_COUNT_ASC to NicoApiSortParam("viewCount", "asc"),
            VideoSortOrder.COMMENT_TIME_DESC to NicoApiSortParam("lastCommentTime", "desc"),
            VideoSortOrder.COMMENT_TIME_ASC to NicoApiSortParam("lastCommentTime", "asc"),
            VideoSortOrder.COMMENT_COUNT_DESC to NicoApiSortParam("commentCount", "desc"),
            VideoSortOrder.COMMENT_COUNT_ASC to NicoApiSortParam("commentCount", "asc"),
            VideoSortOrder.LIKE_COUNT_DESC to NicoApiSortParam("likeCount", "desc"),
            VideoSortOrder.LIKE_COUNT_ASC to NicoApiSortParam("likeCount", "asc"),
            VideoSortOrder.MYLIST_COUNT_DESC to NicoApiSortParam("mylistCount", "desc"),
            VideoSortOrder.MYLIST_COUNT_ASC to NicoApiSortParam("mylistCount", "asc"),
            VideoSortOrder.DURATION_DESC to NicoApiSortParam("duration", "desc"),
            VideoSortOrder.DURATION_ASC to NicoApiSortParam("duration", "asc"),
        )

        assertEquals(VideoSortOrder.USER_VIDEO_SORT_ORDERS.toSet(), expected.keys)
        expected.forEach { (sortOrder, param) ->
            assertEquals(param, sortOrder.toUserVideoApiSortOrNull())
        }
    }

    @Test
    fun `未対応の並び順はnullになりHTTP送信前に失敗する`() = runBlocking {
        val unsupported = listOf(
            VideoSortOrder.ADDED_AT_DESC,
            VideoSortOrder.ADDED_AT_ASC,
            VideoSortOrder.TITLE_ASC,
            VideoSortOrder.TITLE_DESC,
            VideoSortOrder.MEMO_ASC,
            VideoSortOrder.MEMO_DESC,
        )
        var requestCount = 0
        val client = HttpClient(MockEngine) {
            engine {
                addHandler {
                    requestCount++
                    respond("{}", HttpStatusCode.OK)
                }
            }
        }

        client.use { httpClient ->
            val api = NicoUserApiClient(httpClient)
            unsupported.forEach { order ->
                assertNull(order.toUserVideoApiSortOrNull())
                val videoErr = api.fetchUserVideos(userId = 1L, sortOrder = order).exceptionOrNull()
                val shortErr = api.fetchUserShorts(userId = 1L, sortOrder = order).exceptionOrNull()
                assertTrue(videoErr is IllegalArgumentException)
                assertTrue(shortErr is IllegalArgumentException)
            }
        }
        assertEquals(0, requestCount)
    }

    @Test
    fun `通常動画とショートの両方で全14軸のsortKeyとsortOrderがHTTP送信される`() = runBlocking {
        val sentParams = mutableListOf<Triple<String?, String?, String?>>()
        val client = HttpClient(MockEngine) {
            engine {
                addHandler { request ->
                    sentParams += Triple(
                        request.url.parameters["sortKey"],
                        request.url.parameters["sortOrder"],
                        request.url.parameters["selectContentType"],
                    )
                    respond(
                        content = VALID_EMPTY_PAGE,
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                }
            }
        }

        client.use { httpClient ->
            val api = NicoUserApiClient(httpClient)
            VideoSortOrder.USER_VIDEO_SORT_ORDERS.forEach { order ->
                val expected = requireNotNull(order.toUserVideoApiSortOrNull())
                val videoPage = api.fetchUserVideos(userId = 1582258L, page = 2, sortOrder = order).getOrThrow()
                assertEquals(0, videoPage.totalCount)
                assertEquals(Triple(expected.sortKey, expected.sortOrder, null), sentParams.last())

                val shortPage = api.fetchUserShorts(userId = 58474000L, page = 2, sortOrder = order).getOrThrow()
                assertEquals(0, shortPage.totalCount)
                assertEquals(Triple(expected.sortKey, expected.sortOrder, "short"), sentParams.last())
            }
        }
        assertEquals(VideoSortOrder.USER_VIDEO_SORT_ORDERS.size * 2, sentParams.size)
    }

    @Test
    fun `data欠損やmetaエラー時は空ページにせず失敗を返す`() = runBlocking {
        val replies = ArrayDeque(
            listOf(
                """{"meta":{"status":200}}""",
                """{"meta":{"status":400,"errorCode":"INVALID_PARAMETER"},"data":{"totalCount":0,"items":[]}}""",
            )
        )
        val client = HttpClient(MockEngine) {
            engine {
                addHandler {
                    respond(
                        content = replies.removeFirst(),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                }
            }
        }

        client.use { httpClient ->
            val api = NicoUserApiClient(httpClient)
            assertTrue(api.fetchUserVideos(userId = 1L).isFailure)
            val metaError = api.fetchUserVideos(userId = 1L).exceptionOrNull()
            assertTrue(metaError is NicoApiException)
            assertEquals(400, (metaError as NicoApiException).statusCode)
        }
    }

    private companion object {
        const val VALID_EMPTY_PAGE = """{"meta":{"status":200},"data":{"totalCount":0,"items":[]}}"""
    }
}
