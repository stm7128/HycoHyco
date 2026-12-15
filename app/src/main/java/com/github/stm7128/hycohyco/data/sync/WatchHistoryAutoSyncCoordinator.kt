package com.github.stm7128.hycohyco.data.sync

import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncInterval
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncTrigger
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.domain.repository.WatchHistoryAutoSyncPolicy
import com.github.stm7128.hycohyco.domain.repository.WatchHistorySyncRepository
import com.github.stm7128.hycohyco.domain.repository.WatchHistorySyncScheduler
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.usecase.SyncWatchHistoryUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 起動時同期・アカウント切替時の予約整合・設定変更反映を統括するコーディネーター。
 */
class WatchHistoryAutoSyncCoordinator(
    private val authRepository: AuthRepository,
    private val syncRepository: WatchHistorySyncRepository,
    private val syncUseCase: SyncWatchHistoryUseCase,
    private val scheduler: WatchHistorySyncScheduler,
    private val sessionTracker: AccountSessionTracker,
    private val scope: CoroutineScope,
    private val isWifiConnected: () -> Boolean,
) {
    private val launchSyncTriggered = AtomicBoolean(false)

    init {
        observeSessionForScheduleSync()
    }

    private fun observeSessionForScheduleSync() {
        var previousGeneration: Long? = null
        sessionTracker.state
            .map { it.generation to (it.session.takeIf { s -> s.isLoggedIn }?.userId ?: 0L) }
            .distinctUntilChanged()
            .onEach { (gen, accountId) ->
                val changed = previousGeneration != null && previousGeneration != gen
                previousGeneration = gen
                if (changed) {
                    syncRepository.cancelActiveSync()
                }
                if (accountId <= 0L) {
                    scheduler.cancelPeriodic()
                } else {
                    val state = syncRepository.getSyncState(accountId)
                    scheduler.schedulePeriodic(accountId, state.autoSyncInterval, state.wifiOnly)
                }
            }
            .launchIn(scope)
    }

    /**
     * 利用者によるアプリ初回起動時（MainActivity の savedInstanceState == null）に一度だけ起動時同期を確認・実行する。
     */
    fun triggerOnAppLaunch() {
        if (!launchSyncTriggered.compareAndSet(false, true)) return
        scope.launch {
            try {
                val session = authRepository.userSession.first()
                if (!session.isLoggedIn) return@launch
                val state = syncRepository.getSyncState(session.userId)
                if (state.autoSyncInterval != WatchHistorySyncInterval.ON_LAUNCH) return@launch
                if (!WatchHistoryAutoSyncPolicy.isWifiSatisfied(state.wifiOnly, isWifiConnected())) return@launch
                syncUseCase.execute(trigger = WatchHistorySyncTrigger.ON_LAUNCH)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    suspend fun updateSettingsAndReschedule(
        accountId: Long,
        interval: WatchHistorySyncInterval,
        wifiOnly: Boolean,
    ) {
        if (accountId <= 0L) return
        if (interval == WatchHistorySyncInterval.OFF) {
            syncRepository.cancelActiveSync()
        }
        syncRepository.updateSyncSettings(accountId, interval, wifiOnly)
        scheduler.schedulePeriodic(accountId, interval, wifiOnly)
    }
}
