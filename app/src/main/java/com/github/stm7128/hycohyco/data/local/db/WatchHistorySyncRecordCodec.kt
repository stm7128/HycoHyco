package com.github.stm7128.hycohyco.data.local.db

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import com.github.stm7128.hycohyco.domain.model.ImportedWatchHistoryRecord
import com.github.stm7128.hycohyco.domain.model.WatchHistoryContentType

internal fun upsertImportedWatchHistoryRow(db: SQLiteDatabase, record: ImportedWatchHistoryRecord) {
    val values = ContentValues().apply {
        put("account_id", record.accountId)
        put("video_id", record.videoId)
        put("title", record.title)
        put("thumbnail_url", record.thumbnailUrl)
        put("duration_ms", record.durationMs)
        put("last_position_ms", record.lastPositionMs)
        put("has_playback_position", if (record.hasPlaybackPosition) 1 else 0)
        put("last_watched_at", record.lastWatchedAt)
        put("owner_name", record.ownerName)
        put("owner_id", record.ownerId)
        put("content_type", record.contentType.name)
        put("view_counter", record.viewCounter)
        put("comment_counter", record.commentCounter)
        put("like_counter", record.likeCounter)
        put("mylist_counter", record.mylistCounter)
        put("imported_at", record.importedAt)
    }
    db.insertWithOnConflict(
        WatchHistorySyncSchema.TABLE_IMPORTED_WATCH_HISTORY,
        null,
        values,
        SQLiteDatabase.CONFLICT_REPLACE,
    )
}

internal fun mergeImportedWatchHistoryRecord(
    existing: ImportedWatchHistoryRecord,
    candidate: ImportedWatchHistoryRecord,
): ImportedWatchHistoryRecord = candidate.copy(
    title = candidate.title.ifBlank { existing.title },
    thumbnailUrl = candidate.thumbnailUrl.ifBlank { existing.thumbnailUrl },
    durationMs = candidate.durationMs.takeIf { it > 0L } ?: existing.durationMs,
    lastPositionMs = if (candidate.hasPlaybackPosition && candidate.lastPositionMs > 0L) {
        candidate.lastPositionMs
    } else {
        existing.lastPositionMs
    },
    hasPlaybackPosition = candidate.hasPlaybackPosition || existing.hasPlaybackPosition,
    ownerName = candidate.ownerName.ifBlank { existing.ownerName },
    ownerId = candidate.ownerId.ifBlank { existing.ownerId },
    contentType = if (candidate.contentType != WatchHistoryContentType.UNKNOWN) candidate.contentType else existing.contentType,
    viewCounter = if (candidate.viewCounter > 0) candidate.viewCounter else existing.viewCounter,
    commentCounter = if (candidate.commentCounter > 0) candidate.commentCounter else existing.commentCounter,
    likeCounter = if (candidate.likeCounter > 0) candidate.likeCounter else existing.likeCounter,
    mylistCounter = if (candidate.mylistCounter > 0) candidate.mylistCounter else existing.mylistCounter,
)

internal fun isSameImportedWatchHistoryContent(
    a: ImportedWatchHistoryRecord,
    b: ImportedWatchHistoryRecord,
): Boolean = a.lastWatchedAt == b.lastWatchedAt &&
    a.lastPositionMs == b.lastPositionMs &&
    a.hasPlaybackPosition == b.hasPlaybackPosition &&
    a.title == b.title &&
    a.thumbnailUrl == b.thumbnailUrl &&
    a.durationMs == b.durationMs &&
    a.ownerName == b.ownerName &&
    a.ownerId == b.ownerId &&
    a.contentType == b.contentType &&
    a.viewCounter == b.viewCounter &&
    a.commentCounter == b.commentCounter &&
    a.likeCounter == b.likeCounter &&
    a.mylistCounter == b.mylistCounter
