package com.github.stm7128.hycohyco.data.local.db

import android.content.ContentValues
import androidx.core.database.sqlite.transaction

internal const val SQLITE_BIND_CHUNK_SIZE = 500

/**
 * 端末視聴履歴を指定 ID 集合でチャンク分割しつつ単一トランザクションで一括削除する。
 */
fun HycoDatabaseHelper.deleteWatchHistories(videoIds: Collection<String>): Int {
    val distinctIds = videoIds.filter { it.isNotBlank() }.distinct()
    if (distinctIds.isEmpty()) return 0
    var deletedTotal = 0
    writableDatabase.transaction {
        distinctIds.chunked(SQLITE_BIND_CHUNK_SIZE).forEach { chunk ->
            val placeholders = chunk.joinToString(",") { "?" }
            deletedTotal += delete(
                HycoDatabaseHelper.TABLE_WATCH_HISTORY,
                "video_id IN ($placeholders)",
                chunk.toTypedArray(),
            )
        }
    }
    return deletedTotal
}

/**
 * ローカルプレイリストを子テーブル（`playlist_items`）→親テーブル（`playlists`）順で一括削除する。
 */
fun HycoDatabaseHelper.deletePlaylists(playlistIds: Collection<String>): Int {
    val distinctIds = playlistIds.filter { it.isNotBlank() }.distinct()
    if (distinctIds.isEmpty()) return 0
    var deletedPlaylists = 0
    writableDatabase.transaction {
        distinctIds.chunked(SQLITE_BIND_CHUNK_SIZE).forEach { chunk ->
            val placeholders = chunk.joinToString(",") { "?" }
            val args = chunk.toTypedArray()
            delete(HycoDatabaseHelper.TABLE_PLAYLIST_ITEMS, "playlist_id IN ($placeholders)", args)
            deletedPlaylists += delete(HycoDatabaseHelper.TABLE_PLAYLISTS, "id IN ($placeholders)", args)
        }
    }
    return deletedPlaylists
}

/**
 * 指定プレイリスト内の動画を単一トランザクションで一括削除し、
 * 残存項目の `order_index` を 0 始まり連番へ正規化して `playlists.updated_at` を更新する。
 */
fun HycoDatabaseHelper.deletePlaylistItemsAndNormalize(
    playlistId: String,
    videoIds: Collection<String>,
): Int {
    if (playlistId.isBlank()) return 0
    val distinctIds = videoIds.filter { it.isNotBlank() }.distinct()
    if (distinctIds.isEmpty()) return 0
    var deletedTotal = 0
    writableDatabase.transaction {
        distinctIds.chunked(SQLITE_BIND_CHUNK_SIZE).forEach { chunk ->
            val placeholders = chunk.joinToString(",") { "?" }
            val args = arrayOf(playlistId, *chunk.toTypedArray())
            deletedTotal += delete(
                HycoDatabaseHelper.TABLE_PLAYLIST_ITEMS,
                "playlist_id = ? AND video_id IN ($placeholders)",
                args,
            )
        }
        if (deletedTotal > 0) {
            val remainingIds = mutableListOf<String>()
            query(
                HycoDatabaseHelper.TABLE_PLAYLIST_ITEMS,
                arrayOf("video_id"),
                "playlist_id = ?",
                arrayOf(playlistId),
                null,
                null,
                "order_index ASC, added_at ASC",
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    remainingIds.add(cursor.getString(0))
                }
            }
            remainingIds.forEachIndexed { index, id ->
                val cv = ContentValues().apply { put("order_index", index) }
                update(
                    HycoDatabaseHelper.TABLE_PLAYLIST_ITEMS,
                    cv,
                    "playlist_id = ? AND video_id = ?",
                    arrayOf(playlistId, id),
                )
            }
            val parentCv = ContentValues().apply { put("updated_at", System.currentTimeMillis()) }
            update(HycoDatabaseHelper.TABLE_PLAYLISTS, parentCv, "id = ?", arrayOf(playlistId))
        }
    }
    return deletedTotal
}
