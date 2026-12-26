package com.github.stm7128.hycohyco.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncInterval
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncState
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncTrigger
import com.github.stm7128.hycohyco.domain.repository.WatchHistoryLocalProgressStore
import com.github.stm7128.hycohyco.domain.repository.WatchHistorySyncSettingsController
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import com.github.stm7128.hycohyco.domain.usecase.SyncWatchHistoryUseCase
import com.github.stm7128.hycohyco.domain.util.suspendRunCatching
import com.github.stm7128.hycohyco.util.safeLogW
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 設定画面の視聴履歴同期・自動設定・取り込み履歴削除を管理する ViewModel。
 */
class SettingsWatchHistorySyncViewModel(
    private val syncUseCase: SyncWatchHistoryUseCase,
    private val settingsController: WatchHistorySyncSettingsController,
    private val progressStore: WatchHistoryLocalProgressStore,
    private val accountSessionTracker: AccountSessionTracker,
    requestScope: CoroutineScope? = null,
) : ViewModel() {

    private val scope = requestScope ?: viewModelScope
    private val _uiState = MutableStateFlow(SettingsWatchHistorySyncUiState())
    val uiState: StateFlow<SettingsWatchHistorySyncUiState> = _uiState.asStateFlow()

    private var observeStateJob: Job? = null
    private var syncJob: Job? = null
    private var settingsJob: Job? = null
    private var clearJob: Job? = null
    private var lastObservedGeneration: Long? = null

    init {
        syncUseCase.progress
            .onEach { progress ->
                _uiState.update { current ->
                    val visible = progress.forSession(current.accountId, current.sessionGeneration)
                    current.copy(
                        syncProgress = visible,
                        runningDialogRunId = current.runningDialogRunId?.takeIf { it == visible.runId },
                    )
                }
            }
            .launchIn(scope)

        accountSessionTracker.state
            .onEach { sessionState ->
                val gen = sessionState.generation
                val isLoggedIn = sessionState.session.isLoggedIn
                val accountId = if (isLoggedIn) sessionState.session.userId else 0L
                val accountName = if (isLoggedIn) sessionState.session.nickname else ""
                val sessionChanged = lastObservedGeneration != gen
                lastObservedGeneration = gen

                if (sessionChanged) {
                    observeStateJob?.cancel()
                    syncJob?.cancel()
                    settingsJob?.cancel()
                    clearJob?.cancel()
                    _uiState.update {
                        SettingsWatchHistorySyncUiState(
                            isLoggedIn = isLoggedIn,
                            accountId = accountId,
                            accountName = accountName,
                            sessionGeneration = gen,
                            isSyncStateLoaded = !isLoggedIn,
                            syncState = WatchHistorySyncState(accountId = accountId),
                            syncProgress = syncUseCase.progress.value.forSession(accountId, gen),
                        )
                    }
                    if (isLoggedIn && accountId > 0L) {
                        observeAccountSyncState(accountId, gen)
                    }
                } else {
                    _uiState.update { it.copy(accountName = accountName) }
                }
            }
            .launchIn(scope)
    }

    private fun observeAccountSyncState(accountId: Long, expectedGen: Long) {
        observeStateJob = syncUseCase.observeSyncState(accountId)
            .onEach { state ->
                _uiState.update { current ->
                    if (current.sessionGeneration != expectedGen || current.accountId != accountId) {
                        current
                    } else {
                        current.copy(syncState = state, isSyncStateLoaded = true)
                    }
                }
            }
            .launchIn(scope)
    }

    fun syncNow() {
        val current = _uiState.value
        if (!current.isLoggedIn || !current.isSyncStateLoaded) return
        if (current.syncProgress.isRunning) {
            _uiState.update { it.copy(runningDialogRunId = current.syncProgress.runId) }
            return
        }
        if (current.isSyncSubmitting || syncJob?.isActive == true) return
        val guard = accountSessionTracker.currentGuard()
        if (!guard.isLoggedIn) return

        _uiState.update { it.copy(isSyncSubmitting = true, lastOperationFeedback = null) }
        syncJob = scope.launch {
            try {
                val summary = syncUseCase.execute(
                    trigger = WatchHistorySyncTrigger.MANUAL_SYNC,
                    expectedSession = guard,
                )
                if (!accountSessionTracker.matches(guard)) return@launch
                _uiState.update {
                    if (it.sessionGeneration != guard.generation) it
                    else it.copy(lastOperationFeedback = formatWatchHistorySyncFeedback(summary))
                }
            } catch (e: CancellationException) {
                if (accountSessionTracker.matches(guard)) {
                    _uiState.update {
                        if (it.sessionGeneration != guard.generation) it
                        else it.copy(lastOperationFeedback = "同期を中止しました")
                    }
                }
                throw e
            } catch (e: Exception) {
                safeLogW("WatchHistorySync", "手動同期に失敗しました", e)
                if (!accountSessionTracker.matches(guard)) return@launch
                _uiState.update {
                    if (it.sessionGeneration != guard.generation) it
                    else it.copy(lastOperationFeedback = "同期に失敗しました。しばらくしてから再試行してください")
                }
            } finally {
                if (accountSessionTracker.matches(guard)) {
                    _uiState.update {
                        if (it.sessionGeneration != guard.generation) it
                        else it.copy(isSyncSubmitting = false)
                    }
                }
            }
        }
    }

    fun dismissSyncRunningDialog() {
        _uiState.update { it.copy(runningDialogRunId = null) }
    }

    fun cancelRunningSync() {
        val runId = _uiState.value.runningDialogRunId
        _uiState.update { it.copy(runningDialogRunId = null) }
        if (runId != null) scope.launch { syncUseCase.cancel(runId) }
    }

    fun selectAutoSyncInterval(chosen: WatchHistorySyncInterval) {
        val current = _uiState.value
        if (!current.isLoggedIn || !current.isSyncStateLoaded || current.isSettingsSaving) return
        if (current.syncState.autoSyncInterval == WatchHistorySyncInterval.OFF &&
            chosen != WatchHistorySyncInterval.OFF &&
            !current.syncState.initialImportCompleted
        ) {
            _uiState.update { it.copy(pendingAutoInterval = chosen) }
        } else {
            saveSettings(chosen, current.syncState.wifiOnly)
        }
    }

    fun dismissPendingAutoInterval() {
        _uiState.update { it.copy(pendingAutoInterval = null) }
    }

    fun confirmPendingAutoInterval() {
        val current = _uiState.value
        val chosen = current.pendingAutoInterval ?: return
        _uiState.update { it.copy(pendingAutoInterval = null) }
        if (!current.isLoggedIn || !current.isSyncStateLoaded || current.isSettingsSaving) return
        saveSettings(chosen, current.syncState.wifiOnly)
    }

    fun toggleWifiOnly(checked: Boolean) {
        val current = _uiState.value
        if (!current.isLoggedIn || !current.isSyncStateLoaded || current.isSettingsSaving) return
        saveSettings(current.syncState.autoSyncInterval, checked)
    }

    private fun saveSettings(interval: WatchHistorySyncInterval, wifiOnly: Boolean) {
        val guard = accountSessionTracker.currentGuard()
        if (!guard.isLoggedIn) return
        settingsJob?.cancel()
        _uiState.update { it.copy(isSettingsSaving = true) }
        settingsJob = scope.launch {
            try {
                settingsController.updateSettingsAndReschedule(guard.userId, interval, wifiOnly)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                val actual = suspendRunCatching { syncUseCase.getSyncState(guard.userId) }.getOrNull()
                if (!accountSessionTracker.matches(guard)) return@launch
                _uiState.update { current ->
                    if (current.sessionGeneration != guard.generation) current
                    else current.copy(
                        syncState = actual ?: current.syncState,
                        lastOperationFeedback = "設定の保存に失敗しました（保存済みの設定を表示しています）",
                    )
                }
            } finally {
                if (accountSessionTracker.matches(guard)) {
                    _uiState.update {
                        if (it.sessionGeneration != guard.generation) it
                        else it.copy(isSettingsSaving = false)
                    }
                }
            }
        }
    }

    fun requestClearImported() {
        val current = _uiState.value
        if (!current.isLoggedIn || !current.isSyncStateLoaded || current.isClearingImported) return
        _uiState.update { it.copy(clearDialogGuardGeneration = current.sessionGeneration) }
    }

    fun dismissClearImportedDialog() {
        _uiState.update { it.copy(clearDialogGuardGeneration = null) }
    }

    fun confirmClearImported() {
        val current = _uiState.value
        val dialogGen = current.clearDialogGuardGeneration
        _uiState.update { it.copy(clearDialogGuardGeneration = null) }
        if (dialogGen == null || dialogGen != current.sessionGeneration) return
        val guard: SessionRequestGuard = accountSessionTracker.currentGuard()
        if (!guard.isLoggedIn || guard.generation != dialogGen) return

        clearJob?.cancel()
        _uiState.update { it.copy(isClearingImported = true) }
        clearJob = scope.launch {
            try {
                val cleared = progressStore.clearImportedWatchHistory(guard.userId, expectedSessionGeneration = guard.generation)
                if (!accountSessionTracker.matches(guard)) return@launch
                _uiState.update {
                    if (it.sessionGeneration != guard.generation) it
                    else it.copy(
                        lastOperationFeedback = if (cleared) "このアカウントの取り込み履歴を削除しました" else "アカウント状態が変更されたため削除を中止しました",
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (!accountSessionTracker.matches(guard)) return@launch
                _uiState.update {
                    if (it.sessionGeneration != guard.generation) it
                    else it.copy(lastOperationFeedback = "取り込み履歴の削除に失敗しました")
                }
            } finally {
                if (accountSessionTracker.matches(guard)) {
                    _uiState.update {
                        if (it.sessionGeneration != guard.generation) it
                        else it.copy(isClearingImported = false)
                    }
                }
            }
        }
    }

}
