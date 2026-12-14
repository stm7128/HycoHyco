package com.github.stm7128.hycohyco.ui.user

import com.github.stm7128.hycohyco.data.api.NicoCollectionPageApi
import com.github.stm7128.hycohyco.data.repository.CloudCollectionReader
import com.github.stm7128.hycohyco.domain.model.CloudMylist
import com.github.stm7128.hycohyco.domain.model.LoadedVideoCollection
import com.github.stm7128.hycohyco.domain.model.UserSeries
import com.github.stm7128.hycohyco.domain.model.VideoCollectionTarget
import com.github.stm7128.hycohyco.domain.model.VideoSortOrder
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryRepository
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.lang.reflect.Proxy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class UserDetailApiOrderF4Test {

    @Test
    fun `投稿者内のシリーズと公開マイリストは並び替え選択肢を持たずnull指定でAPI返却順を維持する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        // API順: smNew(2026-02) -> smOld(2026-01) (投稿日時昇順とは逆順、かつ105件でページ結合あり)
        val client = HttpClient(MockEngine) {
            engine {
                dispatcher = UnconfinedTestDispatcher(testScheduler)
                addHandler { request ->
                    val path = request.url.encodedPath
                    val page = request.url.parameters["page"]?.toIntOrNull()
                    val body = when {
                        path == "/v1/series/10" && page == null -> {
                            // 100件しか返さずページング方式へ切替させる
                            val items = (1..100).joinToString(",") { """{"video":{"id":"sm$it","title":"S$it","registeredAt":"2026-01-01T00:00:00Z"}}""" }
                            """{"meta":{"status":200},"data":{"detail":{"id":10,"title":"S"},"totalCount":105,"items":[$items]}}"""
                        }
                        path == "/v1/series/10" && page == 1 -> {
                            val items = (105 downTo 6).joinToString(",") { idx ->
                                val day = (idx % 28) + 1
                                """{"video":{"id":"sm$idx","title":"S$idx","registeredAt":"2026-01-${day.toString().padStart(2, '0')}T00:00:00Z"}}"""
                            }
                            """{"meta":{"status":200},"data":{"detail":{"id":10,"title":"S"},"totalCount":105,"items":[$items]}}"""
                        }
                        path == "/v1/series/10" && page == 2 -> {
                            val items = (5 downTo 1).joinToString(",") { idx ->
                                """{"video":{"id":"sm$idx","title":"S$idx","registeredAt":"2026-01-01T00:00:00Z"}}"""
                            }
                            """{"meta":{"status":200},"data":{"detail":{"id":10,"title":"S"},"totalCount":105,"items":[$items]}}"""
                        }
                        path == "/v2/mylists/20" -> {
                            val items = """{"itemId":1,"video":{"id":"smM2","title":"M2","registeredAt":"2026-02-01T00:00:00Z"}},{"itemId":2,"video":{"id":"smM1","title":"M1","registeredAt":"2026-01-01T00:00:00Z"}}"""
                            """{"meta":{"status":200},"data":{"mylist":{"id":20,"name":"M","isPublic":true,"totalItemCount":2,"hasNext":false,"items":[$items]}}}"""
                        }
                        else -> error("unexpected: $path page=$page")
                    }
                    respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                }
            }
        }
        val reader = CloudCollectionReader(NicoCollectionPageApi(client), null, null)
        val requestedSorts = mutableListOf<VideoSortOrder?>()
        val repo = object : CloudLibraryRepository by userF4UnusedProxy() {
            override suspend fun getVideoCollection(target: VideoCollectionTarget, sortOrder: VideoSortOrder?, expectedSession: SessionRequestGuard?): Result<LoadedVideoCollection> {
                requestedSorts += sortOrder
                return reader.load(target, sortOrder, expectedSession)
            }
        }
        val userState = UserDetailState(1L, repo, scope)

        userState.selectSeries(UserSeries(10L, "S"))
        assertEquals(listOf<VideoSortOrder?>(null), requestedSorts)
        assertTrue(userState.detailState.availableSortOrders.isEmpty())
        assertTrue(userState.detailState.collection?.isSortOrderUnspecified == true)
        assertEquals(105, userState.detailVideos.size)
        assertEquals("sm105", userState.detailVideos.first().contentId)
        assertEquals("sm1", userState.detailVideos.last().contentId)

        userState.selectMylist(CloudMylist(20L, "M", isPublic = true))
        assertEquals(listOf<VideoSortOrder?>(null, null), requestedSorts)
        assertTrue(userState.detailState.availableSortOrders.isEmpty())
        assertTrue(userState.detailState.collection?.isSortOrderUnspecified == true)
        assertEquals(listOf("smM2", "smM1"), userState.detailVideos.map { it.contentId })
    }
}

private inline fun <reified T> userF4UnusedProxy(): T = T::class.java.let { t ->
    t.cast(Proxy.newProxyInstance(t.classLoader, arrayOf(t)) { _, m, _ -> error("想定外: ${m.name}") })!!
}
