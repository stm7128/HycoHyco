package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncStatus
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncSummary
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncTrigger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

internal fun LibraryViewModel.observeWatchHistorySyncProgress() {
    val useCase = syncWatchHistoryUseCase ?: return
    useCase.progress
        .onEach { progress ->
            updateUiState { it.copy(watchHistorySyncProgress = progress) }
        }
        .launchIn(scope)
}

fun LibraryViewModel.importCloudWatchHistory(fullReimport: Boolean = false) {
    val useCase = syncWatchHistoryUseCase ?: return
    val guard = currentSessionGuard()
    if (!guard.isLoggedIn) {
        updateUiState {
            it.copy(
                watchHistorySyncSummary = WatchHistorySyncSummary(
                    status = WatchHistorySyncStatus.FAILED,
                    message = "クラウドから取り込むにはニコニコアカウントにログインしてください",
                    requiresRelogin = true,
                )
            )
        }
        return
    }
    if (watchHistorySyncJob?.isActive == true) return
    watchHistorySyncJob = scope.launch {
        updateUiState { it.copy(watchHistorySyncSummary = null) }
        try {
            val summary = useCase.execute(
                trigger = WatchHistorySyncTrigger.MANUAL_IMPORT,
                fullReimport = fullReimport,
                expectedSession = guard,
            )
            if (!isSessionCurrent(guard)) return@launch
            updateUiState { it.copy(watchHistorySyncSummary = summary) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isSessionCurrent(guard)) return@launch
            updateUiState {
                it.copy(
                    watchHistorySyncSummary = WatchHistorySyncSummary(
                        status = WatchHistorySyncStatus.FAILED,
                        message = e.localizedMessage ?: "視聴履歴の取り込みに失敗しました",
                    )
                )
            }
        } finally {
            watchHistorySyncJob = null
        }
    }
}

fun LibraryViewModel.cancelCloudWatchHistoryImport() {
    val useCase = syncWatchHistoryUseCase ?: return
    scope.launch { useCase.cancel() }
}

fun LibraryViewModel.dismissWatchHistorySyncSummary() {
    updateUiState { it.copy(watchHistorySyncSummary = null) }
}
