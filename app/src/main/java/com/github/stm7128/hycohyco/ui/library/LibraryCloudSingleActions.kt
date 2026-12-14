package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.domain.model.CloudMylist
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryRepository
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import com.github.stm7128.hycohyco.domain.util.suspendRunCatching
import com.github.stm7128.hycohyco.util.safeLogE
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * クラウド単体削除（あとで見る・マイリスト内動画・視聴履歴・いいね・ニコる）および
 * 公式マイリスト CRUD の統一排他・セッション世代必須化アクション群。
 */
internal fun <R> LibraryViewModel.launchCloudSingleMutation(
    expectedSessionGeneration: Long,
    errorTag: String,
    actionErrorMessage: String,
    failureLogLabel: String,
    targetScope: LibrarySelectionScope? = null,
    targetDetailId: String? = null,
    isMylistListMutation: Boolean = false,
    cancelMylistLoads: Boolean = false,
    cancelHistoryLoads: Boolean = false,
    setCloudLoading: Boolean = false,
    optimisticUpdate: (LibraryUiState) -> LibraryUiState = { it },
    rollbackOptimistic: (current: LibraryUiState, before: LibraryUiState) -> LibraryUiState = { cur, _ -> cur },
    mutate: suspend CloudLibraryRepository.(SessionRequestGuard) -> Result<R>,
    onSuccessUpdate: (LibraryUiState, R) -> LibraryUiState,
    onFailureUpdate: ((LibraryUiState, Throwable) -> LibraryUiState)? = null,
    reloadNonSuppressedScope: (LibraryViewModel.() -> Unit)? = null,
) {
    val repository = cloudLibraryRepository ?: return
    val guard = currentSessionGuard()
    if (!guard.isLoggedIn || guard.generation != expectedSessionGeneration) {
        updateUiState { it.copy(actionMessage = "セッションが変更されたため操作を中止しました") }
        return
    }
    val opId = cloudBatchCoordinator.nextOperationId()

    val launched = scope.launch(start = CoroutineStart.UNDISPATCHED) {
        if (!isActive || !cloudBatchCoordinator.mutationMutex.tryLock()) {
            updateUiState { it.copy(actionMessage = "他のクラウド操作を実行中です") }
            return@launch
        }
        var beforeState: LibraryUiState? = null
        var completedNormally = false
        var succeeded = false
        var suppressedFailure = false
        var nonSuppressedFailure = false
        try {
            cloudBatchCoordinator.markOperationStarted(opId)
            if (cancelMylistLoads) cancelCloudMylistRequests()
            if (cancelHistoryLoads) cancelCloudHistoryRequests()
            updateUiState { state ->
                beforeState = state
                val base = if (setCloudLoading) state.copy(isCloudLoading = true) else state
                optimisticUpdate(base)
            }
            val result = suspendRunCatching { repository.mutate(guard).getOrThrow() }
            completedNormally = true
            if (!isSessionCurrent(guard)) return@launch
            result.onSuccess { value ->
                succeeded = true
                updateUiState { state ->
                    if (!isSessionCurrent(guard) || !state.isUserLoggedIn) state else onSuccessUpdate(state, value)
                }
            }.onFailure { error ->
                if (!isSessionCurrent(guard)) return@onFailure
                safeLogE(errorTag, failureLogLabel, error)
                suppressedFailure = error.isAutoReloadSuppressedCloudError()
                nonSuppressedFailure = !suppressedFailure
                updateUiState { state ->
                    val capturedBefore = beforeState
                    val rolledBack = if (suppressedFailure && capturedBefore != null) {
                        rollbackOptimistic(state, capturedBefore)
                    } else {
                        state
                    }
                    val withSuppression = if (targetScope != null) {
                        rolledBack.withCloudFailureSuppression(targetScope, error, cloudBatchCoordinator.currentTimeMs())
                    } else {
                        rolledBack
                    }
                    onFailureUpdate?.invoke(withSuppression, error)
                        ?: withSuppression.copy(actionMessage = actionErrorMessage)
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } finally {
            cloudBatchCoordinator.releaseOperation(opId)
            val sameSession = isSessionCurrent(guard)
            if (setCloudLoading && sameSession) updateUiState { it.copy(isCloudLoading = false) }
            if (!completedNormally && sameSession) {
                updateUiState { s ->
                    val withScopeDirty = if (targetScope != null) s.markCloudScopeDirty(targetScope) else s
                    if (isMylistListMutation) withScopeDirty.markMylistsDirty() else withScopeDirty
                }
            }
        }
        if (!isSessionCurrent(guard)) return@launch
        var reloadedScope: LibrarySelectionScope? = null
        var reloadedMylists = false
        if (isMylistListMutation && (succeeded || nonSuppressedFailure)) {
            val onMylistListTab = uiState.value.selectedSubTab == LibrarySubTab.MYLIST &&
                uiState.value.selectedMylistSubTab == MylistSubTab.CLOUD_MYLIST &&
                uiState.value.activeCloudMylist == null
            if (onMylistListTab && uiState.value.cloudMylistsError == null) {
                loadCloudMylists()
                reloadedMylists = true
            } else if (!suppressedFailure) {
                updateUiState { it.markMylistsDirty() }
            }
        } else if (nonSuppressedFailure && targetScope != null && reloadNonSuppressedScope != null) {
            if (isViewingCloudScope(uiState.value, targetScope, targetDetailId) &&
                isActiveCloudTabAutoLoadAllowed(uiState.value, targetScope)
            ) {
                reloadNonSuppressedScope()
                reloadedScope = targetScope
            } else {
                updateUiState { s -> s.markCloudScopeDirty(targetScope) }
            }
        }
        reconcileCloudReloadAfterMutation(guard, alreadyReloadedScope = reloadedScope, alreadyReloadedMylistList = reloadedMylists)
    }
    if (launched.isActive) cloudMutationJob = launched
}

fun LibraryViewModel.createCloudMylist(name: String, description: String, isPublic: Boolean, expectedSessionGeneration: Long) {
    mutateCloudMylist(expectedSessionGeneration, "マイリストを作成しました", { guard -> createMylist(name, description, isPublic, expectedSession = guard) }) { state, created ->
        state.copy(cloudMylists = listOf(created) + state.cloudMylists.filterNot { it.id == created.id })
    }
}

fun LibraryViewModel.updateCloudMylist(mylistId: Long, name: String, description: String, isPublic: Boolean, expectedSessionGeneration: Long) {
    mutateCloudMylist(expectedSessionGeneration, "マイリストを更新しました", { guard -> updateMylist(mylistId, name, description, isPublic, expectedSession = guard) }) { state, _ ->
        fun applyEdit(m: CloudMylist) = if (m.id == mylistId) m.copy(name = name, description = description, isPublic = isPublic) else m
        state.copy(cloudMylists = state.cloudMylists.map(::applyEdit), activeCloudMylist = state.activeCloudMylist?.let(::applyEdit))
    }
}

fun LibraryViewModel.deleteCloudMylist(mylistId: Long, expectedSessionGeneration: Long) {
    mutateCloudMylist(expectedSessionGeneration, "マイリストを削除しました", { guard -> deleteMylist(mylistId, expectedSession = guard) }) { state, _ ->
        val deletedActive = state.activeCloudMylist?.id == mylistId
        state.copy(
            cloudMylists = state.cloudMylists.filterNot { it.id == mylistId },
            activeCloudMylist = state.activeCloudMylist.takeUnless { deletedActive },
            activeCloudMylistVideos = if (deletedActive) emptyList() else state.activeCloudMylistVideos,
            activeCloudMylistEntries = if (deletedActive) emptyList() else state.activeCloudMylistEntries,
        )
    }
}

private fun <T> LibraryViewModel.mutateCloudMylist(
    expectedSessionGeneration: Long,
    successMessage: String,
    mutate: suspend CloudLibraryRepository.(SessionRequestGuard) -> Result<T>,
    onSuccess: (LibraryUiState, T) -> LibraryUiState,
) {
    launchCloudSingleMutation(
        expectedSessionGeneration = expectedSessionGeneration,
        errorTag = "LibraryViewModel",
        actionErrorMessage = "マイリストを変更できませんでした",
        failureLogLabel = "マイリスト変更失敗",
        isMylistListMutation = true,
        cancelMylistLoads = true,
        setCloudLoading = true,
        mutate = mutate,
        onSuccessUpdate = { state, changed -> onSuccess(state, changed).copy(actionMessage = successMessage) },
    )
}

fun LibraryViewModel.deleteWatchLaterItem(itemId: String, expectedSessionGeneration: Long) {
    val numericId = itemId.toLongOrNull()?.takeIf { it > 0L }
    if (numericId == null || uiState.value.displayWatchLaterEntries.any { it.video.contentId == itemId && it.cloudItemId != numericId }) {
        updateUiState { it.copy(actionMessage = "アイテム ID 未取得のため一覧を更新してください") }
        return
    }
    val validId = numericId.toString()
    launchCloudSingleMutation(
        expectedSessionGeneration = expectedSessionGeneration,
        errorTag = "LibraryViewModel",
        actionErrorMessage = "削除に失敗しました",
        failureLogLabel = "あとで見る削除失敗",
        targetScope = LibrarySelectionScope.WATCH_LATER,
        cancelMylistLoads = true,
        optimisticUpdate = { it.copy(watchLaterVideos = it.watchLaterVideos.filterNot { v -> v.cloudItemId == numericId }, watchLaterEntries = it.watchLaterEntries.filterNot { e -> e.cloudItemId == numericId }) },
        rollbackOptimistic = { cur, before -> cur.copy(watchLaterVideos = before.watchLaterVideos, watchLaterEntries = before.watchLaterEntries) },
        mutate = { guard -> deleteWatchLaterItem(validId, expectedSession = guard) },
        onSuccessUpdate = { state, _ -> state.copy(actionMessage = "あとで見るから削除しました") },
        onFailureUpdate = { state, error -> state.copy(actionMessage = "削除に失敗しました: ${error.localizedMessage ?: "通信エラー"}") },
        reloadNonSuppressedScope = { loadWatchLater() },
    )
}

fun LibraryViewModel.deleteCloudMylistItem(mylistId: Long, itemId: String, expectedSessionGeneration: Long) {
    val numericId = itemId.toLongOrNull()?.takeIf { it > 0L }
    if (numericId == null || uiState.value.displayCloudMylistEntries.any { it.video.contentId == itemId && it.cloudItemId != numericId }) {
        updateUiState { it.copy(actionMessage = "アイテム ID 未取得のため一覧を更新してください") }
        return
    }
    val validId = numericId.toString()
    launchCloudSingleMutation(
        expectedSessionGeneration = expectedSessionGeneration,
        errorTag = "LibraryViewModel",
        actionErrorMessage = "削除に失敗しました",
        failureLogLabel = "マイリスト内動画削除失敗",
        targetScope = LibrarySelectionScope.CLOUD_MYLIST_DETAIL,
        targetDetailId = mylistId.toString(),
        cancelMylistLoads = true,
        optimisticUpdate = { state ->
            state.copy(
                activeCloudMylistVideos = state.activeCloudMylistVideos.filterNot { it.cloudItemId == numericId },
                activeCloudMylistEntries = state.activeCloudMylistEntries.filterNot { it.cloudItemId == numericId },
                cloudMylists = state.cloudMylists.map { if (it.id == mylistId) it.copy(itemsCount = (it.itemsCount - 1).coerceAtLeast(0)) else it },
            )
        },
        rollbackOptimistic = { cur, before -> cur.copy(activeCloudMylistVideos = before.activeCloudMylistVideos, activeCloudMylistEntries = before.activeCloudMylistEntries, cloudMylists = before.cloudMylists) },
        mutate = { guard -> deleteMylistItem(mylistId, validId, expectedSession = guard) },
        onSuccessUpdate = { state, _ -> state.markMylistsDirty().copy(actionMessage = "マイリストから削除しました") },
        onFailureUpdate = { state, error -> state.copy(actionMessage = "削除に失敗しました: ${error.localizedMessage ?: "通信エラー"}") },
        reloadNonSuppressedScope = { uiState.value.activeCloudMylist?.takeIf { it.id == mylistId }?.let { openCloudMylist(it) } },
    )
}

fun LibraryViewModel.deleteCloudWatchHistoryItem(videoId: String, expectedSessionGeneration: Long) {
    if (videoId.isBlank() || videoId.equals("all", ignoreCase = true)) return
    launchCloudSingleMutation(
        expectedSessionGeneration = expectedSessionGeneration,
        errorTag = "LibraryCloudHistory",
        actionErrorMessage = "視聴履歴の削除に失敗しました",
        failureLogLabel = "クラウド視聴履歴削除失敗",
        targetScope = LibrarySelectionScope.CLOUD_WATCH_HISTORY,
        cancelHistoryLoads = true,
        optimisticUpdate = { it.copy(cloudWatchItems = it.cloudWatchItems.filterNot { item -> item.video.contentId == videoId }) },
        rollbackOptimistic = { cur, before -> cur.copy(cloudWatchItems = before.cloudWatchItems) },
        mutate = { guard -> deleteCloudWatchHistory(videoId, expectedSession = guard) },
        onSuccessUpdate = { state, _ -> state },
        reloadNonSuppressedScope = { loadCloudWatchHistory(reset = true) },
    )
}

fun LibraryViewModel.clearAllCloudWatchHistory(expectedSessionGeneration: Long) {
    launchCloudSingleMutation(
        expectedSessionGeneration = expectedSessionGeneration,
        errorTag = "LibraryCloudHistory",
        actionErrorMessage = "視聴履歴の全消去に失敗しました",
        failureLogLabel = "クラウド視聴履歴全消去失敗",
        targetScope = LibrarySelectionScope.CLOUD_WATCH_HISTORY,
        cancelHistoryLoads = true,
        optimisticUpdate = { it.copy(cloudWatchItems = emptyList(), cloudWatchNextCursor = null) },
        rollbackOptimistic = { cur, before -> cur.copy(cloudWatchItems = before.cloudWatchItems, cloudWatchNextCursor = before.cloudWatchNextCursor) },
        mutate = { guard -> deleteCloudWatchHistory(null, expectedSession = guard) },
        onSuccessUpdate = { state, _ -> state },
        reloadNonSuppressedScope = { loadCloudWatchHistory(reset = true) },
    )
}

fun LibraryViewModel.unlikeHistoryVideo(videoId: String, expectedSessionGeneration: Long) {
    if (videoId.isBlank()) return
    launchCloudSingleMutation(
        expectedSessionGeneration = expectedSessionGeneration,
        errorTag = "LibraryCloudHistory",
        actionErrorMessage = "いいね！の解除に失敗しました",
        failureLogLabel = "いいね！解除失敗",
        targetScope = LibrarySelectionScope.CLOUD_LIKE_HISTORY,
        cancelHistoryLoads = true,
        optimisticUpdate = { it.copy(cloudLikeItems = it.cloudLikeItems.filterNot { item -> item.video.contentId == videoId }) },
        rollbackOptimistic = { cur, before -> cur.copy(cloudLikeItems = before.cloudLikeItems) },
        mutate = { guard -> unlikeCloudVideo(videoId, expectedSession = guard) },
        onSuccessUpdate = { state, _ -> state },
        reloadNonSuppressedScope = { loadCloudLikeHistory(reset = true) },
    )
}

fun LibraryViewModel.deleteNicoruSendHistory(nicoruId: String, expectedSessionGeneration: Long) {
    if (nicoruId.isBlank()) return
    launchCloudSingleMutation(
        expectedSessionGeneration = expectedSessionGeneration,
        errorTag = "LibraryCloudHistory",
        actionErrorMessage = "ニコるの解除に失敗しました",
        failureLogLabel = "ニコる解除失敗",
        targetScope = LibrarySelectionScope.CLOUD_NICORU_ACTIVE,
        cancelHistoryLoads = true,
        optimisticUpdate = { it.copy(nicoruActiveItems = it.nicoruActiveItems.filterNot { item -> item.deletableNicoruId == nicoruId }) },
        rollbackOptimistic = { cur, before -> cur.copy(nicoruActiveItems = before.nicoruActiveItems) },
        mutate = { guard -> deleteNicoruSendItem(nicoruId, expectedSession = guard) },
        onSuccessUpdate = { state, _ -> state },
        reloadNonSuppressedScope = { loadNicoruActiveHistory(reset = true) },
    )
}
