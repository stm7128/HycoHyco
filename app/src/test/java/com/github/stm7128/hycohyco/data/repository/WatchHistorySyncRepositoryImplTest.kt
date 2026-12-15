package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.data.api.CloudRateLimitTracker
import com.github.stm7128.hycohyco.data.api.NicoCloudHistoryApiClient
import com.github.stm7128.hycohyco.domain.model.ImportedWatchHistoryRecord
import com.github.stm7128.hycohyco.domain.model.LocalPlaylist
import com.github.stm7128.hycohyco.domain.model.PlaylistVideoItem
import com.github.stm7128.hycohyco.domain.model.SearchHistoryItem
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncInterval
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncState
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncStatus
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncSummary
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncTrigger
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WatchHistorySyncRepositoryImplTest {

    @Test
    fun `同一データ2回実行で2回目は更新0件かつGETのみ送信し再視聴で更新する`() = runTest {
        val methods = mutableListOf<HttpMethod>()
        val pageJson = """
            {
              "meta": {"status": 200},
              "data": {
                "nextCursor": null,
                "items": [
                  {"itemId": "1", "viewedAt": "2026-12-15T10:00:00+09:00", "playbackPosition": 30.0, "video": {"id": "sm1", "title": "動画1", "duration": 120}},
                  {"itemId": "2", "viewedAt": "2026-12-15T09:00:00+09:00", "playbackPosition": 10.0, "video": {"id": "sm1", "title": "動画1", "duration": 120}}
                ]
              }
            }
        """.trimIndent()
        val updatedJson = """
            {
              "meta": {"status": 200},
              "data": {
                "nextCursor": null,
                "items": [
                  {"itemId": "3", "viewedAt": "2026-12-15T11:00:00+09:00", "playbackPosition": 60.0, "video": {"id": "sm1", "title": "動画1", "duration": 120}}
                ]
              }
            }
        """.trimIndent()
        val replies = ArrayDeque(listOf(HttpStatusCode.OK to pageJson, HttpStatusCode.OK to pageJson, HttpStatusCode.OK to updatedJson))
        val storage = InMemorySyncStorage()
        val library = CountingLibraryRepo()
        val tracker = loggedInTracker(backgroundScope, 100L, "cookieA")

        mockHttp(replies, methods).use { http ->
            val repo = WatchHistorySyncRepositoryImpl(
                apiClient = NicoCloudHistoryApiClient(http),
                storage = storage,
                libraryRepository = library,
                accountSessionTracker = tracker,
                rateLimitTracker = CloudRateLimitTracker(),
                clockMs = { 1_000_000L },
                retryDelayMs = 0L,
            )

            val first = repo.sync(WatchHistorySyncTrigger.MANUAL_IMPORT)
            assertEquals(WatchHistorySyncStatus.SUCCESS, first.status)
            assertEquals(1, first.addedCount)
            assertEquals(1, first.duplicateCount)
            assertEquals(1, library.notifyCount)

            val second = repo.sync(WatchHistorySyncTrigger.MANUAL_SYNC)
            assertEquals(WatchHistorySyncStatus.SUCCESS, second.status)
            assertEquals(0, second.addedCount)
            assertEquals(0, second.updatedCount)
            assertEquals(1, second.unchangedCount)
            assertEquals(1, library.notifyCount)

            val third = repo.sync(WatchHistorySyncTrigger.MANUAL_SYNC)
            assertEquals(1, third.updatedCount)
            assertEquals(2, library.notifyCount)
            assertTrue(methods.all { it == HttpMethod.Get })
        }
    }

    @Test
    fun `2ページ目失敗やカーソル循環時に成功時刻を進めず既存成功時刻を保持する`() = runTest {
        val replies = ArrayDeque(
            listOf(
                HttpStatusCode.OK to """{"meta":{"status":200},"data":{"nextCursor":"c1","items":[{"itemId":"1","viewedAt":"2026-12-15T10:00:00+09:00","video":{"id":"sm1","title":"1"}}]}}""",
                HttpStatusCode.BadRequest to """{"meta":{"status":400}}""",
                HttpStatusCode.OK to """{"meta":{"status":200},"data":{"nextCursor":"c1","items":[{"itemId":"1","viewedAt":"2026-12-15T10:00:00+09:00","video":{"id":"sm1","title":"1"}}]}}""",
                HttpStatusCode.OK to """{"meta":{"status":200},"data":{"nextCursor":"c1","items":[{"itemId":"2","viewedAt":"2026-12-15T09:00:00+09:00","video":{"id":"sm2","title":"2"}}]}}""",
            )
        )
        val storage = InMemorySyncStorage().apply {
            states[100L] = WatchHistorySyncState(accountId = 100L, lastSyncSuccessAt = 5555L, lastSyncedViewedAt = 4444L)
        }
        val tracker = loggedInTracker(backgroundScope, 100L, "cookieA")

        mockHttp(replies).use { http ->
            val repo = WatchHistorySyncRepositoryImpl(
                apiClient = NicoCloudHistoryApiClient(http),
                storage = storage,
                libraryRepository = CountingLibraryRepo(),
                accountSessionTracker = tracker,
                rateLimitTracker = CloudRateLimitTracker(),
                clockMs = { 9999L },
                retryDelayMs = 0L,
            )

            val failed = repo.sync(WatchHistorySyncTrigger.MANUAL_SYNC)
            assertEquals(WatchHistorySyncStatus.FAILED, failed.status)
            assertEquals(5555L, storage.getSyncState(100L).lastSyncSuccessAt)

            val looped = repo.sync(WatchHistorySyncTrigger.MANUAL_SYNC)
            assertEquals(WatchHistorySyncStatus.PARTIAL, looped.status)
            assertEquals(5555L, storage.getSyncState(100L).lastSyncSuccessAt)
        }
    }

    @Test
    fun `同期中のアカウント切替で旧処理の確定を防ぎ401と429と5xxリトライを適切に扱う`() = runTest {
        val sessionFlow = MutableStateFlow(UserSession(userId = 100L, userSessionCookie = "cookieA"))
        val trackerScope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val tracker = AccountSessionTracker().apply { bindSessionFlow(sessionFlow, trackerScope) }
        val storage = InMemorySyncStorage()
        val rateLimiter = CloudRateLimitTracker(clockMs = { 10_000L })

        val engine = MockEngine { request ->
            val cursor = request.url.parameters["cursor"]
            when (cursor) {
                null -> {
                    // 1ページ目応答後にアカウントをBへ切替
                    sessionFlow.value = UserSession(userId = 200L, userSessionCookie = "cookieB")
                    respond(
                        """{"meta":{"status":200},"data":{"nextCursor":"c2","items":[{"itemId":"1","viewedAt":"2026-12-15T10:00:00+09:00","video":{"id":"sm1","title":"1"}}]}}""",
                        HttpStatusCode.OK,
                        headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                }
                else -> respond("{}", HttpStatusCode.OK)
            }
        }
        HttpClient(engine).use { http ->
            val repo = WatchHistorySyncRepositoryImpl(
                apiClient = NicoCloudHistoryApiClient(http),
                storage = storage,
                libraryRepository = CountingLibraryRepo(),
                accountSessionTracker = tracker,
                rateLimitTracker = rateLimiter,
                retryDelayMs = 0L,
            )
            val switched = repo.sync(WatchHistorySyncTrigger.MANUAL_IMPORT)
            assertEquals(WatchHistorySyncStatus.CANCELLED, switched.status)
            assertTrue(storage.imported[100L].isNullOrEmpty())
            assertTrue(storage.imported[200L].isNullOrEmpty())
        }

        // 500リトライ成功 -> 401再ログイン要求 -> 429クールダウン抑止
        val replies = ArrayDeque(
            listOf(
                HttpStatusCode.InternalServerError to """{"meta":{"status":500}}""",
                HttpStatusCode.OK to """{"meta":{"status":200},"data":{"nextCursor":null,"items":[]}}""",
                HttpStatusCode.Unauthorized to """{"meta":{"status":401}}""",
                HttpStatusCode.TooManyRequests to """{"meta":{"status":429}}""",
            )
        )
        var callCount = 0
        val engine2 = MockEngine {
            callCount++
            val (status, body) = replies.removeFirst()
            val hdrs = if (status == HttpStatusCode.TooManyRequests) {
                headersOf(
                    HttpHeaders.ContentType to listOf("application/json"),
                    HttpHeaders.RetryAfter to listOf("30"),
                )
            } else {
                headersOf(HttpHeaders.ContentType, "application/json")
            }
            respond(body, status, hdrs)
        }
        HttpClient(engine2).use { http ->
            val repo = WatchHistorySyncRepositoryImpl(
                apiClient = NicoCloudHistoryApiClient(http),
                storage = storage,
                libraryRepository = CountingLibraryRepo(),
                accountSessionTracker = tracker,
                rateLimitTracker = rateLimiter,
                retryDelayMs = 0L,
            )
            assertEquals(WatchHistorySyncStatus.SUCCESS, repo.sync(WatchHistorySyncTrigger.MANUAL_SYNC).status)
            assertEquals(2, callCount)

            val unauth = repo.sync(WatchHistorySyncTrigger.MANUAL_SYNC)
            assertEquals(WatchHistorySyncStatus.FAILED, unauth.status)
            assertTrue(unauth.requiresRelogin)

            val rateLimited = repo.sync(WatchHistorySyncTrigger.MANUAL_SYNC)
            assertEquals(4, callCount)
            assertEquals(30L, rateLimited.retryAfterSeconds)

            // クールダウン中は HTTP 送信せず即座に 429 拒否
            val blocked = repo.sync(WatchHistorySyncTrigger.MANUAL_SYNC)
            assertEquals(4, callCount)
            assertFalse(blocked.requiresRelogin)
        }
    }

    private fun loggedInTracker(scope: CoroutineScope, userId: Long, cookie: String): AccountSessionTracker {
        val trackerScope = CoroutineScope(scope.coroutineContext + UnconfinedTestDispatcher())
        return AccountSessionTracker().apply {
            bindSessionFlow(MutableStateFlow(UserSession(userId = userId, userSessionCookie = cookie)), trackerScope)
        }
    }

    private fun mockHttp(
        replies: ArrayDeque<Pair<HttpStatusCode, String>>,
        methods: MutableList<HttpMethod>? = null,
    ): HttpClient = HttpClient(MockEngine) {
        engine {
            addHandler { request ->
                methods?.add(request.method)
                val (status, body) = replies.removeFirst()
                respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
            }
        }
    }

    private class InMemorySyncStorage : WatchHistorySyncStorage {
        val states = mutableMapOf<Long, WatchHistorySyncState>()
        val imported = mutableMapOf<Long, MutableMap<String, ImportedWatchHistoryRecord>>()

        override fun getSyncState(accountId: Long): WatchHistorySyncState =
            states[accountId] ?: WatchHistorySyncState(accountId = accountId)

        override fun updateSyncSettings(accountId: Long, interval: WatchHistorySyncInterval, wifiOnly: Boolean) {
            states[accountId] = getSyncState(accountId).copy(autoSyncInterval = interval, wifiOnly = wifiOnly)
        }

        override fun recordOutcomeWithoutAdvancingSuccess(accountId: Long, status: WatchHistorySyncStatus, message: String) {
            states[accountId] = getSyncState(accountId).copy(lastSyncStatus = status, lastSyncMessage = message)
        }

        override fun commitSyncBatch(
            accountId: Long,
            candidates: List<ImportedWatchHistoryRecord>,
            completedAllPages: Boolean,
            excludedCount: Int,
            duplicateCount: Int,
            nowMs: Long,
            incompleteMessage: String?,
        ): WatchHistorySyncSummary {
            val map = imported.getOrPut(accountId) { mutableMapOf() }
            var added = 0
            var updated = 0
            var unchanged = 0
            for (c in candidates) {
                val cur = map[c.videoId]
                when {
                    cur == null -> { map[c.videoId] = c; added++ }
                    cur.lastWatchedAt == c.lastWatchedAt && cur.lastPositionMs == c.lastPositionMs -> unchanged++
                    else -> { map[c.videoId] = c; updated++ }
                }
            }
            val prev = getSyncState(accountId)
            val status = if (completedAllPages) WatchHistorySyncStatus.SUCCESS else WatchHistorySyncStatus.PARTIAL
            states[accountId] = prev.copy(
                lastSyncSuccessAt = if (completedAllPages) nowMs else prev.lastSyncSuccessAt,
                lastSyncStatus = status,
                initialImportCompleted = completedAllPages || prev.initialImportCompleted,
            )
            return WatchHistorySyncSummary(
                status = status,
                addedCount = added,
                updatedCount = updated,
                unchangedCount = unchanged,
                excludedCount = excludedCount,
                duplicateCount = duplicateCount,
                message = incompleteMessage ?: "ok",
            )
        }
    }

    private class CountingLibraryRepo : LibraryRepository {
        var notifyCount = 0
        override fun getWatchHistory(): Flow<List<WatchHistoryItem>> = emptyFlow()
        override suspend fun getLastPosition(videoId: String) = 0L
        override suspend fun saveWatchProgress(videoId: String, title: String, thumbnailUrl: String, durationMs: Long, positionMs: Long, ownerName: String) = Unit
        override suspend fun deleteWatchHistory(videoId: String) = Unit
        override suspend fun clearAllWatchHistory() = Unit
        override fun getPlaylists(): Flow<List<LocalPlaylist>> = emptyFlow()
        override suspend fun createPlaylist(title: String) = ""
        override suspend fun deletePlaylist(playlistId: String) = Unit
        override suspend fun renamePlaylist(playlistId: String, newTitle: String) = Unit
        override suspend fun updatePlaylistOrder(playlistId: String, orderedVideoIds: List<String>) = Unit
        override fun getPlaylistVideos(playlistId: String): Flow<List<PlaylistVideoItem>> = emptyFlow()
        override suspend fun addVideoToPlaylist(playlistId: String, videoId: String, title: String, thumbnailUrl: String, durationMs: Long, ownerName: String, viewCounter: Int, commentCounter: Int, likeCounter: Int, mylistCounter: Int) = Unit
        override suspend fun removeVideoFromPlaylist(playlistId: String, videoId: String) = Unit
        override fun getSearchHistory(): Flow<List<SearchHistoryItem>> = emptyFlow()
        override suspend fun recordSearch(keyword: String) = Unit
        override suspend fun togglePinSearch(keyword: String) = Unit
        override suspend fun deleteSearch(keyword: String) = Unit
        override suspend fun clearSearchHistory() = Unit
        override suspend fun notifyDataChanged() { notifyCount++ }
    }
}
