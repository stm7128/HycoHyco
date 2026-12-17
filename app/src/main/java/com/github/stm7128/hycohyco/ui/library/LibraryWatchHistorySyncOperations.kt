package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.domain.model.WatchHistoryDeleteScope
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncStatus
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncSummary
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncTrigger
import com.github.stm7128.hycohyco.domain.repository.WatchHistoryLocalProgressStore
import com.github.stm7128.hycohyco.util.safeLogW
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

internal fun LibraryViewModel.observeWatchHistorySyncProgress() {
    val useCase = syncWatchHistoryUseCase ?: return
    useCase.progress
        .onEach { progress ->
            updateUiState {
                if (!progress.isRunning || (progress.accountId == it.currentAccountId &&
                        progress.sessionGeneration == it.sessionGeneration)
                ) it.copy(watchHistorySyncProgress = progress) else it
            }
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
            safeLogW("WatchHistorySync", "視聴履歴の取り込みに失敗しました", e)
            if (!isSessionCurrent(guard)) return@launch
            updateUiState {
                it.copy(
                    watchHistorySyncSummary = WatchHistorySyncSummary(
                        status = WatchHistorySyncStatus.FAILED,
                        message = "視聴履歴の取り込みに失敗しました。しばらくしてから再試行してください",
                    )
                )
            }
        } finally {
            if (isSessionCurrent(guard)) watchHistorySyncJob = null
        }
    }
}

fun LibraryViewModel.cancelCloudWatchHistoryImport(runId: Long?) {
    val useCase = syncWatchHistoryUseCase ?: return
    if (runId == null) return
    scope.launch { useCase.cancel(runId) }
}

fun LibraryViewModel.dismissWatchHistorySyncSummary() {
    updateUiState { it.copy(watchHistorySyncSummary = null) }
}

internal fun LibraryViewModel.currentWatchHistoryDeleteScope(): WatchHistoryDeleteScope {
    val state = uiState.value
    return WatchHistoryDeleteScope(
        accountId = state.currentAccountId,
        sessionGeneration = state.sessionGeneration,
    )
}

internal suspend fun LibraryViewModel.deleteHistoryItemForScope(
    videoId: String,
    deleteScope: WatchHistoryDeleteScope,
) {
    if (uiState.value.sessionGeneration != deleteScope.sessionGeneration ||
        uiState.value.currentAccountId != deleteScope.accountId
    ) {
        return
    }
    val progressStore = libraryRepository as? WatchHistoryLocalProgressStore
    val deleted = if (progressStore != null) {
        progressStore.deleteWatchHistoryForScope(videoId, deleteScope)
    } else {
        libraryRepository.deleteWatchHistory(videoId)
        true
    }
    if (deleted && uiState.value.sessionGeneration == deleteScope.sessionGeneration) {
        videoSummaryCache.invalidate(videoId)
    }
}

internal suspend fun LibraryViewModel.clearAllHistoryForScope(deleteScope: WatchHistoryDeleteScope) {
    if (uiState.value.sessionGeneration != deleteScope.sessionGeneration ||
        uiState.value.currentAccountId != deleteScope.accountId
    ) {
        return
    }
    val targetIds = uiState.value.historyItems.map { it.videoId }
    val progressStore = libraryRepository as? WatchHistoryLocalProgressStore
    val cleared = if (progressStore != null) {
        progressStore.clearAllWatchHistoryForScope(deleteScope)
    } else {
        libraryRepository.clearAllWatchHistory()
        true
    }
    if (cleared && uiState.value.sessionGeneration == deleteScope.sessionGeneration) {
        videoSummaryCache.invalidateAll(targetIds)
    }
}

/** 選択された端末視聴履歴を単一トランザクションで一括削除する。 */
fun LibraryViewModel.deleteSelectedWatchHistories(
    videoIds: Collection<String>,
    deleteScope: WatchHistoryDeleteScope = currentWatchHistoryDeleteScope(),
) {
    val distinctIds = videoIds.filter { it.isNotBlank() }.distinct()
    if (distinctIds.isEmpty()) { exitSelectionMode(); return }
    if (uiState.value.sessionGeneration != deleteScope.sessionGeneration ||
        uiState.value.currentAccountId != deleteScope.accountId
    ) {
        return
    }
    var started = false
    updateUiState { state ->
        if (state.selectionState.isBusy || state.sessionGeneration != deleteScope.sessionGeneration) {
            return@updateUiState state
        }
        started = true
        state.copy(selectionState = state.selectionState.copy(isBusy = true))
    }
    if (!started) return

    scope.launch {
        try {
            val progressStore = libraryRepository as? WatchHistoryLocalProgressStore
            val deleted = if (progressStore != null) {
                progressStore.deleteWatchHistoriesForScope(distinctIds, deleteScope)
            } else {
                libraryRepository.deleteWatchHistories(distinctIds)
            }
            if (uiState.value.sessionGeneration != deleteScope.sessionGeneration) return@launch
            enrichHistoryJob?.cancel(); enrichHistoryJob = null
            enrichHistoryGeneration++
            videoSummaryCache.invalidateAll(distinctIds)
            updateUiState {
                if (it.sessionGeneration != deleteScope.sessionGeneration) return@updateUiState it
                it.copy(
                    selectionState = LibrarySelectionState(),
                    actionMessage = if (deleted > 0) "${deleted}件の視聴履歴を削除しました" else "アカウント状態が変更されたため削除を中止しました",
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            if (uiState.value.sessionGeneration != deleteScope.sessionGeneration) return@launch
            updateUiState {
                if (it.sessionGeneration != deleteScope.sessionGeneration) return@updateUiState it
                it.copy(
                    selectionState = it.selectionState.copy(isBusy = false),
                    actionMessage = "視聴履歴の一括削除に失敗しました",
                )
            }
        }
    }
}
