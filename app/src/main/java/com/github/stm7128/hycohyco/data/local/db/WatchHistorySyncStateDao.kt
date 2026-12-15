package com.github.stm7128.hycohyco.data.local.db

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.core.database.sqlite.transaction
import com.github.stm7128.hycohyco.domain.model.ImportedWatchHistoryRecord
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncInterval
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncState
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncStatus
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncSummary

/**
 * アカウント別の視聴履歴同期状態・設定および差分コミットを担う DAO。
 */
class WatchHistorySyncStateDao(
    private val dbHelper: HycoDatabaseHelper,
) {
    fun getSyncState(accountId: Long): WatchHistorySyncState {
        if (accountId <= 0L) return WatchHistorySyncState(accountId = accountId)
        dbHelper.readableDatabase.query(
            WatchHistorySyncSchema.TABLE_WATCH_HISTORY_SYNC_STATE,
            null,
            "account_id = ?",
            arrayOf(accountId.toString()),
            null, null, null,
        ).use { cursor ->
            if (!cursor.moveToFirst()) return WatchHistorySyncState(accountId = accountId)
            return WatchHistorySyncState(
                accountId = accountId,
                lastSyncSuccessAt = cursor.getLong(cursor.getColumnIndexOrThrow("last_sync_success_at")),
                lastSyncedViewedAt = cursor.getLong(cursor.getColumnIndexOrThrow("last_synced_viewed_at")),
                lastSyncStatus = WatchHistorySyncStatus.fromName(cursor.getString(cursor.getColumnIndexOrThrow("last_sync_status"))),
                lastSyncMessage = cursor.getString(cursor.getColumnIndexOrThrow("last_sync_message")),
                lastSyncAddedCount = cursor.getInt(cursor.getColumnIndexOrThrow("last_sync_added_count")),
                lastSyncUpdatedCount = cursor.getInt(cursor.getColumnIndexOrThrow("last_sync_updated_count")),
                lastSyncUnchangedCount = cursor.getInt(cursor.getColumnIndexOrThrow("last_sync_unchanged_count")),
                lastSyncExcludedCount = cursor.getInt(cursor.getColumnIndexOrThrow("last_sync_excluded_count")),
                autoSyncInterval = WatchHistorySyncInterval.fromName(cursor.getString(cursor.getColumnIndexOrThrow("auto_sync_interval"))),
                wifiOnly = cursor.getInt(cursor.getColumnIndexOrThrow("wifi_only")) != 0,
                initialImportCompleted = cursor.getInt(cursor.getColumnIndexOrThrow("initial_import_completed")) != 0,
                clearCutoffAt = cursor.getLong(cursor.getColumnIndexOrThrow("clear_cutoff_at")),
            )
        }
    }

    fun updateSyncSettings(accountId: Long, interval: WatchHistorySyncInterval, wifiOnly: Boolean) {
        if (accountId <= 0L) return
        dbHelper.writableDatabase.transaction {
            ensureSyncStateRow(this, accountId)
            val values = ContentValues().apply {
                put("auto_sync_interval", interval.name)
                put("wifi_only", if (wifiOnly) 1 else 0)
            }
            val updated = update(
                WatchHistorySyncSchema.TABLE_WATCH_HISTORY_SYNC_STATE,
                values,
                "account_id = ?",
                arrayOf(accountId.toString()),
            )
            check(updated == 1) { "同期設定の更新に失敗しました: accountId=$accountId" }
        }
    }

    fun recordOutcomeWithoutAdvancingSuccess(accountId: Long, status: WatchHistorySyncStatus, message: String) {
        if (accountId <= 0L) return
        dbHelper.writableDatabase.transaction {
            ensureSyncStateRow(this, accountId)
            val values = ContentValues().apply {
                put("last_sync_status", status.name)
                put("last_sync_message", message)
            }
            val updated = update(
                WatchHistorySyncSchema.TABLE_WATCH_HISTORY_SYNC_STATE,
                values,
                "account_id = ?",
                arrayOf(accountId.toString()),
            )
            check(updated == 1) { "同期結果の更新に失敗しました: accountId=$accountId" }
        }
    }

    private fun ensureSyncStateRow(db: SQLiteDatabase, accountId: Long) {
        db.execSQL(
            "INSERT OR IGNORE INTO ${WatchHistorySyncSchema.TABLE_WATCH_HISTORY_SYNC_STATE} (account_id) VALUES (?)",
            arrayOf<Any>(accountId),
        )
    }

    fun commitSyncBatch(
        accountId: Long,
        candidates: List<ImportedWatchHistoryRecord>,
        completedAllPages: Boolean,
        excludedCount: Int,
        duplicateCount: Int,
        nowMs: Long,
        incompleteMessage: String? = null,
    ): WatchHistorySyncSummary {
        var added = 0
        var updated = 0
        var unchanged = 0
        var suppressed = 0
        var maxCandidateWatchedAt = 0L

        dbHelper.writableDatabase.transaction {
            val existingState = readSyncStateInTx(this, accountId)
            val tombstones = readTombstonesInTx(this, accountId)
            val existingImported = WatchHistorySyncSchema.readImportedWatchHistory(this, accountId)
                .associateBy { it.videoId }

            for (candidate in candidates) {
                if (candidate.lastWatchedAt > maxCandidateWatchedAt) {
                    maxCandidateWatchedAt = candidate.lastWatchedAt
                }
                val cutoff = maxOf(existingState.clearCutoffAt, tombstones[candidate.videoId] ?: 0L)
                if (cutoff > 0L && candidate.lastWatchedAt <= cutoff) {
                    suppressed++
                    continue
                }

                val current = existingImported[candidate.videoId]
                if (current == null) {
                    upsertImportedWatchHistoryRow(this, candidate)
                    added++
                } else if (candidate.lastWatchedAt < current.lastWatchedAt) {
                    unchanged++
                } else {
                    val merged = mergeImportedWatchHistoryRecord(current, candidate)
                    if (isSameImportedWatchHistoryContent(current, merged)) {
                        unchanged++
                    } else {
                        upsertImportedWatchHistoryRow(this, merged)
                        updated++
                    }
                }
            }

            val nextStatus = if (completedAllPages) WatchHistorySyncStatus.SUCCESS else WatchHistorySyncStatus.PARTIAL
            val msg = if (completedAllPages) {
                buildSuccessMessage(added, updated, unchanged, excludedCount)
            } else {
                incompleteMessage ?: "一部のページのみ取得できました（次回再試行してください）"
            }

            val values = ContentValues().apply {
                put("account_id", accountId)
                put(
                    "last_sync_success_at",
                    if (completedAllPages) nowMs else existingState.lastSyncSuccessAt,
                )
                put(
                    "last_synced_viewed_at",
                    if (completedAllPages) maxOf(existingState.lastSyncedViewedAt, maxCandidateWatchedAt) else existingState.lastSyncedViewedAt,
                )
                put("last_sync_status", nextStatus.name)
                put("last_sync_message", msg)
                put("last_sync_added_count", added)
                put("last_sync_updated_count", updated)
                put("last_sync_unchanged_count", unchanged)
                put("last_sync_excluded_count", excludedCount)
                put("auto_sync_interval", existingState.autoSyncInterval.name)
                put("wifi_only", if (existingState.wifiOnly) 1 else 0)
                put("initial_import_completed", if (completedAllPages || existingState.initialImportCompleted) 1 else 0)
                put("clear_cutoff_at", existingState.clearCutoffAt)
            }
            insertWithOnConflict(
                WatchHistorySyncSchema.TABLE_WATCH_HISTORY_SYNC_STATE,
                null,
                values,
                SQLiteDatabase.CONFLICT_REPLACE,
            )

            return@transaction WatchHistorySyncSummary(
                status = nextStatus,
                addedCount = added,
                updatedCount = updated,
                unchangedCount = unchanged,
                excludedCount = excludedCount,
                duplicateCount = duplicateCount,
                suppressedByTombstoneCount = suppressed,
                message = msg,
            )
        }

        // transaction ブロックの戻り値として返す
        return WatchHistorySyncSummary(
            status = if (completedAllPages) WatchHistorySyncStatus.SUCCESS else WatchHistorySyncStatus.PARTIAL,
            addedCount = added,
            updatedCount = updated,
            unchangedCount = unchanged,
            excludedCount = excludedCount,
            duplicateCount = duplicateCount,
            suppressedByTombstoneCount = suppressed,
            message = if (completedAllPages) {
                buildSuccessMessage(added, updated, unchanged, excludedCount)
            } else {
                incompleteMessage ?: "一部のページのみ取得できました（次回再試行してください）"
            },
        )
    }

    private fun readSyncStateInTx(db: SQLiteDatabase, accountId: Long): WatchHistorySyncState {
        db.query(
            WatchHistorySyncSchema.TABLE_WATCH_HISTORY_SYNC_STATE,
            null,
            "account_id = ?",
            arrayOf(accountId.toString()),
            null, null, null,
        ).use { cursor ->
            if (!cursor.moveToFirst()) return WatchHistorySyncState(accountId = accountId)
            return WatchHistorySyncState(
                accountId = accountId,
                lastSyncSuccessAt = cursor.getLong(cursor.getColumnIndexOrThrow("last_sync_success_at")),
                lastSyncedViewedAt = cursor.getLong(cursor.getColumnIndexOrThrow("last_synced_viewed_at")),
                lastSyncStatus = WatchHistorySyncStatus.fromName(cursor.getString(cursor.getColumnIndexOrThrow("last_sync_status"))),
                lastSyncMessage = cursor.getString(cursor.getColumnIndexOrThrow("last_sync_message")),
                autoSyncInterval = WatchHistorySyncInterval.fromName(cursor.getString(cursor.getColumnIndexOrThrow("auto_sync_interval"))),
                wifiOnly = cursor.getInt(cursor.getColumnIndexOrThrow("wifi_only")) != 0,
                initialImportCompleted = cursor.getInt(cursor.getColumnIndexOrThrow("initial_import_completed")) != 0,
                clearCutoffAt = cursor.getLong(cursor.getColumnIndexOrThrow("clear_cutoff_at")),
            )
        }
    }

    private fun readTombstonesInTx(db: SQLiteDatabase, accountId: Long): Map<String, Long> {
        val result = HashMap<String, Long>()
        db.query(
            WatchHistorySyncSchema.TABLE_WATCH_HISTORY_TOMBSTONES,
            arrayOf("video_id", "cutoff_at"),
            "account_id = ?",
            arrayOf(accountId.toString()),
            null, null, null,
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result[cursor.getString(0)] = cursor.getLong(1)
            }
        }
        return result
    }

    private fun buildSuccessMessage(added: Int, updated: Int, unchanged: Int, excluded: Int): String =
        buildString {
            append("新規 $added 件・更新 $updated 件・変更なし $unchanged 件")
            if (excluded > 0) append("・除外 $excluded 件")
        }
}
