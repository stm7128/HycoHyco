package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.domain.model.BatchDownloadDeleteResult
import com.github.stm7128.hycohyco.domain.model.DownloadDeleteTarget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * [LibraryViewModel] の選択モード状態遷移・リセットおよびローカル／ダウンロード一括削除操作。
 */
fun LibraryViewModel.enterSelectionMode(
    scope: LibrarySelectionScope,
    visibleKeys: Set<String>,
    detailId: String? = null,
    initialKey: String? = null,
) {
    updateUiState { state ->
        if (state.selectionState.isBusy) return@updateUiState state
        state.copy(
            selectionState = state.selectionState.enter(
                scope = scope,
                visibleKeys = visibleKeys,
                detailId = detailId,
                initialKey = initialKey,
            )
        )
    }
}

fun LibraryViewModel.toggleSelectionKey(key: String, visibleKeys: Set<String>) {
    updateUiState { state ->
        state.copy(selectionState = state.selectionState.toggle(key, visibleKeys))
    }
}

fun LibraryViewModel.toggleSelectAllOrClear(visibleKeys: Set<String>) {
    updateUiState { state ->
        state.copy(selectionState = state.selectionState.selectAllOrClear(visibleKeys))
    }
}

fun LibraryViewModel.pruneSelection(
    expectedScope: LibrarySelectionScope,
    visibleKeys: Set<String>,
    expectedDetailId: String? = null,
) {
    updateUiState { state ->
        val sel = state.selectionState
        if (!sel.isActive || sel.isBusy) return@updateUiState state
        if (sel.scope != expectedScope || sel.detailId != expectedDetailId) return@updateUiState state
        state.copy(selectionState = sel.prune(visibleKeys))
    }
}

fun LibraryViewModel.exitSelectionMode() {
    updateUiState { state ->
        if (state.selectionState.isBusy || !state.selectionState.isActive) return@updateUiState state
        state.copy(selectionState = state.selectionState.exit())
    }
}

internal fun LibraryViewModel.resetSelectionIfIdle() {
    updateUiState { state ->
        if (state.selectionState.isBusy || !state.selectionState.isActive) return@updateUiState state
        state.copy(selectionState = LibrarySelectionState())
    }
}

/** 確定済みの予約ターゲット一覧を用いてダウンロードを一括削除する。 */
fun LibraryViewModel.deleteSelectedDownloads(targets: List<DownloadDeleteTarget>) {
    val distinctTargets = targets.filter { it.videoId.isNotBlank() }.distinctBy { it.videoId }
    if (distinctTargets.isEmpty()) {
        exitSelectionMode()
        return
    }
    val manager = offlineDownloadManager ?: run {
        updateUiState { it.copy(actionMessage = "ダウンロード機能が利用できません") }
        return
    }
    var started = false
    updateUiState { state ->
        if (state.selectionState.isBusy) return@updateUiState state
        started = true
        state.copy(selectionState = state.selectionState.copy(isBusy = true))
    }
    if (!started) return

    scope.launch {
        try {
            val result = manager.deleteDownloads(distinctTargets)
            updateUiState {
                it.copy(
                    selectionState = LibrarySelectionState(),
                    actionMessage = buildBatchDownloadDeleteMessage(result),
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            updateUiState {
                it.copy(
                    selectionState = it.selectionState.copy(isBusy = false),
                    actionMessage = "ダウンロードの一括削除に失敗しました",
                )
            }
        }
    }
}

/** [BatchDownloadDeleteResult] から UI 向け完了メッセージを生成する。 */
internal fun buildBatchDownloadDeleteMessage(result: BatchDownloadDeleteResult): String {
    if (result.deletedCount > 0 &&
        result.obsoleteCount == 0 &&
        result.alreadyDeletingCount == 0 &&
        result.failedCount == 0
    ) {
        return "${result.deletedCount}件のダウンロードを削除しました"
    }
    val parts = mutableListOf<String>()
    if (result.deletedCount > 0) parts += "${result.deletedCount}件のダウンロードを削除しました"
    if (result.obsoleteCount > 0) parts += "削除済み・更新済み ${result.obsoleteCount}件"
    if (result.alreadyDeletingCount > 0) parts += "削除中 ${result.alreadyDeletingCount}件"
    if (result.failedCount > 0) parts += "削除に失敗 ${result.failedCount}件"
    return when {
        parts.isEmpty() -> "削除できるダウンロードはありませんでした"
        result.deletedCount > 0 && parts.size > 1 -> "${parts.first()}（${parts.drop(1).joinToString("・")}）"
        else -> parts.joinToString("・")
    }
}
