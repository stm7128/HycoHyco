package com.github.stm7128.hycohyco.data.local.db

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteOpenHelper
import androidx.core.database.sqlite.transaction
import com.github.stm7128.hycohyco.domain.model.LocalPlaylist
import com.github.stm7128.hycohyco.domain.model.PlaylistVideoItem
import com.github.stm7128.hycohyco.domain.model.SearchHistoryItem
import com.github.stm7128.hycohyco.domain.model.WatchHistoryContentType
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem

/**
 * 視聴履歴・プレイリスト・検索履歴を管理するローカル SQLite ヘルパー
 */
class HycoDatabaseHelper(
    context: Context,
    databaseName: String = DATABASE_NAME,
) : SQLiteOpenHelper(context, databaseName, null, DATABASE_VERSION) {

    companion object {
        const val DATABASE_NAME = "hycohyco_library.db"
        const val DATABASE_VERSION = 9

        // テーブル名
        const val TABLE_WATCH_HISTORY = HycoDatabaseMigrations.TABLE_WATCH_HISTORY
        const val TABLE_PLAYLISTS = HycoDatabaseMigrations.TABLE_PLAYLISTS
        const val TABLE_PLAYLIST_ITEMS = HycoDatabaseMigrations.TABLE_PLAYLIST_ITEMS
        const val TABLE_SEARCH_HISTORY = HycoDatabaseMigrations.TABLE_SEARCH_HISTORY
        const val TABLE_PLAYBACK_STATS_DAILY = HycoDatabaseMigrations.TABLE_PLAYBACK_STATS_DAILY
    }

    override fun onConfigure(db: SQLiteDatabase) {
        db.enableWriteAheadLogging()
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) = HycoDatabaseMigrations.onCreate(db)

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) =
        HycoDatabaseMigrations.onUpgrade(db, oldVersion, newVersion)

    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        throw SQLiteException(
            "データベースのダウングレードは未対応のため既存データを保護します (v$oldVersion -> v$newVersion)"
        )
    }

    // --- 視聴履歴 CRUD ---

    fun insertOrUpdateWatchProgress(item: WatchHistoryItem) {
        val values = ContentValues().apply {
            put("video_id", item.videoId)
            put("title", item.title)
            put("thumbnail_url", item.thumbnailUrl)
            put("duration_ms", item.durationMs)
            put("last_position_ms", item.lastPositionMs)
            put("last_watched_at", item.lastWatchedAt)
            put("owner_name", item.ownerName)
            put("view_counter", item.viewCounter)
            put("comment_counter", item.commentCounter)
            put("like_counter", item.likeCounter)
            put("mylist_counter", item.mylistCounter)
            put("content_type", item.contentType.name)
        }
        writableDatabase.transaction {
            WatchHistorySyncSchema.preserveLocalWatchHistoryMetadata(this, item, values)
            insertWithOnConflict(TABLE_WATCH_HISTORY, null, values, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    fun getLastPosition(videoId: String): Long {
        val cursor = readableDatabase.query(
            TABLE_WATCH_HISTORY,
            arrayOf("last_position_ms"),
            "video_id = ?",
            arrayOf(videoId),
            null, null, null
        )
        return cursor.use {
            if (it.moveToFirst()) it.getLong(0) else 0L
        }
    }

    fun getAllWatchHistory(): List<WatchHistoryItem> {
        val result = mutableListOf<WatchHistoryItem>()
        val cursor = readableDatabase.query(
            TABLE_WATCH_HISTORY, null, null, null, null, null, "last_watched_at DESC"
        )
        try {
            val vId = cursor.getColumnIndexOrThrow("video_id"); val tId = cursor.getColumnIndexOrThrow("title")
            val thId = cursor.getColumnIndexOrThrow("thumbnail_url"); val dId = cursor.getColumnIndexOrThrow("duration_ms")
            val pId = cursor.getColumnIndexOrThrow("last_position_ms"); val wId = cursor.getColumnIndexOrThrow("last_watched_at")
            val oId = cursor.getColumnIndexOrThrow("owner_name")
            val vc = cursor.getColumnIndex("view_counter"); val cc = cursor.getColumnIndex("comment_counter")
            val lc = cursor.getColumnIndex("like_counter"); val mc = cursor.getColumnIndex("mylist_counter")
            val ct = cursor.getColumnIndex("content_type")
            while (cursor.moveToNext()) {
                result.add(
                    WatchHistoryItem(
                        videoId = cursor.getString(vId), title = cursor.getString(tId), thumbnailUrl = cursor.getString(thId),
                        durationMs = cursor.getLong(dId), lastPositionMs = cursor.getLong(pId), lastWatchedAt = cursor.getLong(wId),
                        ownerName = cursor.getString(oId), viewCounter = if (vc >= 0) cursor.getInt(vc) else 0,
                        commentCounter = if (cc >= 0) cursor.getInt(cc) else 0, likeCounter = if (lc >= 0) cursor.getInt(lc) else 0,
                        mylistCounter = if (mc >= 0) cursor.getInt(mc) else 0,
                        contentType = if (ct >= 0) WatchHistoryContentType.fromName(cursor.getString(ct)) else WatchHistoryContentType.UNKNOWN
                    )
                )
            }
        } finally {
            cursor.close()
        }
        return result
    }

    fun deleteWatchHistory(videoId: String) { writableDatabase.delete(TABLE_WATCH_HISTORY, "video_id = ?", arrayOf(videoId)) }

    fun clearWatchHistory() { writableDatabase.delete(TABLE_WATCH_HISTORY, null, null) }

    // --- プレイリスト CRUD ---

    fun insertPlaylist(playlist: LocalPlaylist) {
        val values = ContentValues().apply {
            put("id", playlist.id)
            put("title", playlist.title)
            put("created_at", playlist.createdAt)
            put("updated_at", playlist.updatedAt)
        }
        writableDatabase.insertWithOnConflict(TABLE_PLAYLISTS, null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun getAllPlaylists(): List<LocalPlaylist> {
        val result = mutableListOf<LocalPlaylist>()
        val query = """
            SELECT p.id, p.title, p.created_at, p.updated_at, COUNT(pi.video_id) AS video_count
            FROM $TABLE_PLAYLISTS p
            LEFT JOIN $TABLE_PLAYLIST_ITEMS pi ON p.id = pi.playlist_id
            GROUP BY p.id
            ORDER BY p.updated_at DESC
        """.trimIndent()

        val cursor = readableDatabase.rawQuery(query, null)
        cursor.use {
            while (it.moveToNext()) {
                result.add(
                    LocalPlaylist(
                        id = it.getString(it.getColumnIndexOrThrow("id")),
                        title = it.getString(it.getColumnIndexOrThrow("title")),
                        videoCount = it.getInt(it.getColumnIndexOrThrow("video_count")),
                        createdAt = it.getLong(it.getColumnIndexOrThrow("created_at")),
                        updatedAt = it.getLong(it.getColumnIndexOrThrow("updated_at"))
                    )
                )
            }
        }
        return result
    }

    fun deletePlaylist(playlistId: String) {
        writableDatabase.transaction {
            delete(TABLE_PLAYLIST_ITEMS, "playlist_id = ?", arrayOf(playlistId))
            delete(TABLE_PLAYLISTS, "id = ?", arrayOf(playlistId))
        }
    }

    fun insertPlaylistItem(item: PlaylistVideoItem) {
        val values = ContentValues().apply {
            put("playlist_id", item.playlistId)
            put("video_id", item.videoId)
            put("title", item.title)
            put("thumbnail_url", item.thumbnailUrl)
            put("duration_ms", item.durationMs)
            put("order_index", item.orderIndex)
            put("added_at", item.addedAt)
            put("owner_name", item.ownerName)
            put("view_counter", item.viewCounter)
            put("comment_counter", item.commentCounter)
            put("like_counter", item.likeCounter)
            put("mylist_counter", item.mylistCounter)
        }
        writableDatabase.transaction {
            val rowId = insertWithOnConflict(TABLE_PLAYLIST_ITEMS, null, values, SQLiteDatabase.CONFLICT_REPLACE)
            if (rowId != -1L) {
                val updateValues = ContentValues().apply { put("updated_at", System.currentTimeMillis()) }
                update(TABLE_PLAYLISTS, updateValues, "id = ?", arrayOf(item.playlistId))
            }
        }
    }

    fun deletePlaylistItem(playlistId: String, videoId: String) { writableDatabase.delete(TABLE_PLAYLIST_ITEMS, "playlist_id = ? AND video_id = ?", arrayOf(playlistId, videoId)) }

    fun getPlaylistVideos(playlistId: String): List<PlaylistVideoItem> {
        val result = mutableListOf<PlaylistVideoItem>()
        val cursor = readableDatabase.query(
            TABLE_PLAYLIST_ITEMS, null, "playlist_id = ?", arrayOf(playlistId), null, null, "order_index ASC, added_at ASC"
        )
        cursor.use {
            while (it.moveToNext()) {
                val ownerIdx = it.getColumnIndex("owner_name")
                val viewIdx = it.getColumnIndex("view_counter")
                val commentIdx = it.getColumnIndex("comment_counter")
                val likeIdx = it.getColumnIndex("like_counter")
                val mylistIdx = it.getColumnIndex("mylist_counter")
                result.add(
                    PlaylistVideoItem(
                        playlistId = it.getString(it.getColumnIndexOrThrow("playlist_id")),
                        videoId = it.getString(it.getColumnIndexOrThrow("video_id")),
                        title = it.getString(it.getColumnIndexOrThrow("title")),
                        thumbnailUrl = it.getString(it.getColumnIndexOrThrow("thumbnail_url")),
                        durationMs = it.getLong(it.getColumnIndexOrThrow("duration_ms")),
                        orderIndex = it.getInt(it.getColumnIndexOrThrow("order_index")),
                        addedAt = it.getLong(it.getColumnIndexOrThrow("added_at")),
                        ownerName = if (ownerIdx >= 0) it.getString(ownerIdx) else "",
                        viewCounter = if (viewIdx >= 0) it.getInt(viewIdx) else 0,
                        commentCounter = if (commentIdx >= 0) it.getInt(commentIdx) else 0,
                        likeCounter = if (likeIdx >= 0) it.getInt(likeIdx) else 0,
                        mylistCounter = if (mylistIdx >= 0) it.getInt(mylistIdx) else 0
                    )
                )
            }
        }
        return result
    }

    // --- 検索履歴 CRUD ---

    fun insertOrUpdateSearch(keyword: String) {
        writableDatabase.transaction {
            val isPinned = getSearchPinned(keyword) ?: false
            val values = ContentValues().apply {
                put("keyword", keyword)
                put("is_pinned", if (isPinned) 1 else 0)
                put("searched_at", System.currentTimeMillis())
            }
            insertWithOnConflict(TABLE_SEARCH_HISTORY, null, values, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    fun togglePinSearch(keyword: String) {
        writableDatabase.transaction {
            val isPinned = getSearchPinned(keyword) ?: return@transaction
            updateSearchPinned(keyword, !isPinned)
        }
    }

    fun setSearchPinned(keyword: String, isPinned: Boolean) { writableDatabase.updateSearchPinned(keyword, isPinned) }

    private fun SQLiteDatabase.updateSearchPinned(keyword: String, isPinned: Boolean) {
        val values = ContentValues().apply { put("is_pinned", if (isPinned) 1 else 0) }
        update(TABLE_SEARCH_HISTORY, values, "keyword = ?", arrayOf(keyword))
    }

    private fun SQLiteDatabase.getSearchPinned(keyword: String): Boolean? {
        return query(TABLE_SEARCH_HISTORY, arrayOf("is_pinned"), "keyword = ?", arrayOf(keyword), null, null, null).use {
            if (it.moveToFirst()) it.getInt(0) == 1 else null
        }
    }

    fun getAllSearchHistory(): List<SearchHistoryItem> = querySearchHistory(limit = "30")

    fun getAllSearchHistoryForBackup(): List<SearchHistoryItem> = querySearchHistory(limit = null)

    private fun querySearchHistory(limit: String?): List<SearchHistoryItem> {
        val result = mutableListOf<SearchHistoryItem>()
        val cursor = readableDatabase.query(
            TABLE_SEARCH_HISTORY,
            null, null, null, null, null,
            "is_pinned DESC, searched_at DESC",
            limit
        )
        cursor.use {
            while (it.moveToNext()) {
                result.add(
                    SearchHistoryItem(
                        keyword = it.getString(it.getColumnIndexOrThrow("keyword")),
                        isPinned = it.getInt(it.getColumnIndexOrThrow("is_pinned")) == 1,
                        searchedAt = it.getLong(it.getColumnIndexOrThrow("searched_at"))
                    )
                )
            }
        }
        return result
    }

    fun deleteSearch(keyword: String) { writableDatabase.delete(TABLE_SEARCH_HISTORY, "keyword = ?", arrayOf(keyword)) }

    fun clearSearchHistory() { writableDatabase.delete(TABLE_SEARCH_HISTORY, "is_pinned = 0", null) }
}
