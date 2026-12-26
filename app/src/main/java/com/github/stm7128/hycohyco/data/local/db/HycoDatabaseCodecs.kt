package com.github.stm7128.hycohyco.data.local.db

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.github.stm7128.hycohyco.domain.model.PlaylistVideoItem
import com.github.stm7128.hycohyco.domain.model.WatchHistoryContentType
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem

/**
 * 指定テーブルに存在しないカラムのみ `ALTER TABLE ... ADD COLUMN` で追加する（API 26 互換）。
 */
internal fun addMissingColumns(db: SQLiteDatabase, table: String, vararg definitions: String) {
    val existing = db.rawQuery("PRAGMA table_info($table)", null).use { cursor ->
        val nameIdx = cursor.getColumnIndexOrThrow("name")
        buildSet {
            while (cursor.moveToNext()) add(cursor.getString(nameIdx))
        }
    }
    definitions.forEach { definition ->
        val columnName = definition.substringBefore(' ')
        if (existing.none { it.equals(columnName, ignoreCase = true) }) {
            db.execSQL("ALTER TABLE $table ADD COLUMN $definition")
        }
    }
}

/** [WatchHistoryItem] を `watch_history` テーブル向け [ContentValues] へ変換する。 */
internal fun WatchHistoryItem.toContentValues(target: ContentValues = ContentValues()): ContentValues {
    target.clear()
    target.put("video_id", videoId)
    target.put("title", title)
    target.put("thumbnail_url", thumbnailUrl)
    target.put("duration_ms", durationMs)
    target.put("last_position_ms", lastPositionMs)
    target.put("last_watched_at", lastWatchedAt)
    target.put("owner_name", ownerName)
    target.put("view_counter", viewCounter)
    target.put("comment_counter", commentCounter)
    target.put("like_counter", likeCounter)
    target.put("mylist_counter", mylistCounter)
    target.put("content_type", contentType.name)
    return target
}

/** `watch_history` カーソル列位置をキャッシュし、[WatchHistoryItem] へ変換する。 */
internal class WatchHistoryCursorColumns(cursor: Cursor) {
    private val videoIdIdx = cursor.getColumnIndexOrThrow("video_id")
    private val titleIdx = cursor.getColumnIndexOrThrow("title")
    private val thumbnailIdx = cursor.getColumnIndexOrThrow("thumbnail_url")
    private val durationIdx = cursor.getColumnIndexOrThrow("duration_ms")
    private val positionIdx = cursor.getColumnIndexOrThrow("last_position_ms")
    private val watchedAtIdx = cursor.getColumnIndexOrThrow("last_watched_at")
    private val ownerNameIdx = cursor.getColumnIndexOrThrow("owner_name")
    private val viewIdx = cursor.getColumnIndex("view_counter")
    private val commentIdx = cursor.getColumnIndex("comment_counter")
    private val likeIdx = cursor.getColumnIndex("like_counter")
    private val mylistIdx = cursor.getColumnIndex("mylist_counter")
    private val contentTypeIdx = cursor.getColumnIndex("content_type")

    fun read(cursor: Cursor): WatchHistoryItem = WatchHistoryItem(
        videoId = cursor.getString(videoIdIdx),
        title = cursor.getString(titleIdx),
        thumbnailUrl = cursor.getString(thumbnailIdx),
        durationMs = cursor.getLong(durationIdx),
        lastPositionMs = cursor.getLong(positionIdx),
        lastWatchedAt = cursor.getLong(watchedAtIdx),
        ownerName = cursor.getString(ownerNameIdx),
        viewCounter = if (viewIdx >= 0) cursor.getInt(viewIdx) else 0,
        commentCounter = if (commentIdx >= 0) cursor.getInt(commentIdx) else 0,
        likeCounter = if (likeIdx >= 0) cursor.getInt(likeIdx) else 0,
        mylistCounter = if (mylistIdx >= 0) cursor.getInt(mylistIdx) else 0,
        contentType = if (contentTypeIdx >= 0) {
            WatchHistoryContentType.fromName(cursor.getString(contentTypeIdx))
        } else {
            WatchHistoryContentType.UNKNOWN
        },
    )
}

/** [PlaylistVideoItem] を `playlist_items` テーブル向け [ContentValues] へ変換する。 */
internal fun PlaylistVideoItem.toContentValues(target: ContentValues = ContentValues()): ContentValues {
    target.clear()
    target.put("playlist_id", playlistId)
    target.put("video_id", videoId)
    target.put("title", title)
    target.put("thumbnail_url", thumbnailUrl)
    target.put("duration_ms", durationMs)
    target.put("order_index", orderIndex)
    target.put("added_at", addedAt)
    target.put("owner_name", ownerName)
    target.put("view_counter", viewCounter)
    target.put("comment_counter", commentCounter)
    target.put("like_counter", likeCounter)
    target.put("mylist_counter", mylistCounter)
    return target
}

/** `playlist_items` カーソル列位置をキャッシュし、[PlaylistVideoItem] へ変換する。 */
internal class PlaylistItemCursorColumns(cursor: Cursor) {
    private val playlistIdIdx = cursor.getColumnIndexOrThrow("playlist_id")
    private val videoIdIdx = cursor.getColumnIndexOrThrow("video_id")
    private val titleIdx = cursor.getColumnIndexOrThrow("title")
    private val thumbnailIdx = cursor.getColumnIndexOrThrow("thumbnail_url")
    private val durationIdx = cursor.getColumnIndexOrThrow("duration_ms")
    private val orderIdx = cursor.getColumnIndexOrThrow("order_index")
    private val addedAtIdx = cursor.getColumnIndexOrThrow("added_at")
    private val ownerNameIdx = cursor.getColumnIndex("owner_name")
    private val viewIdx = cursor.getColumnIndex("view_counter")
    private val commentIdx = cursor.getColumnIndex("comment_counter")
    private val likeIdx = cursor.getColumnIndex("like_counter")
    private val mylistIdx = cursor.getColumnIndex("mylist_counter")

    fun read(cursor: Cursor): PlaylistVideoItem = PlaylistVideoItem(
        playlistId = cursor.getString(playlistIdIdx),
        videoId = cursor.getString(videoIdIdx),
        title = cursor.getString(titleIdx),
        thumbnailUrl = cursor.getString(thumbnailIdx),
        durationMs = cursor.getLong(durationIdx),
        orderIndex = cursor.getInt(orderIdx),
        addedAt = cursor.getLong(addedAtIdx),
        ownerName = if (ownerNameIdx >= 0) cursor.getString(ownerNameIdx) else "",
        viewCounter = if (viewIdx >= 0) cursor.getInt(viewIdx) else 0,
        commentCounter = if (commentIdx >= 0) cursor.getInt(commentIdx) else 0,
        likeCounter = if (likeIdx >= 0) cursor.getInt(likeIdx) else 0,
        mylistCounter = if (mylistIdx >= 0) cursor.getInt(mylistIdx) else 0,
    )
}
