package com.github.stm7128.hycohyco.data.local.db

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.core.database.sqlite.transaction
import com.github.stm7128.hycohyco.domain.model.ImportedWatchHistoryRecord
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem
import com.github.stm7128.hycohyco.domain.model.WatchHistoryMerger

/**
 * 端末共通履歴とアカウント別取り込み履歴の統合読取、削除記録、一括削除を調停する DAO。
 */
class WatchHistorySyncDao(
    private val dbHelper: HycoDatabaseHelper,
) {
    fun getImportedWatchHistory(accountId: Long): List<ImportedWatchHistoryRecord> =
        WatchHistorySyncSchema.readImportedWatchHistory(dbHelper.readableDatabase, accountId)

    fun getMergedWatchHistory(accountId: Long?): List<WatchHistoryItem> {
        val locals = dbHelper.getAllWatchHistory()
        val imported = if (accountId != null && accountId > 0L) {
            WatchHistorySyncSchema.readImportedWatchHistory(dbHelper.readableDatabase, accountId)
        } else {
            emptyList()
        }
        return WatchHistoryMerger.mergeAll(locals, imported)
    }

    fun getMergedLastPosition(videoId: String, accountId: Long?): Long {
        val db = dbHelper.readableDatabase
        val local = WatchHistorySyncSchema.readLocalWatchHistoryItem(db, videoId)
        val imported = if (accountId != null && accountId > 0L) {
            WatchHistorySyncSchema.readImportedWatchHistory(db, accountId, videoId).firstOrNull()
        } else {
            null
        }
        return WatchHistoryMerger.resolveMergedPositionMs(local, imported)
    }

    fun deleteMergedWatchHistories(
        videoIds: Collection<String>,
        accountId: Long?,
        deletedAtMs: Long = System.currentTimeMillis(),
    ): Int {
        val distinctIds = videoIds.asSequence().map { it.trim() }.filter { it.isNotEmpty() }.distinct().toList()
        if (distinctIds.isEmpty()) return 0

        var deletedVideoCount = 0
        dbHelper.writableDatabase.transaction {
            distinctIds.chunked(SQL_IN_CLAUSE_CHUNK_SIZE).forEach { chunk ->
                val placeholders = chunk.joinToString(",") { "?" }
                val args = chunk.toTypedArray()

                val deletedIdsInChunk = HashSet<String>(chunk.size)
                val maxWatchedAtByVideo = HashMap<String, Long>(chunk.size)

                query(
                    HycoDatabaseMigrations.TABLE_WATCH_HISTORY,
                    arrayOf("video_id", "last_watched_at"),
                    "video_id IN ($placeholders)",
                    args,
                    null, null, null,
                ).use { cursor ->
                    while (cursor.moveToNext()) {
                        val id = cursor.getString(0)
                        val watchedAt = cursor.getLong(1)
                        deletedIdsInChunk.add(id)
                        maxWatchedAtByVideo[id] = maxOf(maxWatchedAtByVideo[id] ?: 0L, watchedAt)
                    }
                }

                if (accountId != null && accountId > 0L) {
                    val impArgs = arrayOf(accountId.toString(), *args)
                    query(
                        WatchHistorySyncSchema.TABLE_IMPORTED_WATCH_HISTORY,
                        arrayOf("video_id", "last_watched_at"),
                        "account_id = ? AND video_id IN ($placeholders)",
                        impArgs,
                        null, null, null,
                    ).use { cursor ->
                        while (cursor.moveToNext()) {
                            val id = cursor.getString(0)
                            val watchedAt = cursor.getLong(1)
                            deletedIdsInChunk.add(id)
                            maxWatchedAtByVideo[id] = maxOf(maxWatchedAtByVideo[id] ?: 0L, watchedAt)
                        }
                    }
                    delete(
                        WatchHistorySyncSchema.TABLE_IMPORTED_WATCH_HISTORY,
                        "account_id = ? AND video_id IN ($placeholders)",
                        impArgs,
                    )
                    for (id in chunk) {
                        val cutoff = maxOf(deletedAtMs, maxWatchedAtByVideo[id] ?: 0L)
                        upsertTombstone(this, accountId, id, cutoff)
                    }
                }

                delete(
                    HycoDatabaseMigrations.TABLE_WATCH_HISTORY,
                    "video_id IN ($placeholders)",
                    args,
                )
                deletedVideoCount += deletedIdsInChunk.size
            }
        }
        return deletedVideoCount
    }

    fun clearMergedWatchHistory(
        accountId: Long?,
        deletedAtMs: Long = System.currentTimeMillis(),
    ) {
        dbHelper.writableDatabase.transaction {
            if (accountId != null && accountId > 0L) {
                val maxLocal = queryMaxWatchedAt(this, HycoDatabaseMigrations.TABLE_WATCH_HISTORY, null, null)
                val maxImported = queryMaxWatchedAt(
                    this,
                    WatchHistorySyncSchema.TABLE_IMPORTED_WATCH_HISTORY,
                    "account_id = ?",
                    arrayOf(accountId.toString()),
                )
                val cutoff = maxOf(deletedAtMs, maxLocal, maxImported)
                delete(
                    WatchHistorySyncSchema.TABLE_IMPORTED_WATCH_HISTORY,
                    "account_id = ?",
                    arrayOf(accountId.toString()),
                )
                upsertClearCutoff(this, accountId, cutoff)
            }
            delete(HycoDatabaseMigrations.TABLE_WATCH_HISTORY, null, null)
        }
    }

    fun clearImportedWatchHistoryOnly(
        accountId: Long,
        deletedAtMs: Long = System.currentTimeMillis(),
    ) {
        if (accountId <= 0L) return
        dbHelper.writableDatabase.transaction {
            val maxImported = queryMaxWatchedAt(
                this,
                WatchHistorySyncSchema.TABLE_IMPORTED_WATCH_HISTORY,
                "account_id = ?",
                arrayOf(accountId.toString()),
            )
            val cutoff = maxOf(deletedAtMs, maxImported)
            delete(
                WatchHistorySyncSchema.TABLE_IMPORTED_WATCH_HISTORY,
                "account_id = ?",
                arrayOf(accountId.toString()),
            )
            upsertClearCutoff(this, accountId, cutoff)
        }
    }

    fun isSuppressedByTombstone(accountId: Long, videoId: String, watchedAtMs: Long): Boolean {
        if (accountId <= 0L) return false
        val db = dbHelper.readableDatabase
        val clearCutoff = queryClearCutoff(db, accountId)
        val itemCutoff = queryItemTombstone(db, accountId, videoId)
        val effective = maxOf(clearCutoff, itemCutoff)
        return effective > 0L && watchedAtMs <= effective
    }

    internal fun upsertTombstone(db: SQLiteDatabase, accountId: Long, videoId: String, cutoffAt: Long) {
        val existing = queryItemTombstone(db, accountId, videoId)
        val nextCutoff = maxOf(existing, cutoffAt)
        val values = ContentValues().apply {
            put("account_id", accountId)
            put("video_id", videoId)
            put("cutoff_at", nextCutoff)
        }
        db.insertWithOnConflict(
            WatchHistorySyncSchema.TABLE_WATCH_HISTORY_TOMBSTONES,
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    internal fun upsertClearCutoff(db: SQLiteDatabase, accountId: Long, cutoffAt: Long) {
        if (accountId <= 0L) return
        val existing = queryClearCutoff(db, accountId)
        val nextCutoff = maxOf(existing, cutoffAt)
        db.execSQL(
            "INSERT OR IGNORE INTO ${WatchHistorySyncSchema.TABLE_WATCH_HISTORY_SYNC_STATE} (account_id) VALUES (?)",
            arrayOf<Any>(accountId),
        )
        val values = ContentValues().apply {
            put("clear_cutoff_at", nextCutoff)
        }
        val updated = db.update(
            WatchHistorySyncSchema.TABLE_WATCH_HISTORY_SYNC_STATE,
            values,
            "account_id = ?",
            arrayOf(accountId.toString()),
        )
        check(updated == 1) { "一括削除基準時刻の更新に失敗しました: accountId=$accountId" }
    }

    internal fun queryClearCutoff(db: SQLiteDatabase, accountId: Long): Long {
        db.query(
            WatchHistorySyncSchema.TABLE_WATCH_HISTORY_SYNC_STATE,
            arrayOf("clear_cutoff_at"),
            "account_id = ?",
            arrayOf(accountId.toString()),
            null, null, null,
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getLong(0) else 0L
        }
    }

    internal fun queryItemTombstone(db: SQLiteDatabase, accountId: Long, videoId: String): Long {
        db.query(
            WatchHistorySyncSchema.TABLE_WATCH_HISTORY_TOMBSTONES,
            arrayOf("cutoff_at"),
            "account_id = ? AND video_id = ?",
            arrayOf(accountId.toString(), videoId),
            null, null, null,
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getLong(0) else 0L
        }
    }

    private fun queryMaxWatchedAt(
        db: SQLiteDatabase,
        table: String,
        selection: String?,
        selectionArgs: Array<String>?,
    ): Long {
        val where = if (selection != null) " WHERE $selection" else ""
        db.rawQuery("SELECT MAX(last_watched_at) FROM $table$where", selectionArgs).use { cursor ->
            return if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else 0L
        }
    }

    companion object {
        private const val SQL_IN_CLAUSE_CHUNK_SIZE = 500
    }
}
