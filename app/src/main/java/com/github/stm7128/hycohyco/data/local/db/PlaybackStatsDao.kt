package com.github.stm7128.hycohyco.data.local.db

import android.database.sqlite.SQLiteDatabase
import androidx.core.database.sqlite.transaction
import com.github.stm7128.hycohyco.data.backup.BackupPlaybackStatsDto
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsDelta
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsTotal
import java.time.LocalDate

/**
 * 端末ローカル日付 × 動画 ID の視聴時間・再生回数を管理する SQLite DAO。
 * API 26 以降の旧 SQLite 互換のため `ON CONFLICT DO UPDATE` は使わず、
 * トランザクション内で `INSERT OR IGNORE` と加算 `UPDATE` を実行する。
 */
class PlaybackStatsDao(
    private val dbHelper: HycoDatabaseHelper,
) {
    /** 日別差分を単一トランザクションで既存行へ加算する。 */
    fun addDeltas(deltas: List<PlaybackStatsDelta>) {
        if (deltas.isEmpty()) return
        dbHelper.writableDatabase.transaction {
            deltas.forEach { delta ->
                val videoId = delta.videoId.trim()
                val durationDelta = delta.watchDurationMs.coerceAtLeast(0L)
                val playCountDelta = delta.playCount.coerceAtLeast(0)
                if (videoId.isEmpty() || (durationDelta == 0L && playCountDelta == 0)) {
                    return@forEach
                }
                val dateText = delta.date.toString()
                execSQL(
                    "INSERT OR IGNORE INTO $TABLE_NAME " +
                        "($COL_WATCH_DATE, $COL_VIDEO_ID, $COL_WATCH_DURATION_MS, $COL_PLAY_COUNT) " +
                        "VALUES (?, ?, 0, 0)",
                    arrayOf<Any>(dateText, videoId),
                )
                execSQL(
                    "UPDATE $TABLE_NAME " +
                        "SET $COL_WATCH_DURATION_MS = $COL_WATCH_DURATION_MS + ?, " +
                        "$COL_PLAY_COUNT = $COL_PLAY_COUNT + ? " +
                        "WHERE $COL_WATCH_DATE = ? AND $COL_VIDEO_ID = ?",
                    arrayOf<Any>(durationDelta, playCountDelta, dateText, videoId),
                )
            }
        }
    }

    /** 開始日・終了日（両端含む）の期間について動画別の視聴時間・再生回数合計を返す。 */
    fun getTotalsByPeriod(startDate: LocalDate, endDate: LocalDate): List<PlaybackStatsTotal> {
        if (endDate.isBefore(startDate)) return emptyList()
        val result = mutableListOf<PlaybackStatsTotal>()
        val sql = """
            SELECT $COL_VIDEO_ID, SUM($COL_WATCH_DURATION_MS), SUM($COL_PLAY_COUNT)
            FROM $TABLE_NAME
            WHERE $COL_WATCH_DATE BETWEEN ? AND ?
            GROUP BY $COL_VIDEO_ID
            ORDER BY SUM($COL_WATCH_DURATION_MS) DESC, SUM($COL_PLAY_COUNT) DESC, $COL_VIDEO_ID ASC
        """.trimIndent()
        dbHelper.readableDatabase.rawQuery(sql, arrayOf(startDate.toString(), endDate.toString())).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(
                    PlaybackStatsTotal(
                        videoId = cursor.getString(0),
                        watchDurationMs = cursor.getLong(1),
                        playCount = cursor.getInt(2),
                    )
                )
            }
        }
        return result
    }

    /** 指定動画 ID 群の統計行を削除し、削除行数を返す。 */
    fun deleteByVideoIds(videoIds: Collection<String>): Int {
        val distinctIds = videoIds.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .toList()
        if (distinctIds.isEmpty()) return 0

        var deletedRows = 0
        dbHelper.writableDatabase.transaction {
            distinctIds.chunked(SQL_IN_CLAUSE_CHUNK_SIZE).forEach { chunk ->
                val placeholders = chunk.joinToString(",") { "?" }
                deletedRows += delete(TABLE_NAME, "$COL_VIDEO_ID IN ($placeholders)", chunk.toTypedArray())
            }
        }
        return deletedRows
    }

    /** バックアップ書き出し用に全統計行を日付昇順・動画 ID 昇順で返す。 */
    fun getAllForBackup(): List<BackupPlaybackStatsDto> {
        val result = mutableListOf<BackupPlaybackStatsDto>()
        val sql = """
            SELECT $COL_WATCH_DATE, $COL_VIDEO_ID, $COL_WATCH_DURATION_MS, $COL_PLAY_COUNT
            FROM $TABLE_NAME
            ORDER BY $COL_WATCH_DATE ASC, $COL_VIDEO_ID ASC
        """.trimIndent()
        dbHelper.readableDatabase.rawQuery(sql, null).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(
                    BackupPlaybackStatsDto(
                        watchDate = cursor.getString(0),
                        videoId = cursor.getString(1),
                        watchDurationMs = cursor.getLong(2),
                        playCount = cursor.getInt(3),
                    )
                )
            }
        }
        return result
    }

    /** 統計テーブルの全行を削除し、削除行数を返す。 */
    fun clearAll(): Int = dbHelper.writableDatabase.delete(TABLE_NAME, null, null)

    companion object {
        const val TABLE_NAME = "playback_stats_daily"
        const val COL_WATCH_DATE = "watch_date"
        const val COL_VIDEO_ID = "video_id"
        const val COL_WATCH_DURATION_MS = "watch_duration_ms"
        const val COL_PLAY_COUNT = "play_count"
        private const val SQL_IN_CLAUSE_CHUNK_SIZE = 500

        fun createTable(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS $TABLE_NAME (" +
                    "$COL_WATCH_DATE TEXT NOT NULL, " +
                    "$COL_VIDEO_ID TEXT NOT NULL, " +
                    "$COL_WATCH_DURATION_MS INTEGER NOT NULL DEFAULT 0, " +
                    "$COL_PLAY_COUNT INTEGER NOT NULL DEFAULT 0, " +
                    "PRIMARY KEY ($COL_WATCH_DATE, $COL_VIDEO_ID)" +
                    ")"
            )
        }
    }
}
