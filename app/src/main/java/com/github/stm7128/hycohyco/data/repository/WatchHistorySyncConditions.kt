package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncInterval
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncTrigger
import com.github.stm7128.hycohyco.domain.repository.WatchHistoryAutoSyncPolicy
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.session.SessionMismatchException
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** 各送信前と保存直前に同期の実行条件を確認する。 */
internal class WatchHistorySyncConditions(
    private val accountSessionTracker: AccountSessionTracker,
    private val storage: WatchHistorySyncStorage,
    private val isWifiConnected: () -> Boolean,
    private val settingsVersion: (Long) -> Long,
    private val ioDispatcher: CoroutineDispatcher,
) {
    suspend fun validate(
        guard: SessionRequestGuard,
        trigger: WatchHistorySyncTrigger,
        initialSettingsVersion: Long,
        checkWifi: Boolean,
    ) {
        currentCoroutineContext().ensureActive()
        verifyGuardOrThrow(guard)
        withContext(ioDispatcher) { validateInTx(guard, trigger, initialSettingsVersion, checkWifi) }
    }

    fun validateInTx(
        guard: SessionRequestGuard,
        trigger: WatchHistorySyncTrigger,
        initialSettingsVersion: Long,
        checkWifi: Boolean,
    ) {
        verifyGuardOrThrow(guard)
        val state = storage.getSyncState(guard.userId)
        val currentVersion = settingsVersion(guard.userId)
        val invalidated = when (trigger) {
            WatchHistorySyncTrigger.ON_LAUNCH ->
                currentVersion != initialSettingsVersion || state.autoSyncInterval != WatchHistorySyncInterval.ON_LAUNCH
            WatchHistorySyncTrigger.PERIODIC ->
                currentVersion != initialSettingsVersion || WatchHistoryAutoSyncPolicy.resolvePeriodicHours(state.autoSyncInterval) == null
            else -> false
        }
        if (invalidated) throw SyncConditionInvalidatedException()
        if (checkWifi && !WatchHistoryAutoSyncPolicy.isWifiSatisfied(state.wifiOnly, isWifiConnected())) {
            throw WifiConstraintBlockedException()
        }
    }

    fun verifyGuardOrThrow(guard: SessionRequestGuard) {
        if (!accountSessionTracker.matches(guard)) throw SessionMismatchException()
    }
}
