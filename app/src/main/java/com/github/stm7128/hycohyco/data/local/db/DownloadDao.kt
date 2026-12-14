package com.github.stm7128.hycohyco.data.local.db

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.core.database.sqlite.transaction
import com.github.stm7128.hycohyco.domain.model.DownloadEnqueueResult
import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.onStart

/**
 * オフラインダウンロードテーブル (downloaded_videos) の SQLite DAO
 */
class DownloadDao(private val dbHelper: HycoDatabaseHelper) {

    private val changeNotifier = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    fun observeChanges(): Flow<Unit> = changeNotifier.onStart { emit(Unit) }

    private fun notifyChanged() {
        changeNotifier.tryEmit(Unit)
    }

    fun reserve(item: DownloadedVideoItem): DownloadEnqueueResult {
        val values = buildReserveDownloadValues(item)
        val result = try {
            dbHelper.writableDatabase.transaction {
                val status = readDownload(item.videoId)?.status
                if (status != null && status != DownloadStatus.FAILED) {
                    DownloadEnqueueResult.AlreadyRegistered
                } else if (insertWithOnConflict(TABLE_NAME, null, values, SQLiteDatabase.CONFLICT_REPLACE) != -1L) {
                    DownloadEnqueueResult.Enqueued
                } else {
                    DownloadEnqueueResult.Failed("DB への保存予約に失敗しました")
                }
            }
        } catch (error: RuntimeException) {
            DownloadEnqueueResult.Failed(error.localizedMessage ?: "DB への保存予約に失敗しました")
        }
        if (!result.isEnqueued) return result
        notifyChanged()
        return result
    }

    fun updateProgress(videoId: String, progressPercent: Int) {
        val values = ContentValues().apply {
            put(COL_PROGRESS_PERCENT, progressPercent)
            put(COL_STATUS, DownloadStatus.DOWNLOADING.name)
        }
        dbHelper.writableDatabase.update(TABLE_NAME, values, "$COL_VIDEO_ID = ?", arrayOf(videoId))
        notifyChanged()
    }

    /** 予約識別子と `DOWNLOADING` 状態が一致するときだけ進捗パーセントを更新する。 */
    fun updateProgressIfCurrent(
        videoId: String,
        expectedReservationId: String,
        progressPercent: Int,
    ): Boolean {
        if (expectedReservationId.isBlank()) return false
        val values = ContentValues().apply {
            put(COL_PROGRESS_PERCENT, progressPercent)
            put(COL_STATUS, DownloadStatus.DOWNLOADING.name)
        }
        val updatedRows = dbHelper.writableDatabase.update(
            TABLE_NAME,
            values,
            "$COL_VIDEO_ID = ? AND $COL_RESERVATION_ID = ? AND $COL_STATUS = ?",
            arrayOf(videoId, expectedReservationId, DownloadStatus.DOWNLOADING.name),
        )
        if (updatedRows > 0) notifyChanged()
        return updatedRows > 0
    }

    fun updateStatus(
        videoId: String,
        status: DownloadStatus,
        progressPercent: Int = 0,
        errorMessage: String? = null
    ) {
        val values = ContentValues().apply {
            put(COL_STATUS, status.name)
            put(COL_PROGRESS_PERCENT, progressPercent)
            put(COL_ERROR_MESSAGE, errorMessage)
        }
        dbHelper.writableDatabase.update(TABLE_NAME, values, "$COL_VIDEO_ID = ?", arrayOf(videoId))
        notifyChanged()
    }

    /** 現在のステータス（および指定時は空でない予約識別子）が一致するときだけ原子的に [newStatus] へ更新する。 */
    fun updateStatusIfCurrent(
        videoId: String,
        expectedStatus: DownloadStatus,
        newStatus: DownloadStatus,
        progressPercent: Int = 0,
        errorMessage: String? = null,
        expectedReservationId: String? = null,
    ): Boolean {
        if (expectedReservationId != null && expectedReservationId.isBlank()) return false
        val values = ContentValues().apply {
            put(COL_STATUS, newStatus.name)
            put(COL_PROGRESS_PERCENT, progressPercent)
            put(COL_ERROR_MESSAGE, errorMessage)
        }
        val whereClause = if (expectedReservationId != null) {
            "$COL_VIDEO_ID = ? AND $COL_STATUS = ? AND $COL_RESERVATION_ID = ?"
        } else {
            "$COL_VIDEO_ID = ? AND $COL_STATUS = ?"
        }
        val whereArgs = if (expectedReservationId != null) {
            arrayOf(videoId, expectedStatus.name, expectedReservationId)
        } else {
            arrayOf(videoId, expectedStatus.name)
        }
        val updatedRows = dbHelper.writableDatabase.update(TABLE_NAME, values, whereClause, whereArgs)
        if (updatedRows > 0) notifyChanged()
        return updatedRows > 0
    }

    /** 旧移行で `reservation_id = ''` のまま残った行のみを指定状態へ遷移させる。 */
    fun updateStatusIfLegacyEmptyReservation(
        videoId: String,
        expectedStatus: DownloadStatus,
        newStatus: DownloadStatus,
        progressPercent: Int = 0,
        errorMessage: String? = null,
    ): Boolean {
        val values = ContentValues().apply {
            put(COL_STATUS, newStatus.name)
            put(COL_PROGRESS_PERCENT, progressPercent)
            put(COL_ERROR_MESSAGE, errorMessage)
        }
        val updatedRows = dbHelper.writableDatabase.update(
            TABLE_NAME,
            values,
            "$COL_VIDEO_ID = ? AND $COL_STATUS = ? AND $COL_RESERVATION_ID = ''",
            arrayOf(videoId, expectedStatus.name),
        )
        if (updatedRows > 0) notifyChanged()
        return updatedRows > 0
    }

    /** 旧仕様移行で空文字のまま残った `QUEUED` 行へ新規予約識別子を一度だけ採番する。 */
    fun assignReservationIdIfEmpty(videoId: String, newReservationId: String): Boolean {
        if (newReservationId.isBlank()) return false
        val values = ContentValues().apply {
            put(COL_RESERVATION_ID, newReservationId)
        }
        val updatedRows = dbHelper.writableDatabase.update(
            TABLE_NAME,
            values,
            "$COL_VIDEO_ID = ? AND $COL_RESERVATION_ID = '' AND $COL_STATUS = ?",
            arrayOf(videoId, DownloadStatus.QUEUED.name),
        )
        if (updatedRows > 0) notifyChanged()
        return updatedRows > 0
    }

    fun markCompleted(
        videoId: String,
        mediaPath: String,
        commentsPath: String,
        thumbnailPath: String?,
        mediaSize: Long,
        commentsSize: Long
    ) {
        val values = buildCompletedValues(mediaPath, commentsPath, thumbnailPath, mediaSize, commentsSize)
        dbHelper.writableDatabase.update(TABLE_NAME, values, "$COL_VIDEO_ID = ?", arrayOf(videoId))
        notifyChanged()
    }

    /** 予約識別子と `DOWNLOADING` 状態が一致するときだけ完了状態とパス・容量を記録する。 */
    fun markCompletedIfCurrent(
        videoId: String,
        expectedReservationId: String,
        mediaPath: String,
        commentsPath: String,
        thumbnailPath: String?,
        mediaSize: Long,
        commentsSize: Long,
    ): Boolean {
        if (expectedReservationId.isBlank()) return false
        val values = buildCompletedValues(mediaPath, commentsPath, thumbnailPath, mediaSize, commentsSize)
        val updatedRows = dbHelper.writableDatabase.update(
            TABLE_NAME,
            values,
            "$COL_VIDEO_ID = ? AND $COL_RESERVATION_ID = ? AND $COL_STATUS = ?",
            arrayOf(videoId, expectedReservationId, DownloadStatus.DOWNLOADING.name),
        )
        if (updatedRows > 0) notifyChanged()
        return updatedRows > 0
    }

    private fun buildCompletedValues(
        mediaPath: String,
        commentsPath: String,
        thumbnailPath: String?,
        mediaSize: Long,
        commentsSize: Long,
    ): ContentValues = ContentValues().apply {
        put(COL_STATUS, DownloadStatus.COMPLETED.name)
        put(COL_PROGRESS_PERCENT, 100)
        put(COL_MEDIA_FILE_PATH, mediaPath)
        put(COL_COMMENTS_FILE_PATH, commentsPath)
        put(COL_THUMBNAIL_FILE_PATH, thumbnailPath)
        put(COL_MEDIA_SIZE_BYTES, mediaSize)
        put(COL_COMMENTS_SIZE_BYTES, commentsSize)
        put(COL_COMPLETED_AT, System.currentTimeMillis())
        put(COL_ERROR_MESSAGE, null as String?)
    }

    fun getDownload(videoId: String): DownloadedVideoItem? =
        dbHelper.readableDatabase.readDownload(videoId)

    private fun SQLiteDatabase.readDownload(videoId: String): DownloadedVideoItem? {
        val cursor = query(
            TABLE_NAME, null, "$COL_VIDEO_ID = ?", arrayOf(videoId), null, null, null
        )
        return cursor.use {
            if (it.moveToFirst()) it.toDownloadedVideoItem() else null
        }
    }

    fun getAllDownloads(): List<DownloadedVideoItem> {
        val list = mutableListOf<DownloadedVideoItem>()
        val cursor = dbHelper.readableDatabase.query(
            TABLE_NAME, null, null, null, null, null, "$COL_CREATED_AT DESC"
        )
        cursor.use {
            while (it.moveToNext()) {
                list.add(it.toDownloadedVideoItem())
            }
        }
        return list
    }

    fun delete(videoId: String) {
        dbHelper.writableDatabase.delete(TABLE_NAME, "$COL_VIDEO_ID = ?", arrayOf(videoId))
        notifyChanged()
    }

    /** 予約識別子が一致する場合のみ DB レコードを削除し、削除件数を返す。 */
    fun deleteIfCurrent(videoId: String, expectedReservationId: String): Int {
        val deletedRows = dbHelper.writableDatabase.delete(
            TABLE_NAME,
            "$COL_VIDEO_ID = ? AND $COL_RESERVATION_ID = ?",
            arrayOf(videoId, expectedReservationId),
        )
        if (deletedRows > 0) notifyChanged()
        return deletedRows
    }

    fun getTotalSizeBytes(): Long {
        val cursor = dbHelper.readableDatabase.rawQuery(
            "SELECT SUM($COL_MEDIA_SIZE_BYTES + $COL_COMMENTS_SIZE_BYTES) FROM $TABLE_NAME WHERE $COL_STATUS = ?",
            arrayOf(DownloadStatus.COMPLETED.name)
        )
        return cursor.use {
            if (it.moveToFirst()) it.getLong(0) else 0L
        }
    }

    companion object {
        const val TABLE_NAME = "downloaded_videos"
        const val COL_VIDEO_ID = "video_id"
        const val COL_TITLE = "title"
        const val COL_DURATION_MS = "duration_ms"
        const val COL_OWNER_NAME = "owner_name"
        const val COL_THUMBNAIL_URL = "thumbnail_url"
        const val COL_DOWNLOAD_TYPE = "download_type"
        const val COL_STATUS = "status"
        const val COL_PROGRESS_PERCENT = "progress_percent"
        const val COL_MEDIA_FILE_PATH = "media_file_path"
        const val COL_COMMENTS_FILE_PATH = "comments_file_path"
        const val COL_THUMBNAIL_FILE_PATH = "thumbnail_file_path"
        const val COL_MEDIA_SIZE_BYTES = "media_size_bytes"
        const val COL_COMMENTS_SIZE_BYTES = "comments_size_bytes"
        const val COL_CREATED_AT = "created_at"
        const val COL_COMPLETED_AT = "completed_at"
        const val COL_ERROR_MESSAGE = "error_message"
        const val COL_ACCOUNT_KEY = "owner_account_key"
        const val COL_RESERVATION_ID = "reservation_id"

        fun createTable(db: SQLiteDatabase) = createDownloadTable(db)
    }
}
