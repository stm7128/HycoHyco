package com.github.stm7128.hycohyco.data.download

import com.github.stm7128.hycohyco.domain.model.BatchDownloadDeleteResult
import com.github.stm7128.hycohyco.domain.model.DownloadDeleteOutcome
import com.github.stm7128.hycohyco.domain.model.DownloadDeleteTarget
import com.github.stm7128.hycohyco.domain.repository.DownloadRepository

/**
 * 予約単位の安全な単体／一括ダウンロード削除コーディネーター。
 */
internal suspend fun deleteSingleDownloadTarget(
    target: DownloadDeleteTarget,
    downloadRepository: DownloadRepository,
    deleteFiles: ((String) -> Unit)?,
    operations: OfflineDownloadOperations = offlineDownloadOperations,
): DownloadDeleteOutcome {
    if (target.videoId.isBlank()) return DownloadDeleteOutcome.OBSOLETE
    return operations.delete(
        videoId = target.videoId,
        shouldProceedDelete = {
            downloadRepository.getDownload(target.videoId)?.reservationId == target.reservationId
        },
        deleteFilesAndRecord = {
            deleteFiles?.invoke(target.videoId)
            downloadRepository.deleteDownloadIfCurrent(target.videoId, target.reservationId)
        },
    )
}

/**
 * 指定された予約ターゲット群を 1 件ずつ隔離して削除し、結果内訳を集計する。
 *
 * ファイル削除や DB 削除で非キャンセル例外が発生しても当該項目を [DownloadDeleteOutcome.FAILED] として後続を継続する。
 */
internal suspend fun deleteDownloadTargetsBatch(
    targets: List<DownloadDeleteTarget>,
    deleteSingle: suspend (DownloadDeleteTarget) -> DownloadDeleteOutcome,
): BatchDownloadDeleteResult {
    val distinctTargets = targets.filter { it.videoId.isNotBlank() }.distinctBy { it.videoId }
    var deletedCount = 0
    var obsoleteCount = 0
    var alreadyDeletingCount = 0
    var failedCount = 0

    for (target in distinctTargets) {
        when (deleteSingle(target)) {
            DownloadDeleteOutcome.DELETED -> deletedCount++
            DownloadDeleteOutcome.OBSOLETE -> obsoleteCount++
            DownloadDeleteOutcome.ALREADY_DELETING -> alreadyDeletingCount++
            DownloadDeleteOutcome.FAILED -> failedCount++
        }
    }
    return BatchDownloadDeleteResult(
        deletedCount = deletedCount,
        obsoleteCount = obsoleteCount,
        alreadyDeletingCount = alreadyDeletingCount,
        failedCount = failedCount,
    )
}
