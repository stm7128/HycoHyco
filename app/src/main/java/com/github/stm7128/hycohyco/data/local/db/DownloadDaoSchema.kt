package com.github.stm7128.hycohyco.data.local.db

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.DownloadType
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem

/** `downloaded_videos` テーブル作成 SQL を実行する。 */
internal fun createDownloadTable(db: SQLiteDatabase) {
    val sql = """
        CREATE TABLE IF NOT EXISTS ${DownloadDao.TABLE_NAME} (
            ${DownloadDao.COL_VIDEO_ID} TEXT PRIMARY KEY,
            ${DownloadDao.COL_TITLE} TEXT NOT NULL,
            ${DownloadDao.COL_DURATION_MS} INTEGER NOT NULL,
            ${DownloadDao.COL_OWNER_NAME} TEXT NOT NULL DEFAULT '',
            ${DownloadDao.COL_THUMBNAIL_URL} TEXT NOT NULL DEFAULT '',
            ${DownloadDao.COL_DOWNLOAD_TYPE} TEXT NOT NULL,
            ${DownloadDao.COL_STATUS} TEXT NOT NULL,
            ${DownloadDao.COL_PROGRESS_PERCENT} INTEGER NOT NULL DEFAULT 0,
            ${DownloadDao.COL_MEDIA_FILE_PATH} TEXT,
            ${DownloadDao.COL_COMMENTS_FILE_PATH} TEXT,
            ${DownloadDao.COL_THUMBNAIL_FILE_PATH} TEXT,
            ${DownloadDao.COL_MEDIA_SIZE_BYTES} INTEGER NOT NULL DEFAULT 0,
            ${DownloadDao.COL_COMMENTS_SIZE_BYTES} INTEGER NOT NULL DEFAULT 0,
            ${DownloadDao.COL_CREATED_AT} INTEGER NOT NULL,
            ${DownloadDao.COL_COMPLETED_AT} INTEGER,
            ${DownloadDao.COL_ERROR_MESSAGE} TEXT,
            ${DownloadDao.COL_ACCOUNT_KEY} TEXT NOT NULL DEFAULT '${DownloadedVideoItem.ACCOUNT_KEY_UNKNOWN}',
            ${DownloadDao.COL_RESERVATION_ID} TEXT NOT NULL DEFAULT ''
        )
    """.trimIndent()
    db.execSQL(sql)
}

/** [DownloadedVideoItem] を予約登録用の [ContentValues] へ変換する。 */
internal fun buildReserveDownloadValues(item: DownloadedVideoItem): ContentValues = ContentValues().apply {
    put(DownloadDao.COL_VIDEO_ID, item.videoId)
    put(DownloadDao.COL_TITLE, item.title)
    put(DownloadDao.COL_DURATION_MS, item.durationMs)
    put(DownloadDao.COL_OWNER_NAME, item.ownerName)
    put(DownloadDao.COL_THUMBNAIL_URL, item.thumbnailUrl)
    put(DownloadDao.COL_DOWNLOAD_TYPE, item.downloadType.name)
    put(DownloadDao.COL_STATUS, item.status.name)
    put(DownloadDao.COL_PROGRESS_PERCENT, item.progressPercent)
    put(DownloadDao.COL_MEDIA_FILE_PATH, item.mediaFilePath)
    put(DownloadDao.COL_COMMENTS_FILE_PATH, item.commentsFilePath)
    put(DownloadDao.COL_THUMBNAIL_FILE_PATH, item.thumbnailFilePath)
    put(DownloadDao.COL_MEDIA_SIZE_BYTES, item.mediaSizeBytes)
    put(DownloadDao.COL_COMMENTS_SIZE_BYTES, item.commentsSizeBytes)
    put(DownloadDao.COL_CREATED_AT, item.createdAt)
    put(DownloadDao.COL_COMPLETED_AT, item.completedAt)
    put(DownloadDao.COL_ERROR_MESSAGE, item.errorMessage)
    put(DownloadDao.COL_ACCOUNT_KEY, item.ownerAccountKey)
    put(DownloadDao.COL_RESERVATION_ID, item.reservationId)
}

/** SQLite [Cursor] の現在行を [DownloadedVideoItem] へ変換する。 */
internal fun Cursor.toDownloadedVideoItem(): DownloadedVideoItem {
    val accountKeyIdx = getColumnIndex(DownloadDao.COL_ACCOUNT_KEY)
    val reservationIdIdx = getColumnIndex(DownloadDao.COL_RESERVATION_ID)
    return DownloadedVideoItem(
        videoId = getString(getColumnIndexOrThrow(DownloadDao.COL_VIDEO_ID)),
        title = getString(getColumnIndexOrThrow(DownloadDao.COL_TITLE)),
        durationMs = getLong(getColumnIndexOrThrow(DownloadDao.COL_DURATION_MS)),
        ownerName = getString(getColumnIndexOrThrow(DownloadDao.COL_OWNER_NAME)),
        thumbnailUrl = getString(getColumnIndexOrThrow(DownloadDao.COL_THUMBNAIL_URL)),
        downloadType = DownloadType.fromName(getString(getColumnIndexOrThrow(DownloadDao.COL_DOWNLOAD_TYPE))),
        status = DownloadStatus.fromName(getString(getColumnIndexOrThrow(DownloadDao.COL_STATUS))),
        progressPercent = getInt(getColumnIndexOrThrow(DownloadDao.COL_PROGRESS_PERCENT)),
        mediaFilePath = getString(getColumnIndexOrThrow(DownloadDao.COL_MEDIA_FILE_PATH)),
        commentsFilePath = getString(getColumnIndexOrThrow(DownloadDao.COL_COMMENTS_FILE_PATH)),
        thumbnailFilePath = getString(getColumnIndexOrThrow(DownloadDao.COL_THUMBNAIL_FILE_PATH)),
        mediaSizeBytes = getLong(getColumnIndexOrThrow(DownloadDao.COL_MEDIA_SIZE_BYTES)),
        commentsSizeBytes = getLong(getColumnIndexOrThrow(DownloadDao.COL_COMMENTS_SIZE_BYTES)),
        createdAt = getLong(getColumnIndexOrThrow(DownloadDao.COL_CREATED_AT)),
        completedAt = if (isNull(getColumnIndexOrThrow(DownloadDao.COL_COMPLETED_AT))) {
            null
        } else {
            getLong(getColumnIndexOrThrow(DownloadDao.COL_COMPLETED_AT))
        },
        errorMessage = getString(getColumnIndexOrThrow(DownloadDao.COL_ERROR_MESSAGE)),
        ownerAccountKey = if (accountKeyIdx >= 0 && !isNull(accountKeyIdx)) {
            getString(accountKeyIdx).ifBlank { DownloadedVideoItem.ACCOUNT_KEY_UNKNOWN }
        } else {
            DownloadedVideoItem.ACCOUNT_KEY_UNKNOWN
        },
        reservationId = if (reservationIdIdx >= 0 && !isNull(reservationIdIdx)) getString(reservationIdIdx) else "",
    )
}
