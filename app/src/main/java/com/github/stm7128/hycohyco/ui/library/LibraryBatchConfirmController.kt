package com.github.stm7128.hycohyco.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect

/**
 * ライブラリ選択一括削除・解除の確認ダイアログ用スナップショットと確定時再照合ヘルパー（R-02 / N-05）、
 * および 6 段階 BackHandler 優先順位判定（R-05）。
 */
internal data class BatchConfirmSnapshot<T>(
    val scope: LibrarySelectionScope,
    val detailId: String?,
    val sessionGeneration: Long,
    val visibleKeys: Set<String>,
    val selectedKeys: Set<String>,
    val payloadTargets: List<T>,
    val confirmToken: Long? = null,
    val needsReconfirm: Boolean = false,
)

internal sealed interface BatchConfirmResolution<out T> {
    data object Close : BatchConfirmResolution<Nothing>
    data class Reconfirm<T>(val updated: BatchConfirmSnapshot<T>) : BatchConfirmResolution<T>
    data class Execute<T>(val payloadTargets: List<T>, val confirmToken: Long?) : BatchConfirmResolution<T>
}

internal fun <T> resolveBatchConfirmAction(
    snapshot: BatchConfirmSnapshot<T>,
    currentScope: LibrarySelectionScope?,
    currentDetailId: String?,
    currentSessionGeneration: Long,
    currentVisibleKeys: Set<String>,
    currentEffectiveSelected: Set<String>,
    currentPayloadTargets: List<T>,
): BatchConfirmResolution<T> {
    if (currentScope != snapshot.scope ||
        currentDetailId != snapshot.detailId ||
        currentSessionGeneration != snapshot.sessionGeneration ||
        currentEffectiveSelected.isEmpty() ||
        currentPayloadTargets.isEmpty()
    ) {
        return BatchConfirmResolution.Close
    }
    val changed = snapshot.visibleKeys != currentVisibleKeys ||
        snapshot.selectedKeys != currentEffectiveSelected ||
        snapshot.payloadTargets != currentPayloadTargets
    if (changed) {
        return BatchConfirmResolution.Reconfirm(
            snapshot.copy(
                visibleKeys = currentVisibleKeys,
                selectedKeys = currentEffectiveSelected,
                payloadTargets = currentPayloadTargets,
                needsReconfirm = true,
            ),
        )
    }
    return BatchConfirmResolution.Execute(snapshot.payloadTargets, snapshot.confirmToken)
}

internal enum class LibraryBackDecision {
    NONE,
    DISMISS_BATCH_DOWNLOAD_SHEET,
    CONSUME_BUSY_SELECTION,
    EXIT_SELECTION_MODE,
    EXIT_PLAYLIST_REORDER_MODE,
    CLOSE_PLAYLIST_DETAIL,
    CLOSE_CLOUD_MYLIST_DETAIL,
}

internal fun resolveLibraryBackDecision(
    isPlayerExpanded: Boolean,
    hasActiveOverlay: Boolean,
    hasBatchSheetOpen: Boolean,
    hasInnerDialogOpen: Boolean,
    selectionActive: Boolean,
    selectionBusy: Boolean,
    isPlaylistReorderMode: Boolean,
    hasActivePlaylist: Boolean,
    hasActiveCloudMylist: Boolean,
): LibraryBackDecision {
    if (isPlayerExpanded || hasActiveOverlay) return LibraryBackDecision.NONE
    if (hasBatchSheetOpen) return LibraryBackDecision.DISMISS_BATCH_DOWNLOAD_SHEET
    if (hasInnerDialogOpen) return LibraryBackDecision.NONE
    if (selectionActive) {
        return if (selectionBusy) LibraryBackDecision.CONSUME_BUSY_SELECTION
        else LibraryBackDecision.EXIT_SELECTION_MODE
    }
    if (isPlaylistReorderMode && hasActivePlaylist) return LibraryBackDecision.EXIT_PLAYLIST_REORDER_MODE
    if (hasActivePlaylist) return LibraryBackDecision.CLOSE_PLAYLIST_DETAIL
    if (hasActiveCloudMylist) return LibraryBackDecision.CLOSE_CLOUD_MYLIST_DETAIL
    return LibraryBackDecision.NONE
}

internal fun formatReconfirmNotice(needsReconfirm: Boolean, actionVerb: String): String =
    if (needsReconfirm) "\n※ 一覧更新のため対象を再集計しました。再度「${actionVerb}」を押すと実行します。" else ""

@Composable
internal fun <T> LibraryVerifiedBatchConfirmDialog(
    snapshot: BatchConfirmSnapshot<T>?,
    currentScope: LibrarySelectionScope?,
    currentDetailId: String?,
    currentSessionGeneration: Long,
    currentVisibleKeys: Set<String>,
    currentEffectiveSelected: Set<String>,
    currentPayloadTargets: List<T>,
    isBusy: Boolean,
    title: String,
    buildMessage: (count: Int, needsReconfirm: Boolean) -> String,
    confirmText: String,
    onSnapshotChange: (BatchConfirmSnapshot<T>?) -> Unit,
    onCancelConfirmToken: () -> Unit = {},
    onExecute: (payloadTargets: List<T>, confirmToken: Long?) -> Unit,
) {
    LaunchedEffect(snapshot, currentScope, currentDetailId, currentSessionGeneration, currentVisibleKeys, currentEffectiveSelected) {
        val active = snapshot ?: return@LaunchedEffect
        if (currentScope != active.scope ||
            currentDetailId != active.detailId ||
            currentSessionGeneration != active.sessionGeneration ||
            currentVisibleKeys.isEmpty() ||
            currentEffectiveSelected.isEmpty()
        ) {
            if (active.confirmToken != null) onCancelConfirmToken()
            onSnapshotChange(null)
        }
    }
    LibraryBatchActionConfirmDialog(
        visible = snapshot != null,
        title = title,
        message = buildMessage(snapshot?.payloadTargets?.size ?: 0, snapshot?.needsReconfirm == true),
        confirmText = confirmText,
        isBusy = isBusy,
        onDismissRequest = {
            if (snapshot?.confirmToken != null) onCancelConfirmToken()
            onSnapshotChange(null)
        },
        onConfirm = {
            val current = snapshot ?: return@LibraryBatchActionConfirmDialog
            when (
                val res = resolveBatchConfirmAction(
                    snapshot = current,
                    currentScope = currentScope,
                    currentDetailId = currentDetailId,
                    currentSessionGeneration = currentSessionGeneration,
                    currentVisibleKeys = currentVisibleKeys,
                    currentEffectiveSelected = currentEffectiveSelected,
                    currentPayloadTargets = currentPayloadTargets,
                )
            ) {
                BatchConfirmResolution.Close -> {
                    if (current.confirmToken != null) onCancelConfirmToken()
                    onSnapshotChange(null)
                }
                is BatchConfirmResolution.Reconfirm -> onSnapshotChange(res.updated)
                is BatchConfirmResolution.Execute -> {
                    onSnapshotChange(null)
                    onExecute(res.payloadTargets, res.confirmToken)
                }
            }
        },
    )
}
