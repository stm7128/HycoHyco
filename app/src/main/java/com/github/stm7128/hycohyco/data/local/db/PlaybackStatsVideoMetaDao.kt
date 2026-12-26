package com.github.stm7128.hycohyco.data.local.db

import android.database.sqlite.SQLiteDatabase
import androidx.core.database.sqlite.transaction
import com.github.stm7128.hycohyco.data.backup.BackupPlaybackStatsVideoMetaDto
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsVideoMeta

/**
 * 視聴統計の動画メタデータ (`playback_stats_video_meta`) を管理する SQLite DAO。
 * API 26 互換のため `INSERT OR IGNORE` + 非破壊 `UPDATE` を同一トランザクションで実行する。
 */
class PlaybackStatsVideoMetaDao(
    private val dbHelper: HycoDatabaseHelper,
) {
    /** 単件の動画メタデータを非破壊 upsert する。 */
    fun upsertVideoMeta(meta: PlaybackStatsVideoMeta) {
        if (meta.videoId.isBlank()) return
        dbHelper.writableDatabase.transaction {
            upsertInTransaction(this, meta, onlyWhenNewer = false)
        }
    }

    /** 複数の動画メタデータを単一トランザクションで非破壊 upsert する。 */
    fun upsertVideoMetas(metas: List<PlaybackStatsVideoMeta>) {
        if (metas.isEmpty()) return
        dbHelper.writableDatabase.transaction {
            metas.forEach { meta ->
                upsertInTransaction(this, meta, onlyWhenNewer = false)
            }
        }
    }

    /** 指定動画 ID 群の動画メタデータを取得する。 */
    fun getVideoMetas(videoIds: Collection<String>): Map<String, PlaybackStatsVideoMeta> {
        val distinctIds = videoIds.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .toList()
        if (distinctIds.isEmpty()) return emptyMap()

        val result = LinkedHashMap<String, PlaybackStatsVideoMeta>(distinctIds.size)
        distinctIds.chunked(SQL_IN_CLAUSE_CHUNK_SIZE).forEach { chunk ->
            val placeholders = chunk.joinToString(",") { "?" }
            val sql = """
                SELECT $COL_VIDEO_ID, $COL_TITLE, $COL_THUMBNAIL_URL, $COL_OWNER_ID,
                       $COL_OWNER_NAME, $COL_GENRE, $COL_TAGS, $COL_CONTENT_TYPE,
                       $COL_DURATION_SEC, $COL_UPDATED_AT
                FROM $TABLE_NAME
                WHERE $COL_VIDEO_ID IN ($placeholders)
            """.trimIndent()
            dbHelper.readableDatabase.rawQuery(sql, chunk.toTypedArray()).use { cursor ->
                while (cursor.moveToNext()) {
                    val meta = PlaybackStatsVideoMeta(
                        videoId = cursor.getString(0),
                        title = cursor.getString(1),
                        thumbnailUrl = cursor.getString(2),
                        ownerId = cursor.getLong(3),
                        ownerName = cursor.getString(4),
                        genre = cursor.getString(5),
                        tags = decodeTags(cursor.getString(6)),
                        contentType = cursor.getString(7),
                        durationSec = cursor.getLong(8),
                        updatedAt = cursor.getLong(9),
                    )
                    result[meta.videoId] = meta
                }
            }
        }
        return result
    }

    /** バックアップ書き出し用に全動画メタデータを動画 ID 昇順で返す。 */
    fun getAllVideoMetasForBackup(): List<BackupPlaybackStatsVideoMetaDto> {
        val result = mutableListOf<BackupPlaybackStatsVideoMetaDto>()
        val sql = """
            SELECT $COL_VIDEO_ID, $COL_TITLE, $COL_THUMBNAIL_URL, $COL_OWNER_ID,
                   $COL_OWNER_NAME, $COL_GENRE, $COL_TAGS, $COL_CONTENT_TYPE,
                   $COL_DURATION_SEC, $COL_UPDATED_AT
            FROM $TABLE_NAME
            ORDER BY $COL_VIDEO_ID ASC
        """.trimIndent()
        dbHelper.readableDatabase.rawQuery(sql, null).use { cursor ->
            while (cursor.moveToNext()) {
                result.add(
                    BackupPlaybackStatsVideoMetaDto(
                        videoId = cursor.getString(0),
                        title = cursor.getString(1),
                        thumbnailUrl = cursor.getString(2),
                        ownerId = cursor.getLong(3),
                        ownerName = cursor.getString(4),
                        genre = cursor.getString(5),
                        tags = decodeTags(cursor.getString(6)),
                        contentType = cursor.getString(7),
                        durationSec = cursor.getLong(8),
                        updatedAt = cursor.getLong(9),
                    )
                )
            }
        }
        return result
    }

    companion object {
        const val TABLE_NAME = "playback_stats_video_meta"
        const val COL_VIDEO_ID = "video_id"
        const val COL_TITLE = "title"
        const val COL_THUMBNAIL_URL = "thumbnail_url"
        const val COL_OWNER_ID = "owner_id"
        const val COL_OWNER_NAME = "owner_name"
        const val COL_GENRE = "genre"
        const val COL_TAGS = "tags"
        const val COL_CONTENT_TYPE = "content_type"
        const val COL_DURATION_SEC = "duration_sec"
        const val COL_UPDATED_AT = "updated_at"
        const val MAX_META_TAGS = 20
        private const val SQL_IN_CLAUSE_CHUNK_SIZE = 500

        fun createTable(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS $TABLE_NAME (" +
                    "$COL_VIDEO_ID TEXT PRIMARY KEY, " +
                    "$COL_TITLE TEXT NOT NULL DEFAULT '', " +
                    "$COL_THUMBNAIL_URL TEXT NOT NULL DEFAULT '', " +
                    "$COL_OWNER_ID INTEGER NOT NULL DEFAULT 0, " +
                    "$COL_OWNER_NAME TEXT NOT NULL DEFAULT '', " +
                    "$COL_GENRE TEXT NOT NULL DEFAULT '', " +
                    "$COL_TAGS TEXT NOT NULL DEFAULT '', " +
                    "$COL_CONTENT_TYPE TEXT NOT NULL DEFAULT 'long', " +
                    "$COL_DURATION_SEC INTEGER NOT NULL DEFAULT 0, " +
                    "$COL_UPDATED_AT INTEGER NOT NULL DEFAULT 0" +
                    ")"
            )
        }

        /**
         * トランザクション内で動画メタデータを非破壊 upsert する。
         * `onlyWhenNewer = true` の場合はバックアップ復元向けに、`updated_at` が既存以上なら非空値で更新し、
         * 古い場合は既存の非空値を維持したまま空・0 項目のみ補完する。
         */
        internal fun upsertInTransaction(
            db: SQLiteDatabase,
            meta: PlaybackStatsVideoMeta,
            onlyWhenNewer: Boolean = false,
        ) {
            val videoId = meta.videoId.trim()
            if (videoId.isEmpty()) return
            val safeTitle = meta.title.trim()
            val safeThumb = meta.thumbnailUrl.trim()
            val safeOwnerId = meta.ownerId.coerceAtLeast(0L)
            val safeOwnerName = meta.ownerName.trim()
            val safeGenre = meta.genre.trim()
            val safeTags = encodeTags(meta.tags)
            val safeContentType = if (meta.contentType.equals("short", ignoreCase = true)) "short" else "long"
            val safeDurationSec = meta.durationSec.coerceAtLeast(0L)
            val safeUpdatedAt = meta.updatedAt.coerceAtLeast(0L)

            db.execSQL(
                "INSERT OR IGNORE INTO $TABLE_NAME ($COL_VIDEO_ID, $COL_CONTENT_TYPE) VALUES (?, 'long')",
                arrayOf<Any>(videoId),
            )
            if (onlyWhenNewer) {
                db.execSQL(
                    """
                    UPDATE $TABLE_NAME
                    SET $COL_TITLE = CASE WHEN ? != '' AND ($COL_UPDATED_AT <= ? OR $COL_TITLE = '') THEN ? ELSE $COL_TITLE END,
                        $COL_THUMBNAIL_URL = CASE WHEN ? != '' AND ($COL_UPDATED_AT <= ? OR $COL_THUMBNAIL_URL = '') THEN ? ELSE $COL_THUMBNAIL_URL END,
                        $COL_OWNER_ID = CASE WHEN ? > 0 AND ($COL_UPDATED_AT <= ? OR $COL_OWNER_ID = 0) THEN ? ELSE $COL_OWNER_ID END,
                        $COL_OWNER_NAME = CASE WHEN ? != '' AND ($COL_UPDATED_AT <= ? OR $COL_OWNER_NAME = '') THEN ? ELSE $COL_OWNER_NAME END,
                        $COL_GENRE = CASE WHEN ? != '' AND ($COL_UPDATED_AT <= ? OR $COL_GENRE = '') THEN ? ELSE $COL_GENRE END,
                        $COL_TAGS = CASE WHEN ? != '' AND ($COL_UPDATED_AT <= ? OR $COL_TAGS = '') THEN ? ELSE $COL_TAGS END,
                        $COL_CONTENT_TYPE = CASE WHEN ? = 'short' OR $COL_CONTENT_TYPE = '' THEN ? ELSE $COL_CONTENT_TYPE END,
                        $COL_DURATION_SEC = CASE WHEN ? > 0 AND ($COL_UPDATED_AT <= ? OR $COL_DURATION_SEC = 0) THEN ? ELSE $COL_DURATION_SEC END,
                        $COL_UPDATED_AT = CASE WHEN ? > $COL_UPDATED_AT THEN ? ELSE $COL_UPDATED_AT END
                    WHERE $COL_VIDEO_ID = ?
                    """.trimIndent(),
                    arrayOf<Any>(
                        safeTitle, safeUpdatedAt, safeTitle,
                        safeThumb, safeUpdatedAt, safeThumb,
                        safeOwnerId, safeUpdatedAt, safeOwnerId,
                        safeOwnerName, safeUpdatedAt, safeOwnerName,
                        safeGenre, safeUpdatedAt, safeGenre,
                        safeTags, safeUpdatedAt, safeTags,
                        safeContentType, safeContentType,
                        safeDurationSec, safeUpdatedAt, safeDurationSec,
                        safeUpdatedAt, safeUpdatedAt,
                        videoId,
                    ),
                )
            } else {
                db.execSQL(
                    """
                    UPDATE $TABLE_NAME
                    SET $COL_TITLE = CASE WHEN ? != '' THEN ? ELSE $COL_TITLE END,
                        $COL_THUMBNAIL_URL = CASE WHEN ? != '' THEN ? ELSE $COL_THUMBNAIL_URL END,
                        $COL_OWNER_ID = CASE WHEN ? > 0 THEN ? ELSE $COL_OWNER_ID END,
                        $COL_OWNER_NAME = CASE WHEN ? != '' THEN ? ELSE $COL_OWNER_NAME END,
                        $COL_GENRE = CASE WHEN ? != '' THEN ? ELSE $COL_GENRE END,
                        $COL_TAGS = CASE WHEN ? != '' THEN ? ELSE $COL_TAGS END,
                        $COL_CONTENT_TYPE = CASE WHEN ? = 'short' OR $COL_CONTENT_TYPE = '' THEN ? ELSE $COL_CONTENT_TYPE END,
                        $COL_DURATION_SEC = CASE WHEN ? > 0 THEN ? ELSE $COL_DURATION_SEC END,
                        $COL_UPDATED_AT = CASE WHEN ? > $COL_UPDATED_AT THEN ? ELSE $COL_UPDATED_AT END
                    WHERE $COL_VIDEO_ID = ?
                    """.trimIndent(),
                    arrayOf<Any>(
                        safeTitle, safeTitle,
                        safeThumb, safeThumb,
                        safeOwnerId, safeOwnerId,
                        safeOwnerName, safeOwnerName,
                        safeGenre, safeGenre,
                        safeTags, safeTags,
                        safeContentType, safeContentType,
                        safeDurationSec, safeDurationSec,
                        safeUpdatedAt, safeUpdatedAt,
                        videoId,
                    ),
                )
            }
        }

        internal fun deleteByVideoIdsInTransaction(db: SQLiteDatabase, idsChunk: List<String>): Int {
            if (idsChunk.isEmpty()) return 0
            val placeholders = idsChunk.joinToString(",") { "?" }
            return db.delete(TABLE_NAME, "$COL_VIDEO_ID IN ($placeholders)", idsChunk.toTypedArray())
        }

        internal fun clearAllInTransaction(db: SQLiteDatabase): Int = db.delete(TABLE_NAME, null, null)

        internal fun encodeTags(tags: List<String>): String =
            tags.asSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .take(MAX_META_TAGS)
                .joinToString("\n")

        internal fun decodeTags(raw: String): List<String> {
            if (raw.isBlank()) return emptyList()
            return raw.split('\n')
                .asSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .take(MAX_META_TAGS)
                .toList()
        }
    }
}
