package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.data.api.CloudRateLimitTracker
import com.github.stm7128.hycohyco.data.api.NicoCloudHistoryApiClient
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncFailureReason
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncState
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncStatus
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncTrigger
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 視聴履歴同期の複数ページ重複統合・停滞中断・途中取消後の再開の追加回帰テスト。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class WatchHistorySyncEdgeCasesTest {

    @Test
    fun `複数ページ間の重複動画は新しい視聴時刻を採用し重複件数を数える`() = runTest {
        val replies = ArrayDeque(
            listOf(
                """{"meta":{"status":200},"data":{"nextCursor":"c2","items":[{"itemId":"1","viewedAt":"2026-12-15T09:00:00+09:00","playbackPosition":10.0,"video":{"id":"sm1","title":"旧時刻"}}]}}""",
                """{"meta":{"status":200},"data":{"nextCursor":null,"items":[{"itemId":"2","viewedAt":"2026-12-15T11:00:00+09:00","playbackPosition":55.0,"video":{"id":"sm1","title":"新時刻"}},{"itemId":"3","viewedAt":"2026-12-15T10:00:00+09:00","video":{"id":"sm2","title":"別動画"}}]}}""",
            )
        )
        val storage = InMemoryWatchHistorySyncStorage()
        val library = CountingSyncLibraryRepo()
        val tracker = loggedInTracker(backgroundScope, 100L, "cookieA")
        val engine = MockEngine {
            respond(replies.removeFirst(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        }
        HttpClient(engine).use { http ->
            val repo = WatchHistorySyncRepositoryImpl(
                apiClient = NicoCloudHistoryApiClient(http),
                storage = storage,
                libraryRepository = library,
                accountSessionTracker = tracker,
                rateLimitTracker = CloudRateLimitTracker(),
                clockMs = { 10_000L },
                retryDelayMs = 0L,
                ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            )
            val summary = repo.sync(WatchHistorySyncTrigger.MANUAL_SYNC)
            assertEquals(WatchHistorySyncStatus.SUCCESS, summary.status)
            assertEquals(2, summary.addedCount)
            assertEquals(1, summary.duplicateCount)
            val importedSm1 = storage.imported[100L]!!["sm1"]!!
            assertEquals("新時刻", importedSm1.title)
            assertEquals(55_000L, importedSm1.lastPositionMs)
            assertEquals(1, library.notifyCount)
        }
    }

    @Test
    fun `hasNextありで件数0の停滞応答はPARTIAL中断し成功時刻を進めない`() = runTest {
        val storage = InMemoryWatchHistorySyncStorage().apply {
            states[100L] = WatchHistorySyncState(accountId = 100L, lastSyncSuccessAt = 7777L)
        }
        val tracker = loggedInTracker(backgroundScope, 100L, "cookieA")
        val engine = MockEngine {
            respond(
                """{"meta":{"status":200},"data":{"nextCursor":"cNext","items":[]}}""",
                HttpStatusCode.OK,
                headersOf(HttpHeaders.ContentType, "application/json"),
            )
        }
        HttpClient(engine).use { http ->
            val repo = WatchHistorySyncRepositoryImpl(
                apiClient = NicoCloudHistoryApiClient(http),
                storage = storage,
                libraryRepository = CountingSyncLibraryRepo(),
                accountSessionTracker = tracker,
                rateLimitTracker = CloudRateLimitTracker(),
                clockMs = { 20_000L },
                retryDelayMs = 0L,
                ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            )
            val summary = repo.sync(WatchHistorySyncTrigger.MANUAL_SYNC)
            assertEquals(WatchHistorySyncStatus.PARTIAL, summary.status)
            assertEquals(WatchHistorySyncFailureReason.INVALID_RESPONSE_OR_CURSOR, summary.failureReason)
            assertEquals(7777L, storage.getSyncState(100L).lastSyncSuccessAt)
        }
    }

    @Test
    fun `2ページ目取得中にキャンセルしても未確定ページを保存せず次回再実行で正常完了する`() = runTest {
        val page2Reached = CompletableDeferred<Unit>()
        val page2Gate = CompletableDeferred<Unit>()
        var calls = 0
        val storage = InMemoryWatchHistorySyncStorage().apply {
            states[100L] = WatchHistorySyncState(accountId = 100L, lastSyncSuccessAt = 1000L)
        }
        val library = CountingSyncLibraryRepo()
        val tracker = loggedInTracker(backgroundScope, 100L, "cookieA")
        val engine = MockEngine { req ->
            calls++
            val cursor = req.url.parameters["cursor"]
            when {
                cursor == null && calls == 1 -> respond(
                    """{"meta":{"status":200},"data":{"nextCursor":"c2","items":[{"itemId":"1","viewedAt":"2026-12-15T10:00:00+09:00","video":{"id":"sm1","title":"1"}}]}}""",
                    HttpStatusCode.OK,
                    headersOf(HttpHeaders.ContentType, "application/json"),
                )
                cursor == "c2" -> {
                    page2Reached.complete(Unit)
                    page2Gate.await()
                    respond("""{"meta":{"status":200},"data":{"nextCursor":null,"items":[]}}""", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                }
                else -> respond(
                    """{"meta":{"status":200},"data":{"nextCursor":null,"items":[{"itemId":"1","viewedAt":"2026-12-15T10:00:00+09:00","video":{"id":"sm1","title":"1"}}]}}""",
                    HttpStatusCode.OK,
                    headersOf(HttpHeaders.ContentType, "application/json"),
                )
            }
        }
        HttpClient(engine).use { http ->
            val dispatcher = UnconfinedTestDispatcher(testScheduler)
            val repo = WatchHistorySyncRepositoryImpl(
                apiClient = NicoCloudHistoryApiClient(http),
                storage = storage,
                libraryRepository = library,
                accountSessionTracker = tracker,
                rateLimitTracker = CloudRateLimitTracker(),
                clockMs = { 9000L },
                retryDelayMs = 0L,
                ioDispatcher = dispatcher,
            )

            var firstResult: com.github.stm7128.hycohyco.domain.model.WatchHistorySyncSummary? = null
            val firstJob = async(dispatcher) {
                repo.sync(WatchHistorySyncTrigger.MANUAL_SYNC).also { firstResult = it }
            }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                kotlinx.coroutines.withTimeout(5_000L) {
                    while (!page2Reached.isCompleted && !firstJob.isCompleted) kotlinx.coroutines.yield()
                }
            }
            assertTrue("2ページ目に到達するはず: calls=$calls, firstResult=$firstResult", page2Reached.isCompleted)
            assertEquals(2, calls)
            assertTrue(repo.syncProgress.value.isRunning)
            repo.cancelActiveSync()

            var caughtCancel = false
            try {
                firstJob.await()
            } catch (_: CancellationException) {
                caughtCancel = true
            }
            assertTrue(caughtCancel)
            assertFalse(repo.syncProgress.value.isRunning)
            assertTrue(storage.imported[100L].isNullOrEmpty())
            assertEquals(1000L, storage.getSyncState(100L).lastSyncSuccessAt)
            assertEquals(0, library.notifyCount)

            val resumed = repo.sync(WatchHistorySyncTrigger.MANUAL_SYNC)
            assertEquals(WatchHistorySyncStatus.SUCCESS, resumed.status)
            assertEquals(1, resumed.addedCount)
            assertEquals(9000L, storage.getSyncState(100L).lastSyncSuccessAt)
            assertEquals(1, library.notifyCount)
        }
    }

    private fun loggedInTracker(scope: CoroutineScope, userId: Long, cookie: String): AccountSessionTracker =
        AccountSessionTracker().apply {
            bindSessionFlow(
                MutableStateFlow(UserSession(userId = userId, userSessionCookie = cookie)),
                CoroutineScope(scope.coroutineContext + UnconfinedTestDispatcher()),
            )
        }
}
