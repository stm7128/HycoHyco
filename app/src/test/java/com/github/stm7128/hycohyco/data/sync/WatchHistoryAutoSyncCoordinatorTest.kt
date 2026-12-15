package com.github.stm7128.hycohyco.data.sync

import com.github.stm7128.hycohyco.data.api.CloudRateLimitTracker
import com.github.stm7128.hycohyco.data.api.NicoCloudHistoryApiClient
import com.github.stm7128.hycohyco.data.repository.WatchHistorySyncRepositoryImpl
import com.github.stm7128.hycohyco.data.repository.WatchHistorySyncStorage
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
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchHistoryAutoSyncCoordinatorTest {

    @Test
    fun `ポリシー判定とアカウント切替および起動時重複防止とWiFi限定を検証する`() = runBlocking {
        assertEquals(1L, WatchHistoryAutoSyncPolicy.resolvePeriodicHours(WatchHistorySyncInterval.EVERY_1H))
        assertEquals(6L, WatchHistoryAutoSyncPolicy.resolvePeriodicHours(WatchHistorySyncInterval.EVERY_6H))
        assertEquals(12L, WatchHistoryAutoSyncPolicy.resolvePeriodicHours(WatchHistorySyncInterval.EVERY_12H))
        assertEquals(24L, WatchHistoryAutoSyncPolicy.resolvePeriodicHours(WatchHistorySyncInterval.EVERY_24H))
        assertEquals(null, WatchHistoryAutoSyncPolicy.resolvePeriodicHours(WatchHistorySyncInterval.OFF))
        assertEquals(null, WatchHistoryAutoSyncPolicy.resolvePeriodicHours(WatchHistorySyncInterval.ON_LAUNCH))

        assertFalse(WatchHistoryAutoSyncPolicy.isWifiSatisfied(wifiOnly = true, isWifiConnected = false))
        assertTrue(WatchHistoryAutoSyncPolicy.isWifiSatisfied(wifiOnly = false, isWifiConnected = false))

        var wifiConnected = false
        var httpCalls = 0
        val sessionFlow = MutableStateFlow(UserSession(userId = 100L, userSessionCookie = "cookieA"))
        val dispatcher = Dispatchers.Unconfined
        val scope = CoroutineScope(SupervisorJob() + dispatcher)
        val tracker = AccountSessionTracker().apply { bindSessionFlow(sessionFlow, scope) }
        val storage = FakeSyncStorage()
        val scheduler = RecordingScheduler()

        val http = HttpClient(MockEngine) {
            engine {
                addHandler {
                    httpCalls++
                    respond("""{"meta":{"status":200},"data":{"nextCursor":null,"items":[]}}""", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                }
            }
        }
        http.use { client ->
            val repo = WatchHistorySyncRepositoryImpl(
                apiClient = NicoCloudHistoryApiClient(client),
                storage = storage,
                libraryRepository = NoopLibraryRepo(),
                accountSessionTracker = tracker,
                rateLimitTracker = CloudRateLimitTracker(),
                retryDelayMs = 0L,
                isWifiConnected = { wifiConnected },
                ioDispatcher = dispatcher,
            )
            val useCase = SyncWatchHistoryUseCase(repo)
            val coordinator = WatchHistoryAutoSyncCoordinator(
                authRepository = FakeAuthRepo(sessionFlow),
                syncRepository = repo,
                syncUseCase = useCase,
                scheduler = scheduler,
                sessionTracker = tracker,
                scope = scope,
                isWifiConnected = { wifiConnected },
            )

            // 初期 OFF -> cancel が呼ばれる
            assertTrue(scheduler.cancelCount >= 1)

            // 6時間ごとに変更 -> 予約登録
            coordinator.updateSettingsAndReschedule(100L, WatchHistorySyncInterval.EVERY_6H, wifiOnly = true)
            assertEquals(Triple(100L, WatchHistorySyncInterval.EVERY_6H, true), scheduler.lastScheduled)

            // Wi-Fi 未接続では手動同期も迂回せずブロック
            val blocked = repo.sync(WatchHistorySyncTrigger.MANUAL_SYNC)
            assertEquals(WatchHistorySyncStatus.FAILED, blocked.status)
            assertEquals(0, httpCalls)

            // Wi-Fi 接続で起動時同期ON -> 初回のみ実行され2回目呼び出しは重複抑止
            wifiConnected = true
            coordinator.updateSettingsAndReschedule(100L, WatchHistorySyncInterval.ON_LAUNCH, wifiOnly = true)
            coordinator.triggerOnAppLaunch()
            coordinator.triggerOnAppLaunch()
            kotlinx.coroutines.withTimeout(2_000L) {
                while (httpCalls < 1 || repo.syncProgress.value.isRunning) {
                    kotlinx.coroutines.delay(10L)
                }
            }
            assertEquals(1, httpCalls)

            // ログアウトで予約解除
            sessionFlow.value = UserSession()
            assertEquals(null, scheduler.lastScheduled)
            scope.cancel()
        }
    }

    private class RecordingScheduler : WatchHistorySyncScheduler {
        var lastScheduled: Triple<Long, WatchHistorySyncInterval, Boolean>? = null
        var cancelCount = 0

        override fun schedulePeriodic(accountId: Long, interval: WatchHistorySyncInterval, wifiOnly: Boolean) {
            if (accountId <= 0L || WatchHistoryAutoSyncPolicy.resolvePeriodicHours(interval) == null) {
                cancelPeriodic()
            } else {
                lastScheduled = Triple(accountId, interval, wifiOnly)
            }
        }

        override fun cancelPeriodic() {
            lastScheduled = null
            cancelCount++
        }
    }

    private class FakeSyncStorage : WatchHistorySyncStorage {
        private val states = mutableMapOf<Long, WatchHistorySyncState>()
        override fun getSyncState(accountId: Long) = states[accountId] ?: WatchHistorySyncState(accountId = accountId)
        override fun updateSyncSettings(accountId: Long, interval: WatchHistorySyncInterval, wifiOnly: Boolean) {
            states[accountId] = getSyncState(accountId).copy(autoSyncInterval = interval, wifiOnly = wifiOnly)
        }
        override fun recordOutcomeWithoutAdvancingSuccess(accountId: Long, status: WatchHistorySyncStatus, message: String) = Unit
        override fun commitSyncBatch(
            accountId: Long,
            candidates: List<ImportedWatchHistoryRecord>,
            completedAllPages: Boolean,
            excludedCount: Int,
            duplicateCount: Int,
            nowMs: Long,
            incompleteMessage: String?,
        ) = WatchHistorySyncSummary(status = WatchHistorySyncStatus.SUCCESS)
    }

    private class FakeAuthRepo(
        override val userSession: Flow<UserSession>,
    ) : AuthRepository {
        override suspend fun importSessionCookie(cookieValue: String) = throw UnsupportedOperationException()
        override suspend fun refreshProfile() = Result.success(UserSession())
        override suspend fun logout() = Unit
    }

    private class NoopLibraryRepo : LibraryRepository {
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
        override suspend fun notifyDataChanged() = Unit
    }
}
