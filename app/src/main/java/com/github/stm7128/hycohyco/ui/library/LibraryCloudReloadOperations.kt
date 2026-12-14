package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.data.api.NicoApiException
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import java.io.IOException

/**
 * クラウドライブラリ変更操作後の自動再取得判断・レート制限/エラー抑止の一元管理ヘルパー。
 */
internal fun Throwable.isAutoReloadSuppressedCloudError(): Boolean {
    if (this is NicoApiException && statusCode in setOf(401, 403, 429)) return true
    if (this is IOException) return true
    return cause?.isAutoReloadSuppressedCloudError() == true
}

internal fun Throwable.extractRetryAfterSeconds(): Long? =
    (this as? NicoApiException)?.retryAfterSeconds ?: cause?.extractRetryAfterSeconds()

internal fun LibraryUiState.withCloudFailureSuppression(
    scope: LibrarySelectionScope,
    error: Throwable,
    nowMs: Long,
): LibraryUiState {
    val is429 = (error as? NicoApiException)?.statusCode == 429 ||
        (error.cause as? NicoApiException)?.statusCode == 429
    val nextRateLimits = if (is429) {
        val cooldownSec = (error.extractRetryAfterSeconds() ?: DEFAULT_RATE_LIMIT_COOLDOWN_SECONDS).coerceAtLeast(1L)
        cloudRateLimitUntilMs + (scope to (nowMs + cooldownSec * 1000L))
    } else {
        cloudRateLimitUntilMs
    }
    val nextSuppressed = if (error.isAutoReloadSuppressedCloudError()) {
        suppressedAutoReloadScopes + scope
    } else {
        suppressedAutoReloadScopes
    }
    return copy(
        cloudRateLimitUntilMs = nextRateLimits,
        suppressedAutoReloadScopes = nextSuppressed,
    )
}

internal fun LibraryViewModel.isActiveCloudTabAutoLoadAllowed(
    state: LibraryUiState,
    scope: LibrarySelectionScope,
): Boolean =
    isCloudScopeAutoLoadAllowed(state, scope, cloudBatchCoordinator.currentTimeMs()) &&
        scope !in state.suppressedAutoReloadScopes

internal fun isViewingCloudScope(
    state: LibraryUiState,
    scope: LibrarySelectionScope,
    detailId: String? = null,
): Boolean = when (scope) {
    LibrarySelectionScope.WATCH_LATER ->
        state.selectedSubTab == LibrarySubTab.MYLIST &&
            state.selectedMylistSubTab == MylistSubTab.WATCH_LATER &&
            state.activeCloudMylist == null &&
            state.activePlaylist == null
    LibrarySelectionScope.CLOUD_MYLIST_DETAIL -> state.activeCloudMylist?.id?.toString() == detailId
    LibrarySelectionScope.CLOUD_WATCH_HISTORY ->
        state.selectedSubTab == LibrarySubTab.HISTORY &&
            state.selectedHistorySubTab == HistorySubTab.CLOUD_WATCH &&
            state.activeCloudMylist == null &&
            state.activePlaylist == null
    LibrarySelectionScope.CLOUD_LIKE_HISTORY ->
        state.selectedSubTab == LibrarySubTab.HISTORY &&
            state.selectedHistorySubTab == HistorySubTab.CLOUD_LIKE &&
            state.activeCloudMylist == null &&
            state.activePlaylist == null
    LibrarySelectionScope.CLOUD_NICORU_ACTIVE ->
        state.selectedSubTab == LibrarySubTab.HISTORY &&
            state.selectedHistorySubTab == HistorySubTab.CLOUD_NICORU_ACTIVE &&
            state.activeCloudMylist == null &&
            state.activePlaylist == null
    else -> false
}

internal fun LibraryViewModel.loadMylistTabIfNeeded(tab: MylistSubTab) {
    val s = uiState.value
    if (!s.isUserLoggedIn || cloudBatchCoordinator.isMutationRunning) return
    when (tab) {
        MylistSubTab.LOCAL -> Unit
        MylistSubTab.WATCH_LATER -> {
            val scope = LibrarySelectionScope.WATCH_LATER
            if ((!s.watchLaterHasLoaded || scope in s.dirtyCloudScopes) &&
                s.watchLaterError == null &&
                isActiveCloudTabAutoLoadAllowed(s, scope)
            ) {
                loadWatchLater()
            }
        }
        MylistSubTab.CLOUD_MYLIST -> {
            if ((!s.cloudMylistsHasLoaded || s.dirtyCloudMylists) && s.cloudMylistsError == null) {
                loadCloudMylists()
            }
        }
    }
}

/**
 * クラウド変更ロック解放後の現在タブ自動再取得を一元判断する。
 *
 * - 既に同一完了パスで再読込済みのスコープは重複取得しない。
 * - 401/403/429/通信障害・エラー保持中は自動取得を抑止する（手動更新のみで解除）。
 */
internal fun LibraryViewModel.reconcileCloudReloadAfterMutation(
    guard: SessionRequestGuard,
    alreadyReloadedScope: LibrarySelectionScope? = null,
    alreadyReloadedMylistList: Boolean = false,
) {
    if (!isSessionCurrent(guard) || !guard.isLoggedIn || cloudBatchCoordinator.isMutationRunning) return
    val state = uiState.value
    if (!state.isUserLoggedIn || state.activePlaylist != null) return

    val activeMylist = state.activeCloudMylist
    if (activeMylist != null) {
        val detailScope = LibrarySelectionScope.CLOUD_MYLIST_DETAIL
        if (alreadyReloadedScope != detailScope &&
            detailScope in state.dirtyCloudScopes &&
            state.cloudMylistDetailError == null &&
            isActiveCloudTabAutoLoadAllowed(state, detailScope)
        ) {
            openCloudMylist(activeMylist)
        }
        return
    }

    when (state.selectedSubTab) {
        LibrarySubTab.HISTORY -> {
            val activeHistoryScope = when (state.selectedHistorySubTab) {
                HistorySubTab.LOCAL -> null
                HistorySubTab.CLOUD_WATCH -> LibrarySelectionScope.CLOUD_WATCH_HISTORY
                HistorySubTab.CLOUD_LIKE -> LibrarySelectionScope.CLOUD_LIKE_HISTORY
                HistorySubTab.CLOUD_NICORU_PASSIVE -> null
                HistorySubTab.CLOUD_NICORU_ACTIVE -> LibrarySelectionScope.CLOUD_NICORU_ACTIVE
            }
            if (activeHistoryScope == null || activeHistoryScope != alreadyReloadedScope) {
                loadHistoryTabIfNeeded(state.selectedHistorySubTab)
            }
        }
        LibrarySubTab.MYLIST -> {
            val activeMylistTab = state.selectedMylistSubTab
            val skipAlready = (activeMylistTab == MylistSubTab.WATCH_LATER && alreadyReloadedScope == LibrarySelectionScope.WATCH_LATER) ||
                (activeMylistTab == MylistSubTab.CLOUD_MYLIST && alreadyReloadedMylistList)
            if (!skipAlready) {
                loadMylistTabIfNeeded(activeMylistTab)
            }
        }
        LibrarySubTab.DOWNLOADS -> Unit
    }
}
