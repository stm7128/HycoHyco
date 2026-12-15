package com.github.stm7128.hycohyco.data.api

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NicoCloudHistoryApiClientTest {

    @Test
    fun `1ページ取得で通常動画とショートおよび再生位置の有無と日時を正しく解釈する`() = runBlocking {
        val json = """
            {
              "meta": {"status": 200},
              "data": {
                "nextCursor": null,
                "items": [
                  {
                    "itemId": "hist-1",
                    "viewedAt": "2026-12-15T10:00:00+09:00",
                    "playbackPosition": 42.5,
                    "video": {
                      "id": "sm100",
                      "title": "通常動画",
                      "duration": 180,
                      "contentType": "long",
                      "owner": {"id": "1", "name": "投稿者A"}
                    }
                  },
                  {
                    "itemId": "hist-2",
                    "viewedAt": "2026-12-15T01:00:00Z",
                    "playbackPosition": 0.0,
                    "video": {
                      "id": "ss200",
                      "title": "ショート動画",
                      "duration": 30,
                      "contentType": "short"
                    }
                  },
                  {
                    "itemId": "hist-3",
                    "viewedAt": "invalid-date",
                    "video": {
                      "id": "sm300",
                      "title": "位置欠損動画",
                      "duration": 120
                    }
                  }
                ]
              }
            }
        """.trimIndent()
        val client = mockClient(ArrayDeque(listOf(HttpStatusCode.OK to json)))
        client.use { http ->
            val api = NicoCloudHistoryApiClient(http)
            val page = api.fetchWatchHistory("sess1", limit = 30).getOrThrow()

            assertFalse(page.hasNext)
            assertNull(page.nextCursor)
            assertEquals(3, page.rawItemCount)
            assertEquals(0, page.excludedCount)
            assertEquals(3, page.items.size)

            val first = page.items[0]
            assertEquals("sm100", first.video.contentId)
            assertFalse(first.video.isShort)
            assertTrue(first.isContentTypeExplicit)
            assertTrue(first.hasPlaybackPosition)
            assertEquals(42L, first.playbackPositionSec)
            assertEquals(42_500L, first.playbackPositionMs)
            assertNotNull(first.viewedAtEpochMs)

            val second = page.items[1]
            assertEquals("ss200", second.video.contentId)
            assertTrue(second.video.isShort)
            assertTrue(second.hasPlaybackPosition)
            assertEquals(0L, second.playbackPositionSec)
            assertEquals(0L, second.playbackPositionMs)
            assertEquals(first.viewedAtEpochMs, second.viewedAtEpochMs)

            val third = page.items[2]
            assertFalse(third.hasPlaybackPosition)
            assertNull(third.playbackPositionMs)
            assertEquals(0L, third.playbackPositionSec)
            assertFalse(third.isContentTypeExplicit)
            // 時刻変換不能時は現在時刻で代用しない
            assertNull(third.viewedAtEpochMs)
        }
    }

    @Test
    fun `複数ページ取得でcursorを引き回し終端まで辿れる`() = runBlocking {
        val requests = mutableListOf<String>()
        val replies = ArrayDeque(
            listOf(
                HttpStatusCode.OK to """{"meta":{"status":200},"data":{"nextCursor":"cur_2","items":[{"itemId":"1","viewedAt":"2026-12-15T10:00:00+09:00","video":{"id":"sm1","title":"1"}}]}}""",
                HttpStatusCode.OK to """{"meta":{"status":200},"data":{"nextCursor":null,"items":[{"itemId":"2","viewedAt":"2026-12-14T10:00:00+09:00","video":{"id":"sm2","title":"2"}}]}}""",
            )
        )
        val client = mockClient(replies, requests)
        client.use { http ->
            val api = NicoCloudHistoryApiClient(http)
            val page1 = api.fetchWatchHistory("sess1", cursor = null, limit = 50).getOrThrow()
            assertTrue(page1.hasNext)
            assertEquals("cur_2", page1.nextCursor)
            assertFalse(requests[0].contains("cursor="))
            assertTrue(requests[0].contains("limit=50"))

            val page2 = api.fetchWatchHistory("sess1", cursor = page1.nextCursor, limit = 50).getOrThrow()
            assertFalse(page2.hasNext)
            assertNull(page2.nextCursor)
            assertTrue(requests[1].contains("cursor=cur_2"))
        }
    }

    @Test
    fun `空配列は正常成功としdata欠損やitems欠損は失敗として区別する`() = runBlocking {
        val replies = ArrayDeque(
            listOf(
                HttpStatusCode.OK to """{"meta":{"status":200},"data":{"nextCursor":null,"items":[]}}""",
                HttpStatusCode.OK to """{"meta":{"status":200},"data":null}""",
                HttpStatusCode.OK to """{"meta":{"status":200},"data":{"nextCursor":null}}""",
            )
        )
        val client = mockClient(replies)
        client.use { http ->
            val api = NicoCloudHistoryApiClient(http)
            val emptyOk = api.fetchWatchHistory("sess1").getOrThrow()
            assertTrue(emptyOk.items.isEmpty())
            assertEquals(0, emptyOk.rawItemCount)
            assertFalse(emptyOk.hasNext)

            assertTrue(api.fetchWatchHistory("sess1").isFailure)
            assertTrue(api.fetchWatchHistory("sess1").isFailure)
        }
    }

    @Test
    fun `HTTPエラーとmetaエラーを失敗として返しRetryAfterを保持する`() = runBlocking {
        val replies = ArrayDeque(
            listOf(
                HttpStatusCode.TooManyRequests to """{"meta":{"status":429}}""",
                HttpStatusCode.OK to """{"meta":{"status":403,"errorCode":"FORBIDDEN"},"data":null}""",
            )
        )
        val headers = mapOf(0 to headersOf(HttpHeaders.RetryAfter, "120"))
        val client = mockClient(replies, responseHeaders = headers)
        client.use { http ->
            val api = NicoCloudHistoryApiClient(http)
            val rateLimited = api.fetchWatchHistory("sess1")
            assertTrue(rateLimited.isFailure)
            val ex429 = rateLimited.exceptionOrNull() as NicoApiException
            assertEquals(429, ex429.statusCode)
            assertEquals(120L, ex429.retryAfterSeconds)

            val metaErr = api.fetchWatchHistory("sess1")
            assertTrue(metaErr.isFailure)
            val ex403 = metaErr.exceptionOrNull() as NicoApiException
            assertEquals(403, ex403.statusCode)
        }
    }

    @Test
    fun `削除済み動画や空IDを除外し除外前件数と理由および同一動画重複を保持する`() = runBlocking {
        val json = """
            {
              "meta": {"status": 200},
              "data": {
                "nextCursor": "next1",
                "items": [
                  {"itemId": "1", "viewedAt": "2026-12-15T10:00:00+09:00", "video": null},
                  {"itemId": "2", "viewedAt": "2026-12-15T09:50:00+09:00", "video": {"id": "", "title": "空ID"}},
                  {"itemId": "3", "viewedAt": "2026-12-15T09:40:00+09:00", "playbackPosition": -3.0, "video": {"id": "sm10", "title": "再視聴1"}},
                  {"itemId": "4", "viewedAt": "2026-12-15T09:30:00+09:00", "playbackPosition": 15.0, "video": {"id": "sm10", "title": "再視聴2"}}
                ]
              }
            }
        """.trimIndent()
        val client = mockClient(ArrayDeque(listOf(HttpStatusCode.OK to json)))
        client.use { http ->
            val api = NicoCloudHistoryApiClient(http)
            val page = api.fetchWatchHistory("sess1").getOrThrow()

            assertEquals(4, page.rawItemCount)
            assertEquals(2, page.excludedCount)
            assertEquals(1, page.exclusionReasons["MISSING_VIDEO"])
            assertEquals(1, page.exclusionReasons["BLANK_VIDEO_ID"])
            assertEquals(2, page.items.size)
            assertFalse(page.items[0].hasPlaybackPosition)
            assertTrue(page.items[1].hasPlaybackPosition)
            assertEquals(15_000L, page.items[1].playbackPositionMs)
        }
    }

    private fun mockClient(
        replies: ArrayDeque<Pair<HttpStatusCode, String>>,
        recordedUrls: MutableList<String>? = null,
        responseHeaders: Map<Int, io.ktor.http.Headers> = emptyMap(),
    ): HttpClient {
        var index = 0
        return HttpClient(MockEngine) {
            engine {
                addHandler { request ->
                    recordedUrls?.add(request.url.toString())
                    val currentIdx = index++
                    val (status, body) = replies.removeFirst()
                    val baseHeaders = headersOf(HttpHeaders.ContentType, "application/json")
                    val extra = responseHeaders[currentIdx]
                    val merged = if (extra != null) {
                        io.ktor.http.Headers.build {
                            appendAll(baseHeaders)
                            appendAll(extra)
                        }
                    } else {
                        baseHeaders
                    }
                    respond(content = body, status = status, headers = merged)
                }
            }
        }
    }
}
