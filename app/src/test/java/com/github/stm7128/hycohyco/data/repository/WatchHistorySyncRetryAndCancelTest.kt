package com.github.stm7128.hycohyco.data.repository

import androidx.work.ListenableWorker
import com.github.stm7128.hycohyco.data.api.CloudRateLimitTracker
import com.github.stm7128.hycohyco.data.api.NicoCloudHistoryApiClient
import com.github.stm7128.hycohyco.data.sync.WatchHistorySyncWorker
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncFailureReason
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncInterval
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncState
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncStatus
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncSummary
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncTrigger
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WatchHistorySyncRetryAndCancelTest {

    @Test
    fun `手動中止でNonCancellable保存と解放を行い保存失敗時もCancellationExceptionを再送出する`() = runTest {
        val trackerScope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val tracker = AccountSessionTracker().apply {
            bindSessionFlow(MutableStateFlow(UserSession(100L, userSessionCookie = "cookieA")), trackerScope)
        }
        val gate = CompletableDeferred<Unit>()
        val storage = InMemoryWatchHistorySyncStorage().apply {
            states[100L] = WatchHistorySyncState(accountId = 100L, lastSyncSuccessAt = 1234L)
        }
        val engine = MockEngine {
            gate.await()
            respond("""{"meta":{"status":200},"data":{"nextCursor":null,"items":[]}}""", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        }
        HttpClient(engine).use { http ->
            val repo = WatchHistorySyncRepositoryImpl(
                apiClient = NicoCloudHistoryApiClient(http),
                storage = storage,
                libraryRepository = CountingSyncLibraryRepo(),
                accountSessionTracker = tracker,
                rateLimitTracker = CloudRateLimitTracker(),
                retryDelayMs = 0L,
                ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            )

            val job = async { repo.sync(WatchHistorySyncTrigger.MANUAL_SYNC) }
            yield()
            assertTrue(repo.syncProgress.value.isRunning)
            repo.cancelActiveSync()

            var cancelled = false
            try {
                job.await()
            } catch (_: CancellationException) {
                cancelled = true
            }
            assertTrue(cancelled)
            assertFalse(repo.syncProgress.value.isRunning)
            assertEquals(WatchHistorySyncStatus.CANCELLED, storage.getSyncState(100L).lastSyncStatus)
            assertEquals(1234L, storage.getSyncState(100L).lastSyncSuccessAt)

            // 取消保存が失敗しても CancellationException を失わない
            val failingStorage = object : WatchHistorySyncStorage by storage {
                override fun recordOutcomeWithoutAdvancingSuccess(accountId: Long, status: WatchHistorySyncStatus, message: String) {
                    throw IOException("DB書込失敗")
                }
            }
            val repo2 = WatchHistorySyncRepositoryImpl(
                apiClient = NicoCloudHistoryApiClient(http),
                storage = failingStorage,
                libraryRepository = CountingSyncLibraryRepo(),
                accountSessionTracker = tracker,
                rateLimitTracker = CloudRateLimitTracker(),
                retryDelayMs = 0L,
                ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            )
            val job2 = async { repo2.sync(WatchHistorySyncTrigger.MANUAL_SYNC) }
            yield()
            repo2.cancelActiveSync()
            var cancelled2 = false
            try {
                job2.await()
            } catch (_: CancellationException) {
                cancelled2 = true
            }
            assertTrue(cancelled2)
            assertFalse(repo2.syncProgress.value.isRunning)
        }
    }

    @Test
    fun `Workerの早期終了経路も周期内3試行を上限とする`() {
        assertEquals(ListenableWorker.Result.retry(), WatchHistorySyncWorker.retryOrFinish(0))
        assertEquals(ListenableWorker.Result.retry(), WatchHistorySyncWorker.retryOrFinish(1))
        assertEquals(ListenableWorker.Result.success(), WatchHistorySyncWorker.retryOrFinish(2))
        assertEquals(ListenableWorker.Result.success(), WatchHistorySyncWorker.retryOrFinish(10))
    }

    @Test
    fun `Worker再試行判定は一時障害のみ3試行までretryし401や形式不整合や部分反映は再試行しない`() {
        val transient = WatchHistorySyncSummary(
            status = WatchHistorySyncStatus.FAILED,
            failureReason = WatchHistorySyncFailureReason.TRANSIENT_ERROR,
        )
        assertEquals(ListenableWorker.Result.retry(), WatchHistorySyncWorker.decidePeriodicWorkResult(transient, 0))
        assertEquals(ListenableWorker.Result.retry(), WatchHistorySyncWorker.decidePeriodicWorkResult(transient, 1))
        assertEquals(ListenableWorker.Result.success(), WatchHistorySyncWorker.decidePeriodicWorkResult(transient, 2))

        val authErr = WatchHistorySyncSummary(
            status = WatchHistorySyncStatus.FAILED,
            requiresRelogin = true,
            failureReason = WatchHistorySyncFailureReason.AUTH_REQUIRED,
        )
        assertEquals(ListenableWorker.Result.failure(), WatchHistorySyncWorker.decidePeriodicWorkResult(authErr, 0))

        val invalid = WatchHistorySyncSummary(
            status = WatchHistorySyncStatus.FAILED,
            failureReason = WatchHistorySyncFailureReason.INVALID_RESPONSE_OR_CURSOR,
        )
        assertEquals(ListenableWorker.Result.success(), WatchHistorySyncWorker.decidePeriodicWorkResult(invalid, 0))

        val partial = WatchHistorySyncSummary(
            status = WatchHistorySyncStatus.PARTIAL,
            failureReason = WatchHistorySyncFailureReason.LIMIT_REACHED,
        )
        assertEquals(ListenableWorker.Result.success(), WatchHistorySyncWorker.decidePeriodicWorkResult(partial, 0))

        val rateLimited = WatchHistorySyncSummary(
            status = WatchHistorySyncStatus.FAILED,
            retryAfterSeconds = 60L,
            failureReason = WatchHistorySyncFailureReason.RATE_LIMITED,
        )
        assertEquals(ListenableWorker.Result.retry(), WatchHistorySyncWorker.decidePeriodicWorkResult(rateLimited, 0))
        assertEquals(ListenableWorker.Result.success(), WatchHistorySyncWorker.decidePeriodicWorkResult(rateLimited, 2))
    }

    @Test
    fun `偽時計で429待機期限境界を超えると再送信できる`() = runTest {
        var nowMs = 10_000L
        var calls = 0
        val engine = MockEngine {
            calls++
            if (calls == 1) {
                respond(
                    """{"meta":{"status":429}}""",
                    HttpStatusCode.TooManyRequests,
                    headersOf(HttpHeaders.ContentType to listOf("application/json"), HttpHeaders.RetryAfter to listOf("10")),
                )
            } else {
                respond("""{"meta":{"status":200},"data":{"nextCursor":null,"items":[]}}""", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            }
        }
        val trackerScope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val tracker = AccountSessionTracker().apply {
            bindSessionFlow(MutableStateFlow(UserSession(100L, userSessionCookie = "cookieA")), trackerScope)
        }
        HttpClient(engine).use { http ->
            val storage = InMemoryWatchHistorySyncStorage().apply {
                updateSyncSettings(100L, WatchHistorySyncInterval.EVERY_6H, wifiOnly = false)
            }
            val repo = WatchHistorySyncRepositoryImpl(
                apiClient = NicoCloudHistoryApiClient(http),
                storage = storage,
                libraryRepository = CountingSyncLibraryRepo(),
                accountSessionTracker = tracker,
                rateLimitTracker = CloudRateLimitTracker(clockMs = { nowMs }),
                clockMs = { nowMs },
                retryDelayMs = 0L,
                ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            )
            val first = repo.sync(WatchHistorySyncTrigger.PERIODIC)
            assertEquals(WatchHistorySyncFailureReason.RATE_LIMITED, first.failureReason)
            assertEquals(1, calls)

            nowMs = 19_999L
            val blocked = repo.sync(WatchHistorySyncTrigger.PERIODIC)
            assertEquals(WatchHistorySyncFailureReason.RATE_LIMITED, blocked.failureReason)
            assertEquals(1, calls)

            nowMs = 20_000L
            val recovered = repo.sync(WatchHistorySyncTrigger.PERIODIC)
            assertEquals(WatchHistorySyncStatus.SUCCESS, recovered.status)
            assertEquals(2, calls)
        }
    }
}
