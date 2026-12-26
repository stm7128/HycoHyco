package com.github.stm7128.hycohyco.data.local.db

import android.database.sqlite.SQLiteDatabase
import androidx.core.database.sqlite.transaction
import com.github.stm7128.hycohyco.data.backup.BackupPlaybackStatsDto
import com.github.stm7128.hycohyco.data.backup.BackupPlaybackStatsVideoMetaDto
import com.github.stm7128.hycohyco.domain.model.PLAYBACK_STATS_UNKNOWN_HOUR
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsDailyHourSummary
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsDateRange
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsDelta
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsTotal
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsVideoMeta
import java.time.LocalDate

/**
 * 端末ローカル日付 × 時間帯 × 動画 ID の視聴時間・再生回数を管理する SQLite DAO。
 * API 26 以降の旧 SQLite 互換のため `ON CONFLICT DO UPDATE` は使わず、
 * トランザクション内で `INSERT OR IGNORE` と加算 `UPDATE` を実行する。
 */
class PlaybackStatsDao(
    private val dbHelper: HycoDatabaseHelper,
) {
    private val videoMetaDao = PlaybackStatsVideoMetaDao(dbHelper)

    /** 日別・時間帯別差分を単一トランザクションで既存行へ加算する。 */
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
                val hour = normalizeWatchHour(delta.hour)
                execSQL(
                    "INSERT OR IGNORE INTO $TABLE_NAME " +
                        "($COL_WATCH_DATE, $COL_WATCH_HOUR, $COL_VIDEO_ID, $COL_WATCH_DURATION_MS, $COL_PLAY_COUNT) " +
                        "VALUES (?, ?, ?, 0, 0)",
                    arrayOf<Any>(dateText, hour, videoId),
                )
                execSQL(
                    "UPDATE $TABLE_NAME " +
                        "SET $COL_WATCH_DURATION_MS = $COL_WATCH_DURATION_MS + ?, " +
                        "$COL_PLAY_COUNT = $COL_PLAY_COUNT + ? " +
                        "WHERE $COL_WATCH_DATE = ? AND $COL_WATCH_HOUR = ? AND $COL_VIDEO_ID = ?",
                    arrayOf<Any>(durationDelta, playCountDelta, dateText, hour, videoId),
                )
            }
        }
    }

    /** 開始日・終了日（両端含む）の期間について全時間帯を合算した動画別合計を返す。 */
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

    /** 開始日・終了日（両端含む）の日付 × 時間帯別サマリーを昇順で返す。 */
    fun getDailyHourSummariesByPeriod(
        startDate: LocalDate,
        endDate: LocalDate,
    ): List<PlaybackStatsDailyHourSummary> {
        if (endDate.isBefore(startDate)) return emptyList()
        val result = mutableListOf<PlaybackStatsDailyHourSummary>()
        val sql = """
            SELECT $COL_WATCH_DATE, $COL_WATCH_HOUR,
                   SUM($COL_WATCH_DURATION_MS), SUM($COL_PLAY_COUNT),
                   COUNT(DISTINCT CASE WHEN $COL_WATCH_DURATION_MS > 0 OR $COL_PLAY_COUNT > 0 THEN $COL_VIDEO_ID END)
            FROM $TABLE_NAME
            WHERE $COL_WATCH_DATE BETWEEN ? AND ?
            GROUP BY $COL_WATCH_DATE, $COL_WATCH_HOUR
            ORDER BY $COL_WATCH_DATE ASC, $COL_WATCH_HOUR ASC
        """.trimIndent()
        dbHelper.readableDatabase.rawQuery(sql, arrayOf(startDate.toString(), endDate.toString())).use { cursor ->
            while (cursor.moveToNext()) {
                val date = runCatching { LocalDate.parse(cursor.getString(0)) }.getOrNull() ?: continue
                result.add(
                    PlaybackStatsDailyHourSummary(
                        date = date,
                        hour = cursor.getInt(1),
                        watchDurationMs = cursor.getLong(2),
                        playCount = cursor.getInt(3),
                        uniqueVideoCount = cursor.getInt(4),
                    )
                )
            }
        }
        return result
    }

    /** 視聴記録が存在する最小・最大日付範囲を返す。記録なしは null。 */
    fun getDateRange(): PlaybackStatsDateRange? {
        val sql = """
            SELECT MIN($COL_WATCH_DATE), MAX($COL_WATCH_DATE)
            FROM $TABLE_NAME
            WHERE $COL_WATCH_DURATION_MS > 0 OR $COL_PLAY_COUNT > 0
        """.trimIndent()
        return dbHelper.readableDatabase.rawQuery(sql, null).use { cursor ->
            if (!cursor.moveToFirst() || cursor.isNull(0) || cursor.isNull(1)) {
                null
            } else {
                val min = runCatching { LocalDate.parse(cursor.getString(0)) }.getOrNull()
                val max = runCatching { LocalDate.parse(cursor.getString(1)) }.getOrNull()
                if (min != null && max != null) PlaybackStatsDateRange(min, max) else null
            }
        }
    }

    /** 指定動画 ID 群について最初に視聴記録が残っている日付を返す。 */
    fun getFirstWatchedDates(videoIds: Collection<String>): Map<String, LocalDate> {
        val distinctIds = videoIds.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .toList()
        if (distinctIds.isEmpty()) return emptyMap()

        val result = LinkedHashMap<String, LocalDate>(distinctIds.size)
        distinctIds.chunked(SQL_IN_CLAUSE_CHUNK_SIZE).forEach { chunk ->
            val placeholders = chunk.joinToString(",") { "?" }
            val sql = """
                SELECT $COL_VIDEO_ID, MIN($COL_WATCH_DATE)
                FROM $TABLE_NAME
                WHERE $COL_VIDEO_ID IN ($placeholders)
                  AND ($COL_WATCH_DURATION_MS > 0 OR $COL_PLAY_COUNT > 0)
                GROUP BY $COL_VIDEO_ID
            """.trimIndent()
            dbHelper.readableDatabase.rawQuery(sql, chunk.toTypedArray()).use { cursor ->
                while (cursor.moveToNext()) {
                    val date = runCatching { LocalDate.parse(cursor.getString(1)) }.getOrNull() ?: continue
                    result[cursor.getString(0)] = date
                }
            }
        }
        return result
    }

    /** 動画メタデータを非破壊 upsert する。 */
    fun upsertVideoMeta(meta: PlaybackStatsVideoMeta) = videoMetaDao.upsertVideoMeta(meta)

    /** 複数動画メタデータを非破壊 upsert する。 */
    fun upsertVideoMetas(metas: List<PlaybackStatsVideoMeta>) = videoMetaDao.upsertVideoMetas(metas)

    /** 指定動画 ID 群の動画メタデータを取得する。 */
    fun getVideoMetas(videoIds: Collection<String>): Map<String, PlaybackStatsVideoMeta> =
        videoMetaDao.getVideoMetas(videoIds)

    /** バックアップ書き出し用に全動画メタデータを返す。 */
    fun getAllVideoMetasForBackup(): List<BackupPlaybackStatsVideoMetaDto> =
        videoMetaDao.getAllVideoMetasForBackup()

    /** 指定動画 ID 群の統計行と動画メタデータを同一トランザクションで削除し、統計削除行数を返す。 */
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
                PlaybackStatsVideoMetaDao.deleteByVideoIdsInTransaction(this, chunk)
            }
        }
        return deletedRows
    }

    /** バックアップ書き出し用に全統計行を日付・時間帯・動画 ID 昇順で返す。 */
    fun getAllForBackup(): List<BackupPlaybackStatsDto> {
        val result = mutableListOf<BackupPlaybackStatsDto>()
        val sql = """
            SELECT $COL_WATCH_DATE, $COL_WATCH_HOUR, $COL_VIDEO_ID, $COL_WATCH_DURATION_MS, $COL_PLAY_COUNT
            FROM $TABLE_NAME
            ORDER BY $COL_WATCH_DATE ASC, $COL_WATCH_HOUR ASC, $COL_VIDEO_ID ASC
        """.trimIndent()
        dbHelper.readableDatabase.rawQuery(sql, null).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(
                    BackupPlaybackStatsDto(
                        watchDate = cursor.getString(0),
                        videoId = cursor.getString(2),
                        watchDurationMs = cursor.getLong(3),
                        playCount = cursor.getInt(4),
                        watchHour = cursor.getInt(1),
                    )
                )
            }
        }
        return result
    }

    /** 統計テーブルと動画メタデータテーブルの全行を同一トランザクションで削除し、統計削除行数を返す。 */
    fun clearAll(): Int {
        var deletedRows = 0
        dbHelper.writableDatabase.transaction {
            deletedRows = delete(TABLE_NAME, null, null)
            PlaybackStatsVideoMetaDao.clearAllInTransaction(this)
        }
        return deletedRows
    }

    companion object {
        const val TABLE_NAME = "playback_stats_daily"
        const val COL_WATCH_DATE = "watch_date"
        const val COL_WATCH_HOUR = "watch_hour"
        const val COL_VIDEO_ID = "video_id"
        const val COL_WATCH_DURATION_MS = "watch_duration_ms"
        const val COL_PLAY_COUNT = "play_count"
        private const val SQL_IN_CLAUSE_CHUNK_SIZE = 500

        fun normalizeWatchHour(hour: Int): Int =
            if (hour in 0..23) hour else PLAYBACK_STATS_UNKNOWN_HOUR

        fun createTable(db: SQLiteDatabase) = createTableWithName(db, TABLE_NAME)

        private fun createTableWithName(db: SQLiteDatabase, tableName: String) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS $tableName (" +
                    "$COL_WATCH_DATE TEXT NOT NULL, " +
                    "$COL_WATCH_HOUR INTEGER NOT NULL DEFAULT $PLAYBACK_STATS_UNKNOWN_HOUR, " +
                    "$COL_VIDEO_ID TEXT NOT NULL, " +
                    "$COL_WATCH_DURATION_MS INTEGER NOT NULL DEFAULT 0, " +
                    "$COL_PLAY_COUNT INTEGER NOT NULL DEFAULT 0, " +
                    "PRIMARY KEY ($COL_WATCH_DATE, $COL_WATCH_HOUR, $COL_VIDEO_ID)" +
                    ")"
            )
        }

        /** v9 の `(watch_date, video_id)` データを `watch_hour = -1` として v10 スキーマへ無欠損移行する。 */
        fun migrateFromV9(db: SQLiteDatabase) {
            db.transaction {
                val tempTable = "${TABLE_NAME}_v10"
                execSQL("DROP TABLE IF EXISTS $tempTable")
                createTableWithName(this, tempTable)
                execSQL(
                    "INSERT INTO $tempTable " +
                        "($COL_WATCH_DATE, $COL_WATCH_HOUR, $COL_VIDEO_ID, $COL_WATCH_DURATION_MS, $COL_PLAY_COUNT) " +
                        "SELECT $COL_WATCH_DATE, $PLAYBACK_STATS_UNKNOWN_HOUR, $COL_VIDEO_ID, " +
                        "$COL_WATCH_DURATION_MS, $COL_PLAY_COUNT FROM $TABLE_NAME"
                )
                execSQL("DROP TABLE $TABLE_NAME")
                execSQL("ALTER TABLE $tempTable RENAME TO $TABLE_NAME")
                PlaybackStatsVideoMetaDao.createTable(this)
            }
        }
    }
}
