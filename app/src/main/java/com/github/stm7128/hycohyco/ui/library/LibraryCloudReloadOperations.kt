package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.data.api.NicoApiException
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryMutationEvent
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryMutationTarget
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import java.io.IOException
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

/**
 * クラウドライブラリ変更操作後の自動再取得判断・レート制限/エラー抑止の一元管理ヘルパー。
 */
internal fun Throwable.isRateLimit429CloudError(): Boolean =
    (this as? NicoApiException)?.statusCode == 429 || cause?.isRateLimit429CloudError() == true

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
    val is429 = error.isRateLimit429CloudError()
    val nextRateLimits = if (is429) {
        val cooldownSec = (error.extractRetryAfterSeconds() ?: DEFAULT_RATE_LIMIT_COOLDOWN_SECONDS).coerceAtLeast(1L)
        cloudRateLimitUntilMs + (scope to (nowMs + cooldownSec * 1000L))
    } else {
        cloudRateLimitUntilMs
    }
    // 429 は時限クールダウン（cloudRateLimitUntilMs）で制御し、401/403/IOException のみ手動更新まで抑止する
    val nextSuppressed = if (!is429 && error.isAutoReloadSuppressedCloudError()) {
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
): Boolean = isCloudScopeAutoLoadAllowed(state, scope, cloudBatchCoordinator.currentTimeMs())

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

/**
 * 他画面（プレイヤー／ショート等）でのクラウド追加完了通知を購読し、現在セッション分だけキャッシュを dirty 化する。
 */
internal fun LibraryViewModel.observeCloudMutations() {
    val repository = cloudLibraryRepository ?: return
    repository.cloudMutations
        .onEach { event -> handleCloudMutationEvent(event) }
        .launchIn(scope)
}

internal fun LibraryViewModel.handleCloudMutationEvent(event: CloudLibraryMutationEvent) {
    val current = uiState.value
    if (!current.isUserLoggedIn) return
    val currentGeneration = current.sessionGeneration
    if (event.sessionGeneration != null && event.sessionGeneration != currentGeneration) return
    // クラウド排他操作中でも同一セッションの変更要求は記録し、即時通信だけを抑止して解放後再調整へ委ねる
    val canReloadNow = !cloudBatchCoordinator.isMutationRunning

    when (event.target) {
        CloudLibraryMutationTarget.WATCH_LATER -> {
            updateUiState { state ->
                state.copy(dirtyCloudScopes = state.dirtyCloudScopes + LibrarySelectionScope.WATCH_LATER)
            }
            val latest = uiState.value
            if (canReloadNow &&
                isViewingCloudScope(latest, LibrarySelectionScope.WATCH_LATER) &&
                latest.watchLaterError == null &&
                isActiveCloudTabAutoLoadAllowed(latest, LibrarySelectionScope.WATCH_LATER)
            ) {
                loadWatchLater()
            }
        }
        CloudLibraryMutationTarget.MYLIST -> {
            val activeMylist = current.activeCloudMylist
            val detailDirty = activeMylist != null && event.mylistId != null && activeMylist.id == event.mylistId
            updateUiState { state ->
                state.copy(
                    dirtyCloudMylists = true,
                    dirtyCloudScopes = if (detailDirty) {
                        state.dirtyCloudScopes + LibrarySelectionScope.CLOUD_MYLIST_DETAIL
                    } else {
                        state.dirtyCloudScopes
                    },
                )
            }
            if (!canReloadNow) return
            val latest = uiState.value
            val latestMylist = latest.activeCloudMylist
            if (latestMylist != null &&
                latest.activePlaylist == null &&
                event.mylistId == latestMylist.id &&
                latest.cloudMylistDetailError == null &&
                isActiveCloudTabAutoLoadAllowed(latest, LibrarySelectionScope.CLOUD_MYLIST_DETAIL)
            ) {
                openCloudMylist(latestMylist)
            } else if (latest.selectedSubTab == LibrarySubTab.MYLIST &&
                latest.selectedMylistSubTab == MylistSubTab.CLOUD_MYLIST &&
                latestMylist == null &&
                latest.activePlaylist == null &&
                latest.cloudMylistsError == null
            ) {
                loadCloudMylists()
            }
        }
    }
}
