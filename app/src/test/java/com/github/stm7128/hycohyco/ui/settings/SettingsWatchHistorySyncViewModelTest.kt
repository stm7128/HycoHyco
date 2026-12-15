package com.github.stm7128.hycohyco.ui.settings

import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.WatchHistoryContentType
import com.github.stm7128.hycohyco.domain.model.WatchHistoryDeleteScope
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncFailureReason
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncInterval
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncProgress
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncState
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncStatus
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncSummary
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncTrigger
import com.github.stm7128.hycohyco.domain.repository.WatchHistoryLocalProgressStore
import com.github.stm7128.hycohyco.domain.repository.WatchHistorySyncRepository
import com.github.stm7128.hycohyco.domain.repository.WatchHistorySyncSettingsController
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import com.github.stm7128.hycohyco.domain.usecase.SyncWatchHistoryUseCase
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsWatchHistorySyncViewModelTest {

    @Test
    fun `旧世代の進捗を表示せず終了済み実行の中止確認を破棄する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val sessions = MutableStateFlow(UserSession(userId = 100L, userSessionCookie = "cookieA"))
        val tracker = AccountSessionTracker().apply { bindSessionFlow(sessions, scope) }
        val repo = FakeSettingsSyncRepository().apply {
            stateFlows[100L] = MutableStateFlow(WatchHistorySyncState(accountId = 100L))
            stateFlows[200L] = MutableStateFlow(WatchHistorySyncState(accountId = 200L))
        }
        val vm = SettingsWatchHistorySyncViewModel(
            syncUseCase = SyncWatchHistoryUseCase(repo),
            settingsController = FakeSettingsController(repo),
            progressStore = FakeProgressStore(),
            accountSessionTracker = tracker,
            requestScope = scope,
        )
        val oldGeneration = tracker.currentGuard().generation
        repo.publishProgress(WatchHistorySyncProgress(
            isRunning = true, accountId = 100L, sessionGeneration = oldGeneration, runId = 1L,
        ))
        vm.syncNow()
        assertTrue(vm.uiState.value.showSyncRunningDialog)

        sessions.value = UserSession(userId = 200L, userSessionCookie = "cookieB")
        assertFalse(vm.uiState.value.syncProgress.isRunning)
        assertFalse(vm.uiState.value.showSyncRunningDialog)
        repo.publishProgress(WatchHistorySyncProgress(
            isRunning = true, accountId = 100L, sessionGeneration = oldGeneration, runId = 1L,
        ))
        assertFalse(vm.uiState.value.syncProgress.isRunning)
        val current = WatchHistorySyncProgress(
            isRunning = true, accountId = 200L, sessionGeneration = tracker.currentGuard().generation, runId = 2L,
        )
        repo.publishProgress(current)
        vm.syncNow()
        assertTrue(vm.uiState.value.showSyncRunningDialog)
        repo.publishProgress(current.copy(runId = 3L))
        assertFalse(vm.uiState.value.showSyncRunningDialog)
        vm.cancelRunningSync()
        assertNull(repo.cancelledRun)
    }

    @Test
    fun `WiFi保留・認証切れ・連打抑止・設定保存失敗・アカウント変更と遅延結果破棄を検証する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val sessionFlow = MutableStateFlow(UserSession(userId = 100L, nickname = "A", userSessionCookie = "cookieA"))
        val tracker = AccountSessionTracker().apply { bindSessionFlow(sessionFlow, scope) }
        val repo = FakeSettingsSyncRepository().apply {
            stateFlows[100L] = MutableStateFlow(WatchHistorySyncState(accountId = 100L, lastSyncSuccessAt = 5000L))
        }
        val settingsCtrl = FakeSettingsController(repo)
        val progressStore = FakeProgressStore()

        val vm = SettingsWatchHistorySyncViewModel(
            syncUseCase = SyncWatchHistoryUseCase(repo),
            settingsController = settingsCtrl,
            progressStore = progressStore,
            accountSessionTracker = tracker,
            requestScope = scope,
        )

        // 1. Wi-Fi 保留（DB の lastSyncSuccessAt は変わらない）
        repo.nextSyncResult = {
            WatchHistorySyncSummary(
                status = WatchHistorySyncStatus.FAILED,
                failureReason = WatchHistorySyncFailureReason.WIFI_REQUIRED,
                message = "Wi-Fi 接続時のみ同期する設定のため送信を保留しました",
            )
        }
        vm.syncNow()
        assertTrue(vm.uiState.value.lastOperationFeedback?.contains("保留") == true)
        assertEquals(5000L, vm.uiState.value.syncState.lastSyncSuccessAt)

        // 2. 認証切れ
        repo.nextSyncResult = {
            WatchHistorySyncSummary(
                status = WatchHistorySyncStatus.FAILED,
                requiresRelogin = true,
                failureReason = WatchHistorySyncFailureReason.AUTH_REQUIRED,
            )
        }
        vm.syncNow()
        assertTrue(vm.uiState.value.lastOperationFeedback?.contains("再ログイン") == true)

        // 3. 連打抑止 & 遅延結果の破棄（アカウント A -> B 切替）
        val gate = CompletableDeferred<WatchHistorySyncSummary>()
        repo.syncCalls = 0
        repo.nextSyncResult = { gate.await() }
        vm.syncNow()
        vm.syncNow()
        assertEquals(1, repo.syncCalls)

        // 確認ダイアログを開いてから B へ切替
        vm.requestClearImported()
        assertTrue(vm.uiState.value.showClearImportedDialog)

        sessionFlow.value = UserSession(userId = 200L, nickname = "B", userSessionCookie = "cookieB")
        assertFalse(vm.uiState.value.showClearImportedDialog)
        assertNull(vm.uiState.value.lastOperationFeedback)
        assertFalse(vm.uiState.value.isSyncSubmitting)

        // B の設定がまだ読み込まれる前は操作を受け付けない
        vm.syncNow()
        assertEquals(1, repo.syncCalls)

        // 旧結果が遅延到着しても B の表示を上書きしない
        gate.complete(WatchHistorySyncSummary(status = WatchHistorySyncStatus.SUCCESS, message = "Aの結果"))
        assertNull(vm.uiState.value.lastOperationFeedback)

        // 4. B の設定読み込み完了後、設定保存失敗時に実際の保存値を表示する
        repo.stateFlows[200L] = MutableStateFlow(
            WatchHistorySyncState(accountId = 200L, autoSyncInterval = WatchHistorySyncInterval.EVERY_6H, wifiOnly = true, initialImportCompleted = true)
        )
        tracker.markExplicitSessionTransition()
        sessionFlow.value = UserSession(userId = 200L, nickname = "B", userSessionCookie = "cookieB")
        assertTrue(vm.uiState.value.isSyncStateLoaded)
        settingsCtrl.failNext = true
        vm.selectAutoSyncInterval(WatchHistorySyncInterval.EVERY_24H)
        assertEquals(WatchHistorySyncInterval.EVERY_6H, vm.uiState.value.syncState.autoSyncInterval)
        assertTrue(vm.uiState.value.lastOperationFeedback?.contains("保存に失敗") == true)
    }

    private class FakeSettingsSyncRepository : WatchHistorySyncRepository {
        val stateFlows = mutableMapOf<Long, MutableStateFlow<WatchHistorySyncState>>()
        private val _progress = MutableStateFlow(WatchHistorySyncProgress())
        override val syncProgress: StateFlow<WatchHistorySyncProgress> = _progress.asStateFlow()
        var cancelledRun: Long? = null
        fun publishProgress(progress: WatchHistorySyncProgress) { _progress.value = progress }
        var syncCalls = 0
        var nextSyncResult: suspend () -> WatchHistorySyncSummary = { WatchHistorySyncSummary(WatchHistorySyncStatus.SUCCESS) }

        override fun observeSyncState(accountId: Long): Flow<WatchHistorySyncState> =
            if (accountId in stateFlows) stateFlows.getValue(accountId) else kotlinx.coroutines.flow.emptyFlow()

        override suspend fun getSyncState(accountId: Long): WatchHistorySyncState =
            stateFlows[accountId]?.value ?: WatchHistorySyncState(accountId = accountId)

        override suspend fun sync(
            trigger: WatchHistorySyncTrigger,
            fullReimport: Boolean,
            expectedSession: SessionRequestGuard?,
        ): WatchHistorySyncSummary {
            syncCalls++
            return nextSyncResult()
        }

        override suspend fun cancelActiveSync() = Unit
        override suspend fun cancelSync(runId: Long) { cancelledRun = runId }
        override suspend fun updateSyncSettings(accountId: Long, interval: WatchHistorySyncInterval, wifiOnly: Boolean) {
            stateFlows.getOrPut(accountId) { MutableStateFlow(WatchHistorySyncState(accountId = accountId)) }
                .value = getSyncState(accountId).copy(autoSyncInterval = interval, wifiOnly = wifiOnly)
        }
    }

    private class FakeSettingsController(
        private val repo: FakeSettingsSyncRepository,
    ) : WatchHistorySyncSettingsController {
        var failNext = false
        override suspend fun updateSettingsAndReschedule(accountId: Long, interval: WatchHistorySyncInterval, wifiOnly: Boolean) {
            if (failNext) {
                failNext = false
                throw IOException("保存失敗")
            }
            repo.updateSyncSettings(accountId, interval, wifiOnly)
        }
    }

    private class FakeProgressStore : WatchHistoryLocalProgressStore {
        override suspend fun getLocalLastPosition(videoId: String): Long = 0L
        override suspend fun saveWatchProgressWithType(
            videoId: String, title: String, thumbnailUrl: String, durationMs: Long,
            positionMs: Long, ownerName: String, contentType: WatchHistoryContentType,
        ) = Unit
        override suspend fun deleteWatchHistoryForScope(videoId: String, scope: WatchHistoryDeleteScope): Boolean = true
        override suspend fun deleteWatchHistoriesForScope(videoIds: Collection<String>, scope: WatchHistoryDeleteScope): Int = 0
        override suspend fun clearAllWatchHistoryForScope(scope: WatchHistoryDeleteScope): Boolean = true
        override suspend fun clearImportedWatchHistory(accountId: Long, expectedSessionGeneration: Long?): Boolean = true
    }
}
