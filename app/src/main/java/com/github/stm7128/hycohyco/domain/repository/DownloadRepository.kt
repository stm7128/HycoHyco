package com.github.stm7128.hycohyco.domain.repository

import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.domain.model.DownloadEnqueueResult
import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem
import kotlinx.coroutines.flow.Flow

/**
 * オフラインダウンロード管理リポジトリのインターフェース
 */
interface DownloadRepository {

    /**
     * 保存済み・保存中のすべてのダウンロード一覧を監視する Flow
     */
    fun getAllDownloads(): Flow<List<DownloadedVideoItem>>

    /**
     * 指定動画IDのダウンロード情報を同期取得
     */
    fun getDownload(videoId: String): DownloadedVideoItem?

    /**
     * 指定動画IDのダウンロード状態を監視する Flow
     */
    fun getDownloadFlow(videoId: String): Flow<DownloadedVideoItem?>

    /**
     * ダウンロード情報を新規追加または更新
     */
    fun reserveDownload(item: DownloadedVideoItem): DownloadEnqueueResult

    /** 進捗パーセントを更新 (0〜100) */
    fun updateProgress(videoId: String, progressPercent: Int)

    /** 予約識別子と `DOWNLOADING` 状態が一致する場合のみ進捗パーセントを更新する。 */
    fun updateProgressIfCurrent(
        videoId: String,
        expectedReservationId: String,
        progressPercent: Int,
    ): Boolean

    /** 旧仕様移行で空文字のまま残った待機行へ予約識別子を 1 度だけ採番する。 */
    fun assignReservationIdIfEmpty(videoId: String, newReservationId: String): Boolean

    /**
     * ダウンロードステータスとエラーメッセージを更新
     */
    fun updateStatus(
        videoId: String,
        status: DownloadStatus,
        progressPercent: Int = 0,
        errorMessage: String? = null
    )

    /** 現在のステータス（および指定時は予約識別子）の一致時のみ原子的に [newStatus] へ遷移させる。 */
    fun updateStatusIfCurrent(
        videoId: String,
        expectedStatus: DownloadStatus,
        newStatus: DownloadStatus,
        progressPercent: Int = 0,
        errorMessage: String? = null,
        expectedReservationId: String? = null,
    ): Boolean

    /** 旧移行で空予約 ID (`reservation_id = ''`) の行のみを指定状態へ遷移させる。 */
    fun updateStatusIfLegacyEmptyReservation(
        videoId: String,
        expectedStatus: DownloadStatus,
        newStatus: DownloadStatus,
        progressPercent: Int = 0,
        errorMessage: String? = null,
    ): Boolean

    /**
     * ダウンロード完了時のパス・ファイル容量を更新
     */
    fun markCompleted(
        videoId: String,
        mediaPath: String,
        commentsPath: String,
        thumbnailPath: String?,
        mediaSize: Long,
        commentsSize: Long
    )

    /** 予約識別子と `DOWNLOADING` 状態が一致する場合のみ完了時のパス・ファイル容量を更新する。 */
    fun markCompletedIfCurrent(
        videoId: String,
        expectedReservationId: String,
        mediaPath: String,
        commentsPath: String,
        thumbnailPath: String?,
        mediaSize: Long,
        commentsSize: Long,
    ): Boolean

    /**
     * ダウンロード情報を削除 (実ファイルの削除はマネージャー側で行う)
     */
    fun deleteDownload(videoId: String)

    /** 予約識別子が一致する場合のみダウンロード情報を削除し、実削除行数を返す。 */
    fun deleteDownloadIfCurrent(videoId: String, expectedReservationId: String): Int

    /**
     * 保存済みダウンロードの合計消費容量 (バイト) を取得
     */
    fun getTotalDownloadSizeBytes(): Long

    /**
     * 保存済みローカルコメント JSON ファイルを読み込み、[CommentItem] のリストとして復元する
     *
     * @param commentsFilePath コメント JSON の絶対パス
     * @return 復元されたコメントリスト (vposMs 昇順ソート済み)
     */
    fun loadLocalComments(commentsFilePath: String?): List<CommentItem>

    /** コメント本文と実際の読込成否を返す。 */
    fun loadLocalCommentsResult(commentsFilePath: String?): LocalCommentsLoadResult =
        runCatching { loadLocalComments(commentsFilePath) }
            .fold({ LocalCommentsLoadResult(it, true) }, { LocalCommentsLoadResult(emptyList(), false) })
}

data class LocalCommentsLoadResult(val comments: List<CommentItem>, val available: Boolean)
