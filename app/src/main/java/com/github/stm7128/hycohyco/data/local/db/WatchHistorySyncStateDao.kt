package com.github.stm7128.hycohyco.data.local.db

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.core.database.sqlite.transaction
import com.github.stm7128.hycohyco.domain.model.ImportedWatchHistoryRecord
import com.github.stm7128.hycohyco.domain.model.WatchHistoryContentType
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
        dbHelper.writableDatabase.execSQL(
            "INSERT INTO ${WatchHistorySyncSchema.TABLE_WATCH_HISTORY_SYNC_STATE} (account_id, auto_sync_interval, wifi_only) " +
                "VALUES (?, ?, ?) " +
                "ON CONFLICT(account_id) DO UPDATE SET auto_sync_interval = excluded.auto_sync_interval, wifi_only = excluded.wifi_only",
            arrayOf<Any>(accountId, interval.name, if (wifiOnly) 1 else 0),
        )
    }

    fun recordOutcomeWithoutAdvancingSuccess(accountId: Long, status: WatchHistorySyncStatus, message: String) {
        if (accountId <= 0L) return
        dbHelper.writableDatabase.execSQL(
            "INSERT INTO ${WatchHistorySyncSchema.TABLE_WATCH_HISTORY_SYNC_STATE} (account_id, last_sync_status, last_sync_message) " +
                "VALUES (?, ?, ?) " +
                "ON CONFLICT(account_id) DO UPDATE SET last_sync_status = excluded.last_sync_status, last_sync_message = excluded.last_sync_message",
            arrayOf<Any>(accountId, status.name, message),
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
                    upsertImportedRow(this, candidate)
                    added++
                } else if (candidate.lastWatchedAt < current.lastWatchedAt || isSameImportedContent(current, candidate)) {
                    unchanged++
                } else {
                    upsertImportedRow(this, mergeExistingWithCandidate(current, candidate))
                    updated++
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

    private fun upsertImportedRow(db: SQLiteDatabase, record: ImportedWatchHistoryRecord) {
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

    private fun mergeExistingWithCandidate(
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

    private fun isSameImportedContent(
        a: ImportedWatchHistoryRecord,
        b: ImportedWatchHistoryRecord,
    ): Boolean = a.lastWatchedAt == b.lastWatchedAt &&
        a.lastPositionMs == b.lastPositionMs &&
        a.hasPlaybackPosition == b.hasPlaybackPosition &&
        a.title == b.title &&
        a.thumbnailUrl == b.thumbnailUrl &&
        a.durationMs == b.durationMs &&
        a.ownerName == b.ownerName &&
        a.contentType == b.contentType

    private fun buildSuccessMessage(added: Int, updated: Int, unchanged: Int, excluded: Int): String =
        buildString {
            append("新規 $added 件・更新 $updated 件・変更なし $unchanged 件")
            if (excluded > 0) append("・除外 $excluded 件")
        }
}
