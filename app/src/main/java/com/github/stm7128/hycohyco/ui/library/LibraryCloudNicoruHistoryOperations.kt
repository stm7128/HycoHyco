package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.util.safeLogE
import kotlinx.coroutines.launch

/**
 * ライブラリ画面のニコニコアカウント「ニコられた」「ニコった」履歴操作拡張。
 */
fun LibraryViewModel.toggleNicoruByVideoOwner(enabled: Boolean) {
    cancelCloudHistoryRequests()
    updateUiState {
        it.copy(
            nicoruByVideoOwner = enabled,
            nicoruPassiveError = null,
            nicoruPassiveLoadMoreError = null,
        )
    }
    loadNicoruPassiveHistory(reset = true)
}

fun LibraryViewModel.loadNicoruPassiveHistory(reset: Boolean = true) {
    val repo = cloudLibraryRepository ?: return
    val current = uiState.value
    if (reset && current.isNicoruPassiveLoading) return
    if (!reset && (current.isNicoruPassiveLoading || current.isNicoruPassiveLoadingMore || current.nicoruPassiveNextCursor == null)) return
    val cursor = if (reset) null else current.nicoruPassiveNextCursor
    val byOwner = current.nicoruByVideoOwner
    launchCloudHistoryRequest(
        prepareState = {
            if (reset) it.copy(isNicoruPassiveLoading = true, nicoruPassiveError = null, nicoruPassiveLoadMoreError = null)
            else it.copy(isNicoruPassiveLoadingMore = true, nicoruPassiveLoadMoreError = null)
        },
        auxTask = if (reset) {
            { guard, requestId ->
                repo.getNicoruReceiveCount(expectedSession = guard).onSuccess { count ->
                    if (cloudHistoryRequestId == requestId && isSessionCurrent(guard)) {
                        updateUiState { it.copy(nicoruPassiveTotalCount = count) }
                    }
                }
            }
        } else null,
        fetch = { guard -> repo.getNicoruReceiveHistory(cursor = cursor, byVideoOwner = byOwner, expectedSession = guard) },
        onSuccessState = { state, page ->
            val merged = if (reset) page.items else (state.nicoruPassiveItems + page.items).distinctBy { it.id }
            state.copy(
                nicoruPassiveItems = merged,
                nicoruPassiveNextCursor = page.nextCursor,
                nicoruPassiveHasLoaded = true,
                isNicoruPassiveLoading = false,
                isNicoruPassiveLoadingMore = false,
                nicoruPassiveError = null,
                nicoruPassiveLoadMoreError = null,
            )
        },
        errorLabel = "loadNicoruPassiveHistory失敗",
        defaultErrorMessage = "ニコられた履歴の取得に失敗しました",
        onFailureState = { state, message ->
            state.copy(
                isNicoruPassiveLoading = false,
                isNicoruPassiveLoadingMore = false,
                nicoruPassiveError = if (reset) message else state.nicoruPassiveError,
                nicoruPassiveLoadMoreError = if (reset) null else message,
            )
        },
    )
}

fun LibraryViewModel.loadNicoruActiveHistory(reset: Boolean = true) {
    val repo = cloudLibraryRepository ?: return
    val current = uiState.value
    if (reset && current.isNicoruActiveLoading) return
    if (!reset && (current.isNicoruActiveLoading || current.isNicoruActiveLoadingMore || current.nicoruActiveNextCursor == null)) return
    val cursor = if (reset) null else current.nicoruActiveNextCursor
    launchCloudHistoryRequest(
        prepareState = {
            if (reset) it.copy(isNicoruActiveLoading = true, nicoruActiveError = null, nicoruActiveLoadMoreError = null)
            else it.copy(isNicoruActiveLoadingMore = true, nicoruActiveLoadMoreError = null)
        },
        fetch = { guard -> repo.getNicoruSendHistory(cursor = cursor, expectedSession = guard) },
        onSuccessState = { state, page ->
            val merged = if (reset) page.items else (state.nicoruActiveItems + page.items).distinctBy { it.id }
            state.copy(
                nicoruActiveItems = merged,
                nicoruActiveNextCursor = page.nextCursor,
                nicoruActiveHasLoaded = true,
                isNicoruActiveLoading = false,
                isNicoruActiveLoadingMore = false,
                nicoruActiveError = null,
                nicoruActiveLoadMoreError = null,
            )
        },
        errorLabel = "loadNicoruActiveHistory失敗",
        defaultErrorMessage = "ニコった履歴の取得に失敗しました",
        onFailureState = { state, message ->
            state.copy(
                isNicoruActiveLoading = false,
                isNicoruActiveLoadingMore = false,
                nicoruActiveError = if (reset) message else state.nicoruActiveError,
                nicoruActiveLoadMoreError = if (reset) null else message,
            )
        },
    )
}

fun LibraryViewModel.deleteNicoruSendHistory(nicoruId: String) {
    val repo = cloudLibraryRepository ?: return
    val guard = currentSessionGuard()
    if (!guard.isLoggedIn) return
    scope.launch {
        updateUiState { s -> s.copy(nicoruActiveItems = s.nicoruActiveItems.filterNot { it.id == nicoruId }) }
        repo.deleteNicoruSendItem(nicoruId, expectedSession = guard).onFailure { err ->
            if (!isSessionCurrent(guard)) return@launch
            safeLogE("LibraryCloudHistory", "ニコる解除失敗: ${err.message}", err)
            cancelCloudHistoryRequests()
            loadNicoruActiveHistory(reset = true)
        }
    }
}
