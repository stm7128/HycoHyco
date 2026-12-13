package com.github.stm7128.hycohyco.domain.model

/**
 * 確認時点で確定したダウンロード削除対象（動画 ID と予約 ID の組）。
 */
data class DownloadDeleteTarget(
    val videoId: String,
    val reservationId: String,
)

/**
 * 単一ダウンロード削除操作の最終判定結果。
 */
enum class DownloadDeleteOutcome {
    /** ファイル・DB ともに今回の削除対象として確定削除した。 */
    DELETED,

    /** DB レコードが既に存在しない、または別予約 ID へ差し替え済みだったため削除せず終了した。 */
    OBSOLETE,

    /** 同一動画 ID で別の削除処理が先に進行中だったためスキップした。 */
    ALREADY_DELETING,

    /** ファイル削除または DB 削除で例外が発生した（他項目は継続）。 */
    FAILED,
}

/**
 * ダウンロード一括削除の結果集計。
 */
data class BatchDownloadDeleteResult(
    val deletedCount: Int = 0,
    val obsoleteCount: Int = 0,
    val alreadyDeletingCount: Int = 0,
    val failedCount: Int = 0,
)
