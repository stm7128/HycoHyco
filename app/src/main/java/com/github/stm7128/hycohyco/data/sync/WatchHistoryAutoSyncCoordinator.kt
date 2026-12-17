package com.github.stm7128.hycohyco.data.sync

import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncInterval
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncTrigger
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.domain.repository.WatchHistoryAutoSyncPolicy
import com.github.stm7128.hycohyco.domain.repository.WatchHistorySyncRepository
import com.github.stm7128.hycohyco.domain.repository.WatchHistorySyncScheduler
import com.github.stm7128.hycohyco.domain.repository.WatchHistorySyncSettingsController
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.usecase.SyncWatchHistoryUseCase
import com.github.stm7128.hycohyco.util.safeLogW
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
) : WatchHistorySyncSettingsController {
    private val launchSyncTriggered = AtomicBoolean(false)
    private val scheduleMutex = Mutex()

    init {
        observeSessionForScheduleSync()
    }

    private fun observeSessionForScheduleSync() {
        var previousGeneration: Long? = null
        sessionTracker.state
            .map { it.generation to (it.session.takeIf { s -> s.isLoggedIn }?.userId ?: 0L) }
            .distinctUntilChanged()
            .onEach { (gen, accountId) ->
                try {
                    val oldGeneration = previousGeneration
                    previousGeneration = gen
                    if (oldGeneration != null && oldGeneration != gen) {
                        syncRepository.cancelSessionSync(oldGeneration)
                    }
                    scheduleMutex.withLock {
                        val currentId = sessionTracker.currentState.session.takeIf { it.isLoggedIn }?.userId ?: 0L
                        if (currentId <= 0L || currentId != accountId) {
                            if (currentId <= 0L) scheduler.cancelPeriodic()
                        } else {
                            val state = syncRepository.getSyncState(accountId)
                            scheduler.schedulePeriodic(accountId, state.autoSyncInterval, state.wifiOnly)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // 一時的な失敗で収集を止めず、次のアカウント切替にも追随する
                    safeLogW(TAG, "自動同期の予約整合に失敗しました", e)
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
                val trackerState = sessionTracker.state.first {
                    it.session.userId == session.userId &&
                        it.session.formattedCookieHeader == session.formattedCookieHeader
                }
                val guard = trackerState.toGuard()
                if (!guard.isLoggedIn) return@launch
                val state = syncRepository.getSyncState(guard.userId)
                if (state.autoSyncInterval != WatchHistorySyncInterval.ON_LAUNCH) return@launch
                if (!WatchHistoryAutoSyncPolicy.isWifiSatisfied(state.wifiOnly, isWifiConnected())) return@launch
                syncUseCase.execute(trigger = WatchHistorySyncTrigger.ON_LAUNCH, expectedSession = guard)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                safeLogW(TAG, "起動時同期に失敗しました", e)
            }
        }
    }

    override suspend fun updateSettingsAndReschedule(
        accountId: Long,
        interval: WatchHistorySyncInterval,
        wifiOnly: Boolean,
    ) {
        if (accountId <= 0L) return
        scheduleMutex.withLock {
            val state = sessionTracker.currentState
            val isCurrentAccount = state.session.let { it.isLoggedIn && it.userId == accountId }
            if (isCurrentAccount) {
                syncRepository.cancelAutoSync(state.generation)
            }
            syncRepository.updateSyncSettings(accountId, interval, wifiOnly)
            val stillCurrent = sessionTracker.currentState.session.let { it.isLoggedIn && it.userId == accountId }
            if (stillCurrent) {
                scheduler.schedulePeriodic(accountId, interval, wifiOnly)
            }
        }
    }

    private companion object {
        const val TAG = "WatchHistoryAutoSync"
    }
}
