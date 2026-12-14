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
 * 公式マイリスト CRUD の統一排他実行アクション群。
 *
 * すべてのクラウド変更操作は [CloudBatchCoordinator.mutationMutex] + [CoroutineStart.UNDISPATCHED]
 * + [SessionRequestGuard] で保護され、進行中の一括削除との同時競合や開始前キャンセルによる
 * Mutex 永久ロックを防止する。
 */
internal fun <R> LibraryViewModel.launchCloudSingleMutation(
    errorTag: String,
    actionErrorMessage: String,
    failureLogLabel: String,
    cancelMylistLoads: Boolean = false,
    cancelHistoryLoads: Boolean = false,
    setCloudLoading: Boolean = false,
    optimisticUpdate: (LibraryUiState) -> LibraryUiState = { it },
    mutate: suspend CloudLibraryRepository.(SessionRequestGuard) -> Result<R>,
    onSuccessUpdate: (LibraryUiState, R) -> LibraryUiState,
    onFailureUpdate: ((LibraryUiState, Throwable) -> LibraryUiState)? = null,
    postUnlockAction: (LibraryViewModel.(Boolean, SessionRequestGuard) -> Unit)? = null,
) {
    val repository = cloudLibraryRepository ?: return
    val guard = currentSessionGuard()
    if (!guard.isLoggedIn) return
    val opId = cloudBatchCoordinator.nextOperationId()

    val launched = scope.launch(start = CoroutineStart.UNDISPATCHED) {
        if (!isActive || !cloudBatchCoordinator.mutationMutex.tryLock()) {
            updateUiState { it.copy(actionMessage = "他のクラウド操作を実行中です") }
            return@launch
        }
        var succeeded = false
        var failedSameSession = false
        try {
            cloudBatchCoordinator.markOperationStarted(opId)
            if (cancelMylistLoads) cancelCloudMylistRequests()
            if (cancelHistoryLoads) cancelCloudHistoryRequests()
            updateUiState { state ->
                val base = if (setCloudLoading) state.copy(isCloudLoading = true) else state
                optimisticUpdate(base)
            }
            val result = suspendRunCatching { repository.mutate(guard).getOrThrow() }
            if (!isSessionCurrent(guard)) return@launch
            result.onSuccess { value ->
                succeeded = true
                updateUiState { state ->
                    if (!isSessionCurrent(guard) || !state.isUserLoggedIn) state else onSuccessUpdate(state, value)
                }
            }.onFailure { error ->
                if (!isSessionCurrent(guard)) return@onFailure
                failedSameSession = true
                safeLogE(errorTag, failureLogLabel, error)
                updateUiState { state ->
                    onFailureUpdate?.invoke(state, error) ?: state.copy(actionMessage = actionErrorMessage)
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } finally {
            cloudBatchCoordinator.releaseOperation(opId)
            if (setCloudLoading && isSessionCurrent(guard)) {
                updateUiState { it.copy(isCloudLoading = false) }
            }
        }
        if ((succeeded || failedSameSession) && isSessionCurrent(guard)) {
            postUnlockAction?.invoke(this@launchCloudSingleMutation, succeeded, guard)
        }
    }
    if (launched.isActive) {
        cloudMutationJob = launched
    }
}

/** 公式マイリストを新規作成する。 */
fun LibraryViewModel.createCloudMylist(name: String, description: String, isPublic: Boolean) {
    mutateCloudMylist(
        successMessage = "マイリストを作成しました",
        mutate = { guard -> createMylist(name, description, isPublic, expectedSession = guard) },
        onSuccess = { state, created ->
            state.copy(cloudMylists = listOf(created) + state.cloudMylists.filterNot { it.id == created.id })
        },
    )
}

/** 公式マイリストのタイトル・説明・公開設定を更新する。 */
fun LibraryViewModel.updateCloudMylist(mylistId: Long, name: String, description: String, isPublic: Boolean) {
    mutateCloudMylist(
        successMessage = "マイリストを更新しました",
        mutate = { guard -> updateMylist(mylistId, name, description, isPublic, expectedSession = guard) },
        onSuccess = { state, _ ->
            fun applyEdit(mylist: CloudMylist): CloudMylist =
                if (mylist.id == mylistId) mylist.copy(name = name, description = description, isPublic = isPublic) else mylist
            state.copy(cloudMylists = state.cloudMylists.map(::applyEdit), activeCloudMylist = state.activeCloudMylist?.let(::applyEdit))
        },
    )
}

/** 公式マイリストを削除する。 */
fun LibraryViewModel.deleteCloudMylist(mylistId: Long) {
    mutateCloudMylist(
        successMessage = "マイリストを削除しました",
        mutate = { guard -> deleteMylist(mylistId, expectedSession = guard) },
        onSuccess = { state, _ ->
            val deletedActive = state.activeCloudMylist?.id == mylistId
            state.copy(
                cloudMylists = state.cloudMylists.filterNot { it.id == mylistId },
                activeCloudMylist = state.activeCloudMylist.takeUnless { deletedActive },
                activeCloudMylistVideos = if (deletedActive) emptyList() else state.activeCloudMylistVideos,
            )
        },
    )
}

private fun <T> LibraryViewModel.mutateCloudMylist(
    successMessage: String,
    mutate: suspend CloudLibraryRepository.(SessionRequestGuard) -> Result<T>,
    onSuccess: (LibraryUiState, T) -> LibraryUiState,
) {
    launchCloudSingleMutation(
        errorTag = "LibraryViewModel",
        actionErrorMessage = "マイリストを変更できませんでした",
        failureLogLabel = "マイリスト変更失敗",
        cancelMylistLoads = true,
        setCloudLoading = true,
        mutate = mutate,
        onSuccessUpdate = { state, changed -> onSuccess(state, changed).copy(actionMessage = successMessage) },
        postUnlockAction = { succeeded, _ -> if (succeeded && uiState.value.isUserLoggedIn) loadCloudMylists() },
    )
}

/** 公式「あとで見る」から正のアイテム ID を指定して単体削除する。 */
fun LibraryViewModel.deleteWatchLaterItem(itemId: String) {
    val numericId = itemId.toLongOrNull()?.takeIf { it > 0L }
    if (numericId == null || uiState.value.watchLaterVideos.any { it.contentId == itemId && it.cloudItemId != numericId }) {
        updateUiState { it.copy(actionMessage = "アイテム ID 未取得のため一覧を更新してください") }
        return
    }
    val validId = numericId.toString()
    launchCloudSingleMutation(
        errorTag = "LibraryViewModel",
        actionErrorMessage = "削除に失敗しました",
        failureLogLabel = "あとで見る削除失敗",
        cancelMylistLoads = true,
        optimisticUpdate = { state ->
            state.copy(watchLaterVideos = state.watchLaterVideos.filterNot { it.cloudItemId == numericId })
        },
        mutate = { guard -> deleteWatchLaterItem(validId, expectedSession = guard) },
        onSuccessUpdate = { state, _ -> state.copy(actionMessage = "あとで見るから削除しました") },
        onFailureUpdate = { state, error ->
            state.copy(actionMessage = "削除に失敗しました: ${error.localizedMessage ?: "通信エラー"}")
        },
        postUnlockAction = { succeeded, _ -> if (!succeeded) refreshCloudData() },
    )
}

/** 公式マイリストから正のアイテム ID を指定して単体削除する。 */
fun LibraryViewModel.deleteCloudMylistItem(mylistId: Long, itemId: String) {
    val numericId = itemId.toLongOrNull()?.takeIf { it > 0L }
    if (numericId == null || uiState.value.activeCloudMylistVideos.any { it.contentId == itemId && it.cloudItemId != numericId }) {
        updateUiState { it.copy(actionMessage = "アイテム ID 未取得のため一覧を更新してください") }
        return
    }
    val validId = numericId.toString()
    launchCloudSingleMutation(
        errorTag = "LibraryViewModel",
        actionErrorMessage = "削除に失敗しました",
        failureLogLabel = "マイリスト内動画削除失敗",
        cancelMylistLoads = true,
        optimisticUpdate = { state ->
            state.copy(activeCloudMylistVideos = state.activeCloudMylistVideos.filterNot { it.cloudItemId == numericId })
        },
        mutate = { guard -> deleteMylistItem(mylistId, validId, expectedSession = guard) },
        onSuccessUpdate = { state, _ -> state.copy(actionMessage = "マイリストから削除しました") },
        onFailureUpdate = { state, error ->
            state.copy(actionMessage = "削除に失敗しました: ${error.localizedMessage ?: "通信エラー"}")
        },
        postUnlockAction = { succeeded, _ ->
            if (!succeeded) {
                uiState.value.activeCloudMylist?.takeIf { it.id == mylistId }?.let { openCloudMylist(it) }
            }
        },
    )
}

/** クラウド視聴履歴から指定動画を単体削除する。 */
fun LibraryViewModel.deleteCloudWatchHistoryItem(videoId: String) {
    if (videoId.isBlank() || videoId.equals("all", ignoreCase = true)) return
    launchCloudSingleMutation(
        errorTag = "LibraryCloudHistory",
        actionErrorMessage = "視聴履歴の削除に失敗しました",
        failureLogLabel = "クラウド視聴履歴削除失敗",
        cancelHistoryLoads = true,
        optimisticUpdate = { state ->
            state.copy(cloudWatchItems = state.cloudWatchItems.filterNot { it.video.contentId == videoId })
        },
        mutate = { guard -> deleteCloudWatchHistory(videoId, expectedSession = guard) },
        onSuccessUpdate = { state, _ -> state },
        postUnlockAction = { succeeded, _ -> if (!succeeded) loadCloudWatchHistory(reset = true) },
    )
}

/** クラウド視聴履歴を全件削除する。 */
fun LibraryViewModel.clearAllCloudWatchHistory() {
    launchCloudSingleMutation(
        errorTag = "LibraryCloudHistory",
        actionErrorMessage = "視聴履歴の全消去に失敗しました",
        failureLogLabel = "クラウド視聴履歴全消去失敗",
        cancelHistoryLoads = true,
        optimisticUpdate = { state -> state.copy(cloudWatchItems = emptyList(), cloudWatchNextCursor = null) },
        mutate = { guard -> deleteCloudWatchHistory(null, expectedSession = guard) },
        onSuccessUpdate = { state, _ -> state },
        postUnlockAction = { succeeded, _ -> if (!succeeded) loadCloudWatchHistory(reset = true) },
    )
}

/** いいね！履歴から指定動画のいいねを単体解除する。 */
fun LibraryViewModel.unlikeHistoryVideo(videoId: String) {
    if (videoId.isBlank()) return
    launchCloudSingleMutation(
        errorTag = "LibraryCloudHistory",
        actionErrorMessage = "いいね！の解除に失敗しました",
        failureLogLabel = "いいね！解除失敗",
        cancelHistoryLoads = true,
        optimisticUpdate = { state ->
            state.copy(cloudLikeItems = state.cloudLikeItems.filterNot { it.video.contentId == videoId })
        },
        mutate = { guard -> unlikeCloudVideo(videoId, expectedSession = guard) },
        onSuccessUpdate = { state, _ -> state },
        postUnlockAction = { succeeded, _ -> if (!succeeded) loadCloudLikeHistory(reset = true) },
    )
}

/** ニコった履歴から API 由来の `deletableNicoruId` を指定して単体解除する。 */
fun LibraryViewModel.deleteNicoruSendHistory(nicoruId: String) {
    if (nicoruId.isBlank()) return
    launchCloudSingleMutation(
        errorTag = "LibraryCloudHistory",
        actionErrorMessage = "ニコるの解除に失敗しました",
        failureLogLabel = "ニコる解除失敗",
        cancelHistoryLoads = true,
        optimisticUpdate = { state ->
            state.copy(nicoruActiveItems = state.nicoruActiveItems.filterNot { it.deletableNicoruId == nicoruId })
        },
        mutate = { guard -> deleteNicoruSendItem(nicoruId, expectedSession = guard) },
        onSuccessUpdate = { state, _ -> state },
        postUnlockAction = { succeeded, _ -> if (!succeeded) loadNicoruActiveHistory(reset = true) },
    )
}
