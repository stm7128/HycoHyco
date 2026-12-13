package com.github.stm7128.hycohyco.data.local.db

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.core.database.sqlite.transaction
import com.github.stm7128.hycohyco.domain.model.PlaylistVideoItem

/**
 * 既存の順序番号読取りと挿入・更新を単一の SQLite トランザクションで実行する。
 * 既に同一動画が存在する場合は既存の `order_index` と `added_at` を保持したままメタデータのみ更新する。
 */
internal fun HycoDatabaseHelper.appendOrUpdatePlaylistItem(
    playlistId: String,
    videoId: String,
    title: String,
    thumbnailUrl: String,
    durationMs: Long,
    ownerName: String = "",
    viewCounter: Int = 0,
    commentCounter: Int = 0,
    likeCounter: Int = 0,
    mylistCounter: Int = 0,
    addedAt: Long = System.currentTimeMillis(),
): PlaylistVideoItem = writableDatabase.transaction {
    val existingOrder = query(
        HycoDatabaseHelper.TABLE_PLAYLIST_ITEMS,
        arrayOf("order_index", "added_at"),
        "playlist_id = ? AND video_id = ?",
        arrayOf(playlistId, videoId),
        null,
        null,
        null,
    ).use { c ->
        if (c.moveToFirst()) c.getInt(0) to c.getLong(1) else null
    }

    val resolvedOrder = existingOrder?.first ?: query(
        HycoDatabaseHelper.TABLE_PLAYLIST_ITEMS,
        arrayOf("COALESCE(MAX(order_index), -1) + 1"),
        "playlist_id = ?",
        arrayOf(playlistId),
        null,
        null,
        null,
    ).use { c ->
        if (c.moveToFirst()) c.getInt(0) else 0
    }
    val resolvedAddedAt = existingOrder?.second ?: addedAt

    val values = ContentValues().apply {
        put("playlist_id", playlistId)
        put("video_id", videoId)
        put("title", title)
        put("thumbnail_url", thumbnailUrl)
        put("duration_ms", durationMs)
        put("order_index", resolvedOrder)
        put("added_at", resolvedAddedAt)
        put("owner_name", ownerName)
        put("view_counter", viewCounter)
        put("comment_counter", commentCounter)
        put("like_counter", likeCounter)
        put("mylist_counter", mylistCounter)
    }
    val rowId = insertWithOnConflict(
        HycoDatabaseHelper.TABLE_PLAYLIST_ITEMS,
        null,
        values,
        SQLiteDatabase.CONFLICT_REPLACE,
    )
    if (rowId != -1L) {
        val updateValues = ContentValues().apply { put("updated_at", System.currentTimeMillis()) }
        update(HycoDatabaseHelper.TABLE_PLAYLISTS, updateValues, "id = ?", arrayOf(playlistId))
    }

    PlaylistVideoItem(
        playlistId = playlistId,
        videoId = videoId,
        title = title,
        thumbnailUrl = thumbnailUrl,
        durationMs = durationMs,
        orderIndex = resolvedOrder,
        addedAt = resolvedAddedAt,
        ownerName = ownerName,
        viewCounter = viewCounter,
        commentCounter = commentCounter,
        likeCounter = likeCounter,
        mylistCounter = mylistCounter,
    )
}
