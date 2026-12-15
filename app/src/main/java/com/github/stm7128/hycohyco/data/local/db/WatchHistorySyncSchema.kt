package com.github.stm7128.hycohyco.data.local.db

import android.database.sqlite.SQLiteDatabase
import com.github.stm7128.hycohyco.domain.model.ImportedWatchHistoryRecord
import com.github.stm7128.hycohyco.domain.model.WatchHistoryContentType
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem

/**
 * クラウド視聴履歴の端末取り込み・同期状態・削除記録用テーブル定義および v7→v8 移行処理。
 */
object WatchHistorySyncSchema {

    const val TABLE_IMPORTED_WATCH_HISTORY = "imported_watch_history"
    const val TABLE_WATCH_HISTORY_SYNC_STATE = "watch_history_sync_state"
    const val TABLE_WATCH_HISTORY_TOMBSTONES = "watch_history_tombstones"
    const val INDEX_IMPORTED_ACCOUNT_WATCHED = "idx_imported_watch_history_account_watched"

    fun createTables(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS $TABLE_IMPORTED_WATCH_HISTORY (" +
                "account_id INTEGER NOT NULL, " +
                "video_id TEXT NOT NULL, " +
                "title TEXT NOT NULL, " +
                "thumbnail_url TEXT NOT NULL, " +
                "duration_ms INTEGER NOT NULL, " +
                "last_position_ms INTEGER NOT NULL DEFAULT 0, " +
                "has_playback_position INTEGER NOT NULL DEFAULT 0, " +
                "last_watched_at INTEGER NOT NULL, " +
                "owner_name TEXT NOT NULL DEFAULT '', " +
                "owner_id TEXT NOT NULL DEFAULT '', " +
                "content_type TEXT NOT NULL DEFAULT 'UNKNOWN', " +
                "view_counter INTEGER NOT NULL DEFAULT 0, " +
                "comment_counter INTEGER NOT NULL DEFAULT 0, " +
                "like_counter INTEGER NOT NULL DEFAULT 0, " +
                "mylist_counter INTEGER NOT NULL DEFAULT 0, " +
                "imported_at INTEGER NOT NULL DEFAULT 0, " +
                "PRIMARY KEY (account_id, video_id)" +
            ")"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS $INDEX_IMPORTED_ACCOUNT_WATCHED " +
                "ON $TABLE_IMPORTED_WATCH_HISTORY(account_id, last_watched_at DESC, video_id ASC)"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS $TABLE_WATCH_HISTORY_SYNC_STATE (" +
                "account_id INTEGER PRIMARY KEY, " +
                "last_sync_success_at INTEGER NOT NULL DEFAULT 0, " +
                "last_synced_viewed_at INTEGER NOT NULL DEFAULT 0, " +
                "last_sync_status TEXT NOT NULL DEFAULT 'NEVER', " +
                "last_sync_message TEXT NOT NULL DEFAULT '', " +
                "last_sync_added_count INTEGER NOT NULL DEFAULT 0, " +
                "last_sync_updated_count INTEGER NOT NULL DEFAULT 0, " +
                "last_sync_unchanged_count INTEGER NOT NULL DEFAULT 0, " +
                "last_sync_excluded_count INTEGER NOT NULL DEFAULT 0, " +
                "auto_sync_interval TEXT NOT NULL DEFAULT 'OFF', " +
                "wifi_only INTEGER NOT NULL DEFAULT 1, " +
                "initial_import_completed INTEGER NOT NULL DEFAULT 0, " +
                "clear_cutoff_at INTEGER NOT NULL DEFAULT 0" +
            ")"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS $TABLE_WATCH_HISTORY_TOMBSTONES (" +
                "account_id INTEGER NOT NULL, " +
                "video_id TEXT NOT NULL, " +
                "cutoff_at INTEGER NOT NULL, " +
                "PRIMARY KEY (account_id, video_id)" +
            ")"
        )
    }

    fun migrateFromV7(db: SQLiteDatabase) {
        addMissingColumn(
            db = db,
            table = HycoDatabaseMigrations.TABLE_WATCH_HISTORY,
            definition = "content_type TEXT NOT NULL DEFAULT 'UNKNOWN'",
        )
        createTables(db)
    }

    internal fun addMissingColumn(db: SQLiteDatabase, table: String, definition: String) {
        val existing = db.rawQuery("PRAGMA table_info($table)", null).use { cursor ->
            val nameIdx = cursor.getColumnIndexOrThrow("name")
            buildSet {
                while (cursor.moveToNext()) add(cursor.getString(nameIdx))
            }
        }
        val columnName = definition.substringBefore(' ')
        if (existing.none { it.equals(columnName, ignoreCase = true) }) {
            db.execSQL("ALTER TABLE $table ADD COLUMN $definition")
        }
    }

    internal fun preserveLocalWatchHistoryMetadata(
        db: SQLiteDatabase,
        item: WatchHistoryItem,
        values: android.content.ContentValues,
    ) {
        val preserveCounters = item.viewCounter == 0 && item.commentCounter == 0 && item.likeCounter == 0 && item.mylistCounter == 0
        val preserveContentType = item.contentType == WatchHistoryContentType.UNKNOWN
        if (!preserveCounters && !preserveContentType) return
        val cols = arrayOf("view_counter", "comment_counter", "like_counter", "mylist_counter", "content_type")
        db.query(HycoDatabaseMigrations.TABLE_WATCH_HISTORY, cols, "video_id = ?", arrayOf(item.videoId), null, null, null).use { cursor ->
            if (cursor.moveToFirst()) {
                if (preserveCounters) (0..3).forEach { idx -> values.put(cols[idx], cursor.getInt(idx)) }
                if (preserveContentType) values.put("content_type", cursor.getString(4) ?: WatchHistoryContentType.UNKNOWN.name)
            }
        }
    }

    internal fun readLocalWatchHistoryItem(db: SQLiteDatabase, videoId: String): WatchHistoryItem? {
        db.query(
            HycoDatabaseMigrations.TABLE_WATCH_HISTORY,
            null,
            "video_id = ?",
            arrayOf(videoId),
            null, null, null,
        ).use { cursor ->
            if (!cursor.moveToFirst()) return null
            val vc = cursor.getColumnIndex("view_counter")
            val cc = cursor.getColumnIndex("comment_counter")
            val lc = cursor.getColumnIndex("like_counter")
            val mc = cursor.getColumnIndex("mylist_counter")
            val ct = cursor.getColumnIndex("content_type")
            return WatchHistoryItem(
                videoId = cursor.getString(cursor.getColumnIndexOrThrow("video_id")),
                title = cursor.getString(cursor.getColumnIndexOrThrow("title")),
                thumbnailUrl = cursor.getString(cursor.getColumnIndexOrThrow("thumbnail_url")),
                durationMs = cursor.getLong(cursor.getColumnIndexOrThrow("duration_ms")),
                lastPositionMs = cursor.getLong(cursor.getColumnIndexOrThrow("last_position_ms")),
                lastWatchedAt = cursor.getLong(cursor.getColumnIndexOrThrow("last_watched_at")),
                ownerName = cursor.getString(cursor.getColumnIndexOrThrow("owner_name")),
                viewCounter = if (vc >= 0) cursor.getInt(vc) else 0,
                commentCounter = if (cc >= 0) cursor.getInt(cc) else 0,
                likeCounter = if (lc >= 0) cursor.getInt(lc) else 0,
                mylistCounter = if (mc >= 0) cursor.getInt(mc) else 0,
                contentType = if (ct >= 0) WatchHistoryContentType.fromName(cursor.getString(ct)) else WatchHistoryContentType.UNKNOWN,
            )
        }
    }

    internal fun readImportedWatchHistory(db: SQLiteDatabase, accountId: Long, videoId: String? = null): List<ImportedWatchHistoryRecord> {
        if (accountId <= 0L) return emptyList()
        val selection = if (videoId != null) "account_id = ? AND video_id = ?" else "account_id = ?"
        val args = if (videoId != null) arrayOf(accountId.toString(), videoId) else arrayOf(accountId.toString())
        val result = mutableListOf<ImportedWatchHistoryRecord>()
        db.query(
            TABLE_IMPORTED_WATCH_HISTORY,
            null,
            selection,
            args,
            null, null,
            "last_watched_at DESC, video_id ASC",
        ).use { cursor ->
            val vId = cursor.getColumnIndexOrThrow("video_id")
            val tId = cursor.getColumnIndexOrThrow("title")
            val thId = cursor.getColumnIndexOrThrow("thumbnail_url")
            val dId = cursor.getColumnIndexOrThrow("duration_ms")
            val pId = cursor.getColumnIndexOrThrow("last_position_ms")
            val hpId = cursor.getColumnIndexOrThrow("has_playback_position")
            val wId = cursor.getColumnIndexOrThrow("last_watched_at")
            val oId = cursor.getColumnIndexOrThrow("owner_name")
            val oiId = cursor.getColumnIndexOrThrow("owner_id")
            val ctId = cursor.getColumnIndexOrThrow("content_type")
            val vc = cursor.getColumnIndexOrThrow("view_counter")
            val cc = cursor.getColumnIndexOrThrow("comment_counter")
            val lc = cursor.getColumnIndexOrThrow("like_counter")
            val mc = cursor.getColumnIndexOrThrow("mylist_counter")
            val impId = cursor.getColumnIndexOrThrow("imported_at")
            while (cursor.moveToNext()) {
                result.add(
                    ImportedWatchHistoryRecord(
                        accountId = accountId,
                        videoId = cursor.getString(vId),
                        title = cursor.getString(tId),
                        thumbnailUrl = cursor.getString(thId),
                        durationMs = cursor.getLong(dId),
                        lastPositionMs = cursor.getLong(pId),
                        hasPlaybackPosition = cursor.getInt(hpId) != 0,
                        lastWatchedAt = cursor.getLong(wId),
                        ownerName = cursor.getString(oId),
                        ownerId = cursor.getString(oiId),
                        contentType = WatchHistoryContentType.fromName(cursor.getString(ctId)),
                        viewCounter = cursor.getInt(vc),
                        commentCounter = cursor.getInt(cc),
                        likeCounter = cursor.getInt(lc),
                        mylistCounter = cursor.getInt(mc),
                        importedAt = cursor.getLong(impId),
                    )
                )
            }
        }
        return result
    }
}
