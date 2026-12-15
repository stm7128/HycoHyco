package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.data.api.CloudRateLimitTracker
import com.github.stm7128.hycohyco.data.api.NicoCloudHistoryApiClient
import com.github.stm7128.hycohyco.data.sync.WatchHistoryAutoSyncCoordinator
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncFailureReason
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncInterval
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncStatus
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncTrigger
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.domain.repository.WatchHistoryAutoSyncPolicy
import com.github.stm7128.hycohyco.domain.repository.WatchHistorySyncScheduler
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.usecase.SyncWatchHistoryUseCase
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WatchHistorySyncConcurrencyAndConditionsTest {

    @Test
    fun `ページ間およびリトライ中のWiFi切断で後続GETを送らず成功時刻を更新しない`() = runTest {
        var wifiConnected = true
        var httpCalls = 0
        val storage = InMemoryWatchHistorySyncStorage()
        storage.updateSyncSettings(100L, WatchHistorySyncInterval.EVERY_6H, wifiOnly = true)
        val tracker = loggedInTracker(backgroundScope, 100L, "cookieA")

        val engine = MockEngine {
            httpCalls++
            wifiConnected = false
            respond(
                """{"meta":{"status":200},"data":{"nextCursor":"c2","items":[{"itemId":"1","viewedAt":"2026-12-15T10:00:00+09:00","video":{"id":"sm1","title":"1"}}]}}""",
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
                clockMs = { 5000L },
                retryDelayMs = 0L,
                isWifiConnected = { wifiConnected },
            )
            val res = repo.sync(WatchHistorySyncTrigger.MANUAL_SYNC)
            assertEquals(1, httpCalls)
            assertEquals(WatchHistorySyncStatus.FAILED, res.status)
            assertEquals(WatchHistorySyncFailureReason.WIFI_REQUIRED, res.failureReason)
            assertEquals(0L, storage.getSyncState(100L).lastSyncSuccessAt)
        }

        // 500 後のリトライ前にも Wi-Fi 切断を検知して再送しない
        wifiConnected = true
        httpCalls = 0
        val retryEngine = MockEngine {
            httpCalls++
            wifiConnected = false
            respond("""{"meta":{"status":500}}""", HttpStatusCode.InternalServerError, headersOf(HttpHeaders.ContentType, "application/json"))
        }
        HttpClient(retryEngine).use { http ->
            val repo = WatchHistorySyncRepositoryImpl(
                apiClient = NicoCloudHistoryApiClient(http),
                storage = storage,
                libraryRepository = CountingSyncLibraryRepo(),
                accountSessionTracker = tracker,
                rateLimitTracker = CloudRateLimitTracker(),
                retryDelayMs = 0L,
                isWifiConnected = { wifiConnected },
            )
            val res = repo.sync(WatchHistorySyncTrigger.MANUAL_SYNC)
            assertEquals(1, httpCalls)
            assertEquals(WatchHistorySyncFailureReason.WIFI_REQUIRED, res.failureReason)
        }
    }

    @Test
    fun `定期同期中にOFFから同値復帰しても旧自動実行を失効させ手動中のOFFと二重タップを制御する`() = runTest {
        val storage = InMemoryWatchHistorySyncStorage()
        storage.updateSyncSettings(100L, WatchHistorySyncInterval.EVERY_6H, wifiOnly = false)
        val tracker = loggedInTracker(backgroundScope, 100L, "cookieA")
        val pageGate = CompletableDeferred<Unit>()
        var httpCalls = 0

        val engine = MockEngine {
            httpCalls++
            pageGate.await()
            respond(
                """{"meta":{"status":200},"data":{"nextCursor":null,"items":[{"itemId":"1","viewedAt":"2026-12-15T10:00:00+09:00","video":{"id":"sm1","title":"1"}}]}}""",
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
                clockMs = { 7000L },
                retryDelayMs = 0L,
                ioDispatcher = UnconfinedTestDispatcher(testScheduler),
            )

            // 1. PERIODIC 実行中に OFF -> EVERY_6H (同値復帰)
            val periodicJob = async { repo.sync(WatchHistorySyncTrigger.PERIODIC) }
            kotlinx.coroutines.yield()
            val duplicateJob = async { repo.sync(WatchHistorySyncTrigger.MANUAL_SYNC) }
            val dupRes = duplicateJob.await()
            assertEquals(WatchHistorySyncFailureReason.ALREADY_RUNNING, dupRes.failureReason)

            repo.updateSyncSettings(100L, WatchHistorySyncInterval.OFF, wifiOnly = false)
            repo.updateSyncSettings(100L, WatchHistorySyncInterval.EVERY_6H, wifiOnly = false)
            pageGate.complete(Unit)

            val periodicRes = periodicJob.await()
            assertEquals(WatchHistorySyncStatus.CANCELLED, periodicRes.status)
            assertEquals(WatchHistorySyncFailureReason.CONDITION_INVALIDATED, periodicRes.failureReason)
            assertEquals(0L, storage.getSyncState(100L).lastSyncSuccessAt)
            assertEquals(1, httpCalls)

            // 2. 手動同期中の自動 OFF は手動同期を止めない
            val manualGate = CompletableDeferred<Unit>()
            val manualEngine = MockEngine {
                manualGate.await()
                respond("""{"meta":{"status":200},"data":{"nextCursor":null,"items":[]}}""", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            }
            HttpClient(manualEngine).use { mHttp ->
                val mRepo = WatchHistorySyncRepositoryImpl(
                    apiClient = NicoCloudHistoryApiClient(mHttp),
                    storage = storage,
                    libraryRepository = CountingSyncLibraryRepo(),
                    accountSessionTracker = tracker,
                    rateLimitTracker = CloudRateLimitTracker(),
                    clockMs = { 9000L },
                    retryDelayMs = 0L,
                )
                val auth = object : AuthRepository {
                    override val userSession: Flow<UserSession> = MutableStateFlow(UserSession(100L, userSessionCookie = "cookieA"))
                    override suspend fun importSessionCookie(cookieValue: String) = throw UnsupportedOperationException()
                    override suspend fun refreshProfile() = Result.success(UserSession())
                    override suspend fun logout() = Unit
                }
                val coordScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
                val scheduler = object : WatchHistorySyncScheduler {
                    var last: Triple<Long, WatchHistorySyncInterval, Boolean>? = null
                    override fun schedulePeriodic(accountId: Long, interval: WatchHistorySyncInterval, wifiOnly: Boolean) {
                        last = if (WatchHistoryAutoSyncPolicy.resolvePeriodicHours(interval) != null) Triple(accountId, interval, wifiOnly) else null
                    }
                    override fun cancelPeriodic() { last = null }
                }
                val coordinator = WatchHistoryAutoSyncCoordinator(auth, mRepo, SyncWatchHistoryUseCase(mRepo), scheduler, tracker, coordScope) { true }
                val manualJob = async { mRepo.sync(WatchHistorySyncTrigger.MANUAL_SYNC) }
                coordinator.updateSettingsAndReschedule(100L, WatchHistorySyncInterval.OFF, wifiOnly = true)
                manualGate.complete(Unit)
                assertEquals(WatchHistorySyncStatus.SUCCESS, manualJob.await().status)
                coordScope.cancel()
            }
        }
    }

    private fun loggedInTracker(scope: CoroutineScope, userId: Long, cookie: String): AccountSessionTracker {
        val trackerScope = CoroutineScope(scope.coroutineContext + UnconfinedTestDispatcher())
        return AccountSessionTracker().apply {
            bindSessionFlow(MutableStateFlow(UserSession(userId = userId, userSessionCookie = cookie)), trackerScope)
        }
    }
}
