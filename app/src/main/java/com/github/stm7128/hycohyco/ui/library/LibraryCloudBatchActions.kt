package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 確認ダイアログ表示時に呼び出し、Cookie を含む [SessionRequestGuard] を ViewModel 内部へ退避し、
 * UI へは使い捨ての確認トークンのみを返す。
 */
fun LibraryViewModel.issueCloudBatchConfirmToken(): Long =
    cloudBatchCoordinator.issueConfirmation(currentSessionGuard())

fun LibraryViewModel.cancelCloudBatchConfirmation() {
    cloudBatchCoordinator.invalidate()
}

private fun <T> LibraryViewModel.launchCloudBatchMutation(
    confirmationToken: Long,
    targetScope: LibrarySelectionScope,
    targetDetailId: String? = null,
    targets: List<T>,
    actionLabel: String,
    validateId: (T) -> Boolean,
    sendDelete: suspend (T, SessionRequestGuard) -> Result<Unit>,
    applySucceededOptimistically: (LibraryUiState, List<T>) -> LibraryUiState,
    reloadAfterCompletion: () -> Unit,
) {
    if (targets.isEmpty()) { exitSelectionMode(); return }
    if (cloudLibraryRepository == null) {
        cloudBatchCoordinator.invalidate()
        return
    }
    val opId = cloudBatchCoordinator.nextOperationId()
    val launched = scope.launch(start = CoroutineStart.UNDISPATCHED) {
        if (!isActive || !cloudBatchCoordinator.mutationMutex.tryLock()) {
            updateUiState { it.copy(actionMessage = "他のクラウド操作を実行中です") }
            return@launch
        }
        var completedNormally = false
        var shouldReload = false
        var reloadGuard: SessionRequestGuard? = null
        var partialCancelledResult: CloudBatchDeleteResult<T>? = null
        try {
            cloudBatchCoordinator.markOperationStarted(opId)
            val guard = cloudBatchCoordinator.consumeConfirmation(confirmationToken)
            if (guard == null || !isSessionCurrent(guard)) {
                updateUiState {
                    it.copy(
                        selectionState = if (it.selectionState.scope == targetScope) LibrarySelectionState() else it.selectionState,
                        actionMessage = "確認情報が無効になったため再度お試しください",
                    )
                }
                return@launch
            }
            reloadGuard = guard
            // 一括削除中は既存のクラウド取得 Job をキャンセルし、Loading 固着を防止する
            cancelCloudHistoryRequests()
            cancelCloudMylistRequests()
            updateUiState {
                it.copy(
                    selectionState = it.selectionState.copy(isBusy = true),
                    dirtyCloudScopes = it.dirtyCloudScopes - targetScope,
                )
            }
            val result = executeCloudBatchDelete(
                targets = targets,
                validateId = validateId,
                isSessionCurrent = { isSessionCurrent(guard) },
                sendDelete = { target -> sendDelete(target, guard) },
                onCancelledResult = { partialCancelledResult = it },
            )
            shouldReload = result.shouldReload
            completedNormally = true
            if (isSessionCurrent(guard)) {
                updateUiState { state ->
                    val optimistic = if (result.succeededKeys.isNotEmpty()) {
                        applySucceededOptimistically(state, result.succeededKeys)
                    } else {
                        state
                    }
                    val updatedRateLimits = if (result.stopReason == CloudBatchStopReason.RATE_LIMITED_429) {
                        val cooldownSec = (result.retryAfterSeconds ?: DEFAULT_RATE_LIMIT_COOLDOWN_SECONDS).coerceAtLeast(1L)
                        optimistic.cloudRateLimitUntilMs + (targetScope to (cloudBatchCoordinator.currentTimeMs() + cooldownSec * 1000L))
                    } else {
                        optimistic.cloudRateLimitUntilMs
                    }
                    val suppressAutoReload = result.stopReason in setOf(
                        CloudBatchStopReason.UNAUTHORIZED_401,
                        CloudBatchStopReason.FORBIDDEN_403,
                        CloudBatchStopReason.RATE_LIMITED_429,
                        CloudBatchStopReason.NETWORK_ERROR,
                    )
                    optimistic.copy(
                        cloudRateLimitUntilMs = updatedRateLimits,
                        suppressedAutoReloadScopes = if (suppressAutoReload) {
                            optimistic.suppressedAutoReloadScopes + targetScope
                        } else {
                            optimistic.suppressedAutoReloadScopes - targetScope
                        },
                        selectionState = LibrarySelectionState(),
                        actionMessage = buildCloudBatchDeleteSummaryMessage(actionLabel, result),
                    )
                }
            }
        } catch (ce: CancellationException) {
            val guard = reloadGuard
            val cancelled = partialCancelledResult
            if (guard != null && isSessionCurrent(guard) && cancelled != null && cancelled.succeededKeys.isNotEmpty()) {
                updateUiState { applySucceededOptimistically(it, cancelled.succeededKeys) }
            }
            throw ce
        } finally {
            cloudBatchCoordinator.releaseOperation(opId)
            if (!completedNormally) {
                val sameSession = reloadGuard?.let(::isSessionCurrent) == true
                updateUiState { state ->
                    val clearedSelection = if (state.selectionState.scope == targetScope || state.selectionState.scope == null) {
                        LibrarySelectionState()
                    } else {
                        state.selectionState
                    }
                    state.copy(
                        selectionState = clearedSelection,
                        dirtyCloudScopes = if (sameSession) state.dirtyCloudScopes + targetScope else state.dirtyCloudScopes,
                    )
                }
            }
        }
        // デッドロック防止のため Mutex 解放後に再読込・移動先未読込タブ自動取得を一元判定する
        val guard = reloadGuard
        if (!isSessionCurrent(guard)) return@launch
        var reloadedScope: LibrarySelectionScope? = null
        if (shouldReload) {
            if (isViewingCloudScope(uiState.value, targetScope, targetDetailId)) {
                reloadAfterCompletion()
                reloadedScope = targetScope
            } else {
                updateUiState { s -> s.copy(dirtyCloudScopes = s.dirtyCloudScopes + targetScope) }
            }
        }
        reconcileCloudReloadAfterMutation(guard = guard, alreadyReloadedScope = reloadedScope)
    }
    if (launched.isActive) {
        cloudMutationJob = launched
    }
}

/** 公式「あとで見る」の選択項目（正の `cloudItemId > 0L` のみ）を一括削除する。 */
fun LibraryViewModel.deleteSelectedWatchLaterItems(confirmationToken: Long, itemIds: List<Long>) {
    val repo = cloudLibraryRepository ?: return
    val distinct = itemIds.distinct()
    launchCloudBatchMutation(
        confirmationToken = confirmationToken,
        targetScope = LibrarySelectionScope.WATCH_LATER,
        targets = distinct,
        actionLabel = "あとで見るから削除",
        validateId = { it > 0L },
        sendDelete = { itemId, guard -> repo.deleteWatchLaterItem(itemId.toString(), expectedSession = guard) },
        applySucceededOptimistically = { state, succeeded ->
            val removed = succeeded.toSet()
            state.copy(watchLaterVideos = state.watchLaterVideos.filter { it.cloudItemId !in removed })
        },
        reloadAfterCompletion = { refreshCloudData() },
    )
}

/** 公式マイリスト詳細の選択項目（所有確認済み＆正の `cloudItemId > 0L` のみ）を一括削除する。 */
fun LibraryViewModel.deleteSelectedCloudMylistItems(confirmationToken: Long, mylistId: Long, itemIds: List<Long>) {
    val repo = cloudLibraryRepository ?: return
    val isOwned = uiState.value.cloudMylists.any { it.id == mylistId }
    if (!isOwned) {
        cloudBatchCoordinator.invalidate()
        updateUiState { it.copy(actionMessage = "このマイリストの項目は削除できません") }
        return
    }
    val distinct = itemIds.distinct()
    launchCloudBatchMutation(
        confirmationToken = confirmationToken,
        targetScope = LibrarySelectionScope.CLOUD_MYLIST_DETAIL,
        targetDetailId = mylistId.toString(),
        targets = distinct,
        actionLabel = "マイリストから削除",
        validateId = { it > 0L },
        sendDelete = { itemId, guard -> repo.deleteMylistItem(mylistId, itemId.toString(), expectedSession = guard) },
        applySucceededOptimistically = { state, succeeded ->
            val removed = succeeded.toSet()
            val updatedVideos = state.activeCloudMylistVideos.filter { it.cloudItemId !in removed }
            val updatedMylists = state.cloudMylists.map { m ->
                if (m.id == mylistId) m.copy(itemsCount = (m.itemsCount - removed.size).coerceAtLeast(0)) else m
            }
            state.copy(activeCloudMylistVideos = updatedVideos, cloudMylists = updatedMylists)
        },
        reloadAfterCompletion = {
            uiState.value.activeCloudMylist?.takeIf { it.id == mylistId }?.let { openCloudMylist(it) }
        },
    )
}

/** クラウド視聴履歴の選択動画 ID を一括削除する（空文字・`"all"` 拒否）。 */
fun LibraryViewModel.deleteSelectedCloudWatchHistory(confirmationToken: Long, videoIds: List<String>) {
    val repo = cloudLibraryRepository ?: return
    val distinct = videoIds.distinct()
    launchCloudBatchMutation(
        confirmationToken = confirmationToken,
        targetScope = LibrarySelectionScope.CLOUD_WATCH_HISTORY,
        targets = distinct,
        actionLabel = "視聴履歴から削除",
        validateId = { it.isNotBlank() && !it.equals("all", ignoreCase = true) },
        sendDelete = { videoId, guard -> repo.deleteCloudWatchHistoryVideo(videoId, expectedSession = guard) },
        applySucceededOptimistically = { state, succeeded ->
            val removed = succeeded.toSet()
            state.copy(cloudWatchItems = state.cloudWatchItems.filter { it.video.contentId !in removed })
        },
        reloadAfterCompletion = { loadCloudWatchHistory(reset = true) },
    )
}

/** クラウドいいね！履歴の選択動画のいいねを一括解除する。 */
fun LibraryViewModel.unlikeSelectedCloudHistory(confirmationToken: Long, videoIds: List<String>) {
    val repo = cloudLibraryRepository ?: return
    val distinct = videoIds.distinct()
    launchCloudBatchMutation(
        confirmationToken = confirmationToken,
        targetScope = LibrarySelectionScope.CLOUD_LIKE_HISTORY,
        targets = distinct,
        actionLabel = "いいねを解除",
        validateId = { it.isNotBlank() },
        sendDelete = { videoId, guard -> repo.unlikeCloudVideo(videoId, expectedSession = guard) },
        applySucceededOptimistically = { state, succeeded ->
            val removed = succeeded.toSet()
            state.copy(cloudLikeItems = state.cloudLikeItems.filter { it.video.contentId !in removed })
        },
        reloadAfterCompletion = { loadCloudLikeHistory(reset = true) },
    )
}

/** ニコった履歴（送信分）の API 由来 `deletableNicoruId` のみを一括解除する。 */
fun LibraryViewModel.deleteSelectedNicoruSendItems(confirmationToken: Long, nicoruIds: List<String>) {
    val repo = cloudLibraryRepository ?: return
    val distinct = nicoruIds.distinct()
    launchCloudBatchMutation(
        confirmationToken = confirmationToken,
        targetScope = LibrarySelectionScope.CLOUD_NICORU_ACTIVE,
        targets = distinct,
        actionLabel = "ニコるを解除",
        validateId = { it.isNotBlank() },
        sendDelete = { nicoruId, guard -> repo.deleteNicoruSendItem(nicoruId, expectedSession = guard) },
        applySucceededOptimistically = { state, succeeded ->
            val removed = succeeded.toSet()
            state.copy(nicoruActiveItems = state.nicoruActiveItems.filter { it.deletableNicoruId !in removed })
        },
        reloadAfterCompletion = { loadNicoruActiveHistory(reset = true) },
    )
}
