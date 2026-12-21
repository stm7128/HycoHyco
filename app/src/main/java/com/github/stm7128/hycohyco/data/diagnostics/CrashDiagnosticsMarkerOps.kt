package com.github.stm7128.hycohyco.data.diagnostics

import java.io.File
import java.io.IOException

/**
 * [FileCrashDiagnosticsStore] の有効化・無効化・削除・上書き後のマーカー遷移ヘルパー。
 * 呼び出し元がファイルロック（`fileLock`）を保持した状態で呼び出すこと。
 */
internal class CrashDiagnosticsMarkerOps(
    private val directory: File,
    private val enabledFlagFile: File,
    private val enabledTempFile: File,
    private val recordFile: File,
    private val recordTempFile: File,
    private val deletePendingFlagFile: File,
    private val deletePendingTempFile: File,
) {
    fun writePendingMarker(state: PendingMarkerState): Boolean =
        CrashDiagnosticsFiles.tryWritePendingMarker(
            directory,
            deletePendingFlagFile,
            deletePendingTempFile,
            state,
        )

    fun deleteRecordFiles(): Boolean {
        val tempDeleted = CrashDiagnosticsFiles.deleteIfExists(recordTempFile)
        val mainDeleted = CrashDiagnosticsFiles.deleteIfExists(recordFile)
        return tempDeleted && mainDeleted
    }

    fun disable(prevMarker: PendingMarkerState): Pair<PendingMarkerState, Result<Unit>> {
        val hasFlagFiles = enabledFlagFile.exists() || enabledTempFile.exists()
        val hasRecordFiles = recordFile.exists() || recordTempFile.exists()
        if (hasFlagFiles || hasRecordFiles) {
            writePendingMarker(
                PendingMarkerState(
                    flagDisablePending = hasFlagFiles || prevMarker.flagDisablePending,
                    recordDeletePending = hasRecordFiles || prevMarker.recordDeletePending,
                    deleteReason = CrashRecordDeleteReason.DISABLE,
                ),
            )
        }

        val flagDeleted = CrashDiagnosticsFiles.deleteIfExists(enabledFlagFile) &&
            CrashDiagnosticsFiles.deleteIfExists(enabledTempFile)
        val recordDeleted = deleteRecordFiles()
        val resolvedReason = if (!recordDeleted) CrashRecordDeleteReason.DISABLE else prevMarker.deleteReason
        val nextMarker = PendingMarkerState(
            flagDisablePending = !flagDeleted,
            recordDeletePending = !recordDeleted,
            deleteReason = resolvedReason,
        )

        val markerSynced = writePendingMarker(nextMarker)
        if (!flagDeleted || !recordDeleted) {
            val message = when {
                !flagDeleted && !recordDeleted -> "診断の無効化と記録削除に失敗しました"
                !flagDeleted -> "診断の無効化状態の保存に失敗しました"
                else -> "診断を無効化しましたが記録の削除に失敗しました"
            }
            return nextMarker to Result.failure(IOException(message))
        }
        if (!markerSynced) {
            val failClosed = PendingMarkerState(
                flagDisablePending = false,
                recordDeletePending = true,
                deleteReason = CrashRecordDeleteReason.DISABLE,
            )
            return failClosed to Result.failure(IOException("診断の削除保留状態の解除に失敗しました"))
        }
        return PendingMarkerState() to Result.success(Unit)
    }

    fun deleteRecord(
        prevMarker: PendingMarkerState,
        reason: CrashRecordDeleteReason,
    ): Pair<PendingMarkerState, Result<Unit>> {
        val effectiveReason = if (
            prevMarker.recordDeletePending && prevMarker.deleteReason == CrashRecordDeleteReason.SESSION
        ) {
            CrashRecordDeleteReason.SESSION
        } else {
            reason
        }
        val hasRecordFiles = recordFile.exists() || recordTempFile.exists()
        if (hasRecordFiles) {
            writePendingMarker(
                PendingMarkerState(
                    flagDisablePending = prevMarker.flagDisablePending,
                    recordDeletePending = true,
                    deleteReason = effectiveReason,
                ),
            )
        }

        if (!deleteRecordFiles()) {
            val failedMarker = PendingMarkerState(
                flagDisablePending = prevMarker.flagDisablePending,
                recordDeletePending = true,
                deleteReason = effectiveReason,
            )
            writePendingMarker(failedMarker)
            return failedMarker to Result.failure(IOException("診断記録の削除に失敗しました"))
        }

        if (!hasRecordFiles && prevMarker.isEmpty) {
            return prevMarker to Result.success(Unit)
        }

        val nextMarker = PendingMarkerState(flagDisablePending = prevMarker.flagDisablePending)
        return if (writePendingMarker(nextMarker)) {
            nextMarker to Result.success(Unit)
        } else {
            val failClosed = prevMarker.copy(recordDeletePending = true, deleteReason = effectiveReason)
            failClosed to Result.failure(IOException("診断の削除保留状態の解除に失敗しました"))
        }
    }
}
