package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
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
    targets: List<T>,
    actionLabel: String,
    validateId: (T) -> Boolean,
    sendDelete: suspend (T, SessionRequestGuard) -> Result<Unit>,
    applySucceededOptimistically: (LibraryUiState, List<T>) -> LibraryUiState,
    reloadAfterCompletion: () -> Unit,
) {
    if (targets.isEmpty()) { exitSelectionMode(); return }
    val guard = cloudBatchCoordinator.consumeConfirmation(confirmationToken) ?: run {
        updateUiState { it.copy(actionMessage = "確認情報が無効になったため再度お試しください") }
        return
    }
    if (!cloudBatchCoordinator.mutationMutex.tryLock()) return
    val repo = cloudLibraryRepository ?: run {
        cloudBatchCoordinator.mutationMutex.unlock()
        return
    }

    cloudHistoryRequestId++
    cloudMylistRequestId++
    updateUiState { it.copy(selectionState = it.selectionState.copy(isBusy = true)) }
    cloudMutationJob = scope.launch {
        var shouldReload = false
        try {
            val result = executeCloudBatchDelete(
                targets = targets,
                validateId = validateId,
                isSessionCurrent = { isSessionCurrent(guard) },
                sendDelete = { target -> sendDelete(target, guard) },
            )
            shouldReload = result.shouldReload
            if (isSessionCurrent(guard)) {
                updateUiState { state ->
                    val optimistic = if (result.succeededKeys.isNotEmpty()) {
                        applySucceededOptimistically(state, result.succeededKeys)
                    } else {
                        state
                    }
                    optimistic.copy(
                        selectionState = LibrarySelectionState(),
                        actionMessage = buildCloudBatchDeleteSummaryMessage(actionLabel, result),
                    )
                }
            }
        } finally {
            if (cloudBatchCoordinator.mutationMutex.isLocked) {
                cloudBatchCoordinator.mutationMutex.unlock()
            }
        }
        // デッドロック防止のため Mutex 解放後にバックグラウンド再読込を起動する
        if (shouldReload && isSessionCurrent(guard)) {
            reloadAfterCompletion()
        }
    }
}

/** 公式「あとで見る」の選択項目（正の `cloudItemId > 0L` のみ）を一括削除する。 */
fun LibraryViewModel.deleteSelectedWatchLaterItems(confirmationToken: Long, itemIds: List<Long>) {
    val repo = cloudLibraryRepository ?: return
    val distinct = itemIds.distinct()
    launchCloudBatchMutation(
        confirmationToken = confirmationToken,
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
