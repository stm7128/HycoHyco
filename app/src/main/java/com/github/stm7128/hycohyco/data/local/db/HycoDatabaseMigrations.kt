package com.github.stm7128.hycohyco.data.local.db

import android.database.sqlite.SQLiteDatabase

/**
 * SQLite データベースのスキーマ定義およびマイグレーション処理
 */
object HycoDatabaseMigrations {

    const val TABLE_WATCH_HISTORY = "watch_history"
    const val TABLE_PLAYLISTS = "playlists"
    const val TABLE_PLAYLIST_ITEMS = "playlist_items"
    const val TABLE_SEARCH_HISTORY = "search_history"
    const val TABLE_PLAYBACK_STATS_DAILY = PlaybackStatsDao.TABLE_NAME

    fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE $TABLE_WATCH_HISTORY (" +
                "video_id TEXT PRIMARY KEY, " +
                "title TEXT NOT NULL, " +
                "thumbnail_url TEXT NOT NULL, " +
                "duration_ms INTEGER NOT NULL, " +
                "last_position_ms INTEGER NOT NULL, " +
                "last_watched_at INTEGER NOT NULL, " +
                "owner_name TEXT NOT NULL DEFAULT '', " +
                "view_counter INTEGER NOT NULL DEFAULT 0, " +
                "comment_counter INTEGER NOT NULL DEFAULT 0, " +
                "like_counter INTEGER NOT NULL DEFAULT 0, " +
                "mylist_counter INTEGER NOT NULL DEFAULT 0, " +
                "content_type TEXT NOT NULL DEFAULT 'UNKNOWN'" +
            ")"
        )
        db.execSQL(
            "CREATE TABLE $TABLE_PLAYLISTS (" +
                "id TEXT PRIMARY KEY, " +
                "title TEXT NOT NULL, " +
                "created_at INTEGER NOT NULL, " +
                "updated_at INTEGER NOT NULL" +
            ")"
        )
        db.execSQL(
            "CREATE TABLE $TABLE_PLAYLIST_ITEMS (" +
                "playlist_id TEXT NOT NULL, " +
                "video_id TEXT NOT NULL, " +
                "title TEXT NOT NULL, " +
                "thumbnail_url TEXT NOT NULL, " +
                "duration_ms INTEGER NOT NULL, " +
                "order_index INTEGER NOT NULL, " +
                "added_at INTEGER NOT NULL, " +
                "owner_name TEXT NOT NULL DEFAULT '', " +
                "view_counter INTEGER NOT NULL DEFAULT 0, " +
                "comment_counter INTEGER NOT NULL DEFAULT 0, " +
                "like_counter INTEGER NOT NULL DEFAULT 0, " +
                "mylist_counter INTEGER NOT NULL DEFAULT 0, " +
                "PRIMARY KEY (playlist_id, video_id)" +
            ")"
        )
        db.execSQL(
            "CREATE TABLE $TABLE_SEARCH_HISTORY (" +
                "keyword TEXT PRIMARY KEY, " +
                "is_pinned INTEGER NOT NULL DEFAULT 0, " +
                "searched_at INTEGER NOT NULL" +
                ")"
        )
        createWatchHistoryIndex(db)
        DownloadDao.createTable(db)
        WatchHistorySyncSchema.createTables(db)
        PlaybackStatsDao.createTable(db)
    }

    fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2 && newVersion >= 2) {
            DownloadDao.createTable(db)
        }
        if (oldVersion < 3 && newVersion >= 3) {
            addMissingColumns(
                db,
                TABLE_PLAYLIST_ITEMS,
                "owner_name TEXT NOT NULL DEFAULT ''",
                "view_counter INTEGER NOT NULL DEFAULT 0",
                "comment_counter INTEGER NOT NULL DEFAULT 0",
                "like_counter INTEGER NOT NULL DEFAULT 0",
                "mylist_counter INTEGER NOT NULL DEFAULT 0"
            )
        }
        if (oldVersion < 4 && newVersion >= 4) {
            addMissingColumns(
                db,
                TABLE_WATCH_HISTORY,
                "view_counter INTEGER NOT NULL DEFAULT 0",
                "comment_counter INTEGER NOT NULL DEFAULT 0",
                "like_counter INTEGER NOT NULL DEFAULT 0",
                "mylist_counter INTEGER NOT NULL DEFAULT 0"
            )
        }
        if (oldVersion < 5 && newVersion >= 5) {
            createWatchHistoryIndex(db)
        }
        if (oldVersion < 6 && newVersion >= 6) {
            addMissingColumns(
                db,
                DownloadDao.TABLE_NAME,
                "${DownloadDao.COL_ACCOUNT_KEY} TEXT NOT NULL DEFAULT 'UNKNOWN'"
            )
        }
        if (oldVersion < 7 && newVersion >= 7) {
            addMissingColumns(
                db,
                DownloadDao.TABLE_NAME,
                "${DownloadDao.COL_RESERVATION_ID} TEXT NOT NULL DEFAULT ''"
            )
        }
        if (oldVersion < 8 && newVersion >= 8) {
            WatchHistorySyncSchema.migrateFromV7(db)
        }
        if (oldVersion < 9 && newVersion >= 9) {
            PlaybackStatsDao.createTable(db)
        }
    }

    private fun addMissingColumns(db: SQLiteDatabase, table: String, vararg definitions: String) {
        val existing = db.rawQuery("PRAGMA table_info($table)", null).use { cursor ->
            val name = cursor.getColumnIndexOrThrow("name")
            buildSet {
                while (cursor.moveToNext()) add(cursor.getString(name))
            }
        }
        definitions.forEach { definition ->
            val name = definition.substringBefore(' ')
            if (existing.none { it.equals(name, ignoreCase = true) }) {
                db.execSQL("ALTER TABLE $table ADD COLUMN $definition")
            }
        }
    }

    private fun createWatchHistoryIndex(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_watch_history_last_watched_at " +
                "ON $TABLE_WATCH_HISTORY(last_watched_at DESC)"
        )
    }
}
