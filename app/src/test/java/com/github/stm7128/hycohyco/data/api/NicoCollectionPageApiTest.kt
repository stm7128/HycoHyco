package com.github.stm7128.hycohyco.data.api

import com.github.stm7128.hycohyco.domain.model.CollectionMetadata
import com.github.stm7128.hycohyco.domain.model.VideoSortOrder
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NicoCollectionPageApiTest {

    @Test
    fun `あとで見るの単発GETはmemo軸とCookieを送り欠損値と0を区別する`() = runBlocking {
        val requests = mutableListOf<Pair<String, String?>>()
        val replies = ArrayDeque(
            listOf(
                """{"meta":{"status":200},"data":{"watchLater":{"items":[{"itemId":0,"video":{"id":"sm1","title":"t1"}}]}}}""",
                """{"meta":{"status":200},"data":{"watchLater":{"totalCount":0,"hasNext":false,"items":[]}}}""",
                """{"meta":{"status":200},"data":{"watchLater":{"totalCount":1,"hasNext":false}}}""",
            )
        )
        val client = mockClient(requests, replies)

        client.use { http ->
            val api = NicoCollectionPageApi(http)
            val missing = api.fetchWatchLaterPage("sess1", page = 1, pageSize = 100, sortOrder = VideoSortOrder.MEMO_ASC).getOrThrow()
            assertNull(missing.totalCount)
            assertNull(missing.hasNext)
            assertEquals(1, missing.rawItemCount)
            assertNull(missing.items.single().cloudItemId)
            assertTrue(requests.last().first.contains("sortKey=memo"))
            assertTrue(requests.last().first.contains("sortOrder=asc"))
            assertEquals("user_session=sess1", requests.last().second)

            val zero = api.fetchWatchLaterPage("sess1", page = 1).getOrThrow()
            assertEquals(0, zero.totalCount)
            assertEquals(false, zero.hasNext)
            assertEquals(0, zero.rawItemCount)

            assertTrue(api.fetchWatchLaterPage("sess1", page = 1).isFailure)
        }
    }

    @Test
    fun `公開マイリストはCookieなしv2を使い自分用はCookieありv1とmylistCommentを使う`() = runBlocking {
        val requests = mutableListOf<Pair<String, String?>>()
        val replies = ArrayDeque(
            listOf(
                """{"meta":{"status":200},"data":{"mylist":{"id":10,"name":"公開","isPublic":true,"totalItemCount":2,"hasNext":false,"defaultSortKey":"viewCount","defaultSortOrder":"desc","items":[]}}}""",
                """{"meta":{"status":200},"data":{"mylist":{"id":20,"name":"自分","totalItemCount":5,"hasNext":true,"items":[{"itemId":99,"video":{"id":"sm9","title":"t"}}]}}}""",
            )
        )
        val client = mockClient(requests, replies)

        client.use { http ->
            val api = NicoCollectionPageApi(http)
            val pub = api.fetchPublicMylistPage(10L, page = 2, pageSize = 100, sortOrder = VideoSortOrder.MEMO_DESC).getOrThrow()
            assertNull(requests[0].second)
            assertTrue(requests[0].first.startsWith("https://nvapi.nicovideo.jp/v2/mylists/10"))
            assertTrue(requests[0].first.contains("sortKey=mylistComment"))
            val pubMeta = pub.metadata as CollectionMetadata.Mylist
            assertTrue(pubMeta.mylist.isPublic)
            assertTrue(pubMeta.isPublicKnown)
            assertEquals(VideoSortOrder.VIEW_COUNT_DESC, pubMeta.defaultSortOrder)

            val owned = api.fetchOwnedMylistPage("tok", 20L, page = 1).getOrThrow()
            assertEquals("user_session=tok", requests[1].second)
            assertTrue(requests[1].first.startsWith("https://nvapi.nicovideo.jp/v1/users/me/mylists/20"))
            val ownedMeta = owned.metadata as CollectionMetadata.Mylist
            assertFalse(ownedMeta.isPublicKnown)
            assertFalse(ownedMeta.mylist.isPublic)
            assertEquals(99L, owned.items.single().cloudItemId)
        }
    }

    @Test
    fun `シリーズと所有マイリスト一覧の単発GETがページ指定有無とmetaエラーを正しく扱う`() = runBlocking {
        val requests = mutableListOf<Pair<String, String?>>()
        val replies = ArrayDeque(
            listOf(
                """{"meta":{"status":200},"data":{"detail":{"id":321570,"title":"S"},"totalCount":107,"items":[{"video":{"id":"sm1","title":"A"}}]}}""",
                """{"meta":{"status":200},"data":{"totalCount":2,"mylists":[{"id":1,"name":"M1","isPublic":false,"itemsCount":3}]}}""",
                """{"meta":{"status":404,"errorCode":"NOT_FOUND"}}""",
            )
        )
        val client = mockClient(requests, replies)

        client.use { http ->
            val api = NicoCollectionPageApi(http)
            val series = api.fetchSeriesPage(321570L).getOrThrow()
            assertNull(requests[0].second)
            assertEquals("https://nvapi.nicovideo.jp/v1/series/321570", requests[0].first)
            assertNull(series.hasNext)
            assertEquals(107, series.totalCount)

            val mylists = api.fetchOwnedMylistsPage("tok", page = 1, pageSize = 100).getOrThrow()
            assertTrue(requests[1].first.contains("pageSize=50"))
            assertEquals(2, mylists.totalCount)
            assertEquals(1, mylists.mylists.single().id)
            assertFalse(mylists.mylists.single().isPublic)

            val failed = api.fetchSeriesPage(999L, page = 1, pageSize = 100)
            assertTrue(failed.exceptionOrNull() is NicoApiException)
        }
    }

    @Test
    fun `非空ID付き削除行はisDeletedとなり0秒動画や未知statusは再生可能として残る`() = runBlocking {
        val requests = mutableListOf<Pair<String, String?>>()
        val replies = ArrayDeque(
            listOf(
                """{"meta":{"status":200},"data":{"watchLater":{"totalCount":4,"hasNext":false,"items":[{"itemId":11,"status":"deleted","video":{"id":"sm11","title":"削除済み","duration":0}},{"itemId":12,"status":"public","video":{"id":"sm12","title":"0秒","duration":0}},{"itemId":13,"status":"unknown_state","video":{"id":"sm13","title":"未知"}},{"itemId":14,"video":{"id":"sm14","title":"欠損status"}}]}}}""",
            )
        )
        val client = mockClient(requests, replies)

        client.use { http ->
            val api = NicoCollectionPageApi(http)
            val page = api.fetchWatchLaterPage("sess", page = 1).getOrThrow()
            assertEquals(4, page.items.size)
            assertTrue(page.items[0].isDeleted)
            assertEquals(11L, page.items[0].cloudItemId)
            assertEquals("sm11", page.items[0].video?.contentId)
            assertFalse(page.items[1].isDeleted)
            assertEquals(0, page.items[1].video?.lengthSeconds)
            assertFalse(page.items[2].isDeleted)
            assertFalse(page.items[3].isDeleted)
        }
    }

    private fun mockClient(
        requests: MutableList<Pair<String, String?>>,
        replies: ArrayDeque<String>,
    ): HttpClient = HttpClient(MockEngine) {
        engine {
            addHandler { request ->
                requests += request.url.toString() to request.headers["Cookie"]
                respond(
                    content = replies.removeFirst(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )
            }
        }
    }
}
