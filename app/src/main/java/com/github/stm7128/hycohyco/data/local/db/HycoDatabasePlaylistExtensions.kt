package com.github.stm7128.hycohyco.data.local.db

import android.content.ContentValues
import androidx.core.database.sqlite.transaction
import com.github.stm7128.hycohyco.data.local.db.HycoDatabaseHelper.Companion.TABLE_PLAYLIST_ITEMS
import com.github.stm7128.hycohyco.data.local.db.HycoDatabaseHelper.Companion.TABLE_PLAYLISTS

internal fun HycoDatabaseHelper.renamePlaylist(playlistId: String, newTitle: String) {
    val title = newTitle.trim()
    if (title.isEmpty()) return
    writableDatabase.transaction {
        val changes = ContentValues().apply {
            put("title", title)
            put("updated_at", System.currentTimeMillis())
        }
        check(update(TABLE_PLAYLISTS, changes, "id = ?", arrayOf(playlistId)) == 1) {
            "プレイリストが見つかりません"
        }
    }
}

internal fun HycoDatabaseHelper.reorderPlaylistItems(playlistId: String, orderedVideoIds: List<String>) {
    writableDatabase.transaction {
        val remainingIds = linkedSetOf<String>()
        query(
            TABLE_PLAYLIST_ITEMS, arrayOf("video_id"), "playlist_id = ?", arrayOf(playlistId),
            null, null, "order_index ASC, added_at ASC"
        ).use { cursor -> while (cursor.moveToNext()) remainingIds.add(cursor.getString(0)) }

        // 編集開始後に追加した動画を末尾に残し、既に削除された動画は除く。
        val orderedIds = orderedVideoIds.filter { remainingIds.remove(it) } + remainingIds
        val changes = ContentValues()
        orderedIds.forEachIndexed { index, videoId ->
            changes.put("order_index", index)
            update(TABLE_PLAYLIST_ITEMS, changes, "playlist_id = ? AND video_id = ?", arrayOf(playlistId, videoId))
        }
        changes.clear()
        changes.put("updated_at", System.currentTimeMillis())
        check(update(TABLE_PLAYLISTS, changes, "id = ?", arrayOf(playlistId)) == 1) {
            "プレイリストが見つかりません"
        }
    }
}
