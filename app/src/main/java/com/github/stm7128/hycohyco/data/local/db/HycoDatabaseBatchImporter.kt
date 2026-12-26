package com.github.stm7128.hycohyco.data.local.db

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.core.database.sqlite.transaction
import com.github.stm7128.hycohyco.data.backup.BackupPlaybackStatsDto
import com.github.stm7128.hycohyco.data.backup.BackupPlaybackStatsVideoMetaDto
import com.github.stm7128.hycohyco.data.backup.BackupPlaylistDto
import com.github.stm7128.hycohyco.data.backup.BackupPlaylistItemDto
import com.github.stm7128.hycohyco.data.backup.BackupSearchHistoryDto
import com.github.stm7128.hycohyco.data.backup.BackupWatchHistoryDto
import com.github.stm7128.hycohyco.domain.model.PLAYBACK_STATS_UNKNOWN_HOUR
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsVideoMeta
import com.github.stm7128.hycohyco.domain.model.PlaylistVideoItem
import com.github.stm7128.hycohyco.domain.model.WatchHistoryContentType
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem
import java.nio.ByteBuffer
import java.security.MessageDigest

internal const val LEGACY_PLAYLIST_ID_PREFIX = "legacy-pl-"

/** バックアップのプレイリスト・両履歴・再生統計をまとめて復元する。 */
internal fun HycoDatabaseHelper.importLibraryBackup(
    playlists: List<BackupPlaylistDto>,
    watchHistory: List<BackupWatchHistoryDto>,
    searchHistory: List<BackupSearchHistoryDto>,
    playbackStats: List<BackupPlaybackStatsDto> = emptyList(),
    playbackStatsVideoMeta: List<BackupPlaybackStatsVideoMetaDto> = emptyList(),
) {
    if (playlists.isEmpty() && watchHistory.isEmpty() && searchHistory.isEmpty() &&
        playbackStats.isEmpty() && playbackStatsVideoMeta.isEmpty()
    ) return
    writableDatabase.transaction {
        importPlaylistsBatch(playlists)
        importWatchHistoryBatch(watchHistory)
        importSearchHistoryBatch(searchHistory)
        importPlaybackStatsBatch(playbackStats)
        importPlaybackStatsVideoMetaBatch(playbackStatsVideoMeta)
    }
}

/**
 * ID 省略の旧形式プレイリストに対して決定的な SHA-256 代替 ID を生成し、
 * 同一バックアップ内で衝突・重複する場合は出現順サフィックスで一意化する。
 */
internal fun assignDeterministicImportPlaylistIds(playlists: List<BackupPlaylistDto>): List<String> {
    val usedIds = HashSet<String>()
    playlists.forEach { if (it.id.isNotBlank()) usedIds.add(it.id) }
    val baseCounts = HashMap<String, Int>()
    return playlists.map { playlist ->
        if (playlist.id.isNotBlank()) {
            playlist.id
        } else {
            val baseId = buildLegacyPlaylistBaseId(playlist)
            var occurrence = (baseCounts[baseId] ?: 0) + 1
            var candidate = if (occurrence == 1) baseId else "$baseId-$occurrence"
            while (!usedIds.add(candidate)) {
                occurrence++
                candidate = "$baseId-$occurrence"
            }
            baseCounts[baseId] = occurrence
            candidate
        }
    }
}

internal fun mergeNormalizedPlaylistItems(
    existingLocalItems: List<BackupPlaylistItemDto>,
    incomingBackupItems: List<BackupPlaylistItemDto>,
): List<BackupPlaylistItemDto> {
    val normalizedBackup = deduplicateAndSortBackupItems(incomingBackupItems)
    val backupVideoIds = normalizedBackup.mapTo(HashSet()) { it.videoId }
    val preservedLocalTail = existingLocalItems.filter { it.videoId.isNotBlank() && it.videoId !in backupVideoIds }
    return (normalizedBackup + preservedLocalTail).mapIndexed { index, item ->
        item.copy(orderIndex = index)
    }
}

private fun deduplicateAndSortBackupItems(items: List<BackupPlaylistItemDto>): List<BackupPlaylistItemDto> {
    val ordered = items.withIndex()
        .filter { it.value.videoId.isNotBlank() }
        .sortedWith(compareBy({ it.value.orderIndex }, { it.index }))
    val seen = HashSet<String>()
    val result = ArrayList<BackupPlaylistItemDto>(ordered.size)
    for (entry in ordered) {
        if (seen.add(entry.value.videoId)) {
            result.add(entry.value)
        }
    }
    return result
}

private fun buildLegacyPlaylistBaseId(playlist: BackupPlaylistDto): String {
    val digest = MessageDigest.getInstance("SHA-256")
    fun putString(value: String) {
        val bytes = value.encodeToByteArray()
        digest.update(ByteBuffer.allocate(Int.SIZE_BYTES).putInt(bytes.size).array())
        digest.update(bytes)
    }
    putString(playlist.title)
    digest.update(ByteBuffer.allocate(Long.SIZE_BYTES).putLong(playlist.createdAt).array())
    val videoIds = playlist.items.map { it.videoId }.filter { it.isNotBlank() }
    digest.update(ByteBuffer.allocate(Int.SIZE_BYTES).putInt(videoIds.size).array())
    videoIds.forEach(::putString)
    val hex = digest.digest().take(16).joinToString("") { "%02x".format(it) }
    return "$LEGACY_PLAYLIST_ID_PREFIX$hex"
}

private fun SQLiteDatabase.importWatchHistoryBatch(items: List<BackupWatchHistoryDto>) {
    val values = ContentValues()
    for (item in items) {
        if (item.videoId.isBlank()) continue
        val historyItem = WatchHistoryItem(
            videoId = item.videoId,
            title = item.title,
            thumbnailUrl = item.thumbnailUrl,
            durationMs = item.durationMs,
            lastPositionMs = item.lastPositionMs,
            lastWatchedAt = if (item.lastWatchedAt > 0L) item.lastWatchedAt else System.currentTimeMillis(),
            ownerName = item.ownerName,
            viewCounter = item.viewCounter,
            commentCounter = item.commentCounter,
            likeCounter = item.likeCounter,
            mylistCounter = item.mylistCounter,
            contentType = WatchHistoryContentType.fromName(item.contentType),
        )
        historyItem.toContentValues(values)
        WatchHistorySyncSchema.preserveLocalWatchHistoryMetadata(
            db = this,
            item = historyItem,
            values = values,
        )
        insertWithOnConflict(HycoDatabaseHelper.TABLE_WATCH_HISTORY, null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }
}

private fun SQLiteDatabase.importPlaylistsBatch(playlists: List<BackupPlaylistDto>) {
    val assignedIds = assignDeterministicImportPlaylistIds(playlists)
    val groupedById = linkedMapOf<String, BackupPlaylistDto>()
    playlists.forEachIndexed { index, pl ->
        val playlistId = assignedIds[index]
        val existing = groupedById[playlistId]
        groupedById[playlistId] = if (existing == null) {
            pl.copy(id = playlistId)
        } else {
            existing.copy(
                title = pl.title,
                createdAt = pl.createdAt.takeIf { it > 0L } ?: existing.createdAt,
                updatedAt = pl.updatedAt.takeIf { it > 0L } ?: existing.updatedAt,
                items = existing.items + pl.items,
            )
        }
    }

    val pValues = ContentValues()
    val itemValues = ContentValues()
    val now = System.currentTimeMillis()
    for ((playlistId, pl) in groupedById) {
        val existingCreatedAt = readPlaylistCreatedAt(playlistId)
        val existingItems = readPlaylistItemsForMerge(playlistId)
        val mergedItems = mergeNormalizedPlaylistItems(existingItems, pl.items)

        pValues.clear()
        pValues.put("id", playlistId)
        pValues.put("title", pl.title)
        pValues.put("created_at", pl.createdAt.takeIf { it > 0L } ?: existingCreatedAt ?: now)
        pValues.put("updated_at", pl.updatedAt.takeIf { it > 0L } ?: now)
        insertWithOnConflict(HycoDatabaseHelper.TABLE_PLAYLISTS, null, pValues, SQLiteDatabase.CONFLICT_REPLACE)

        delete(HycoDatabaseHelper.TABLE_PLAYLIST_ITEMS, "playlist_id = ?", arrayOf(playlistId))
        for (item in mergedItems) {
            PlaylistVideoItem(
                playlistId = playlistId,
                videoId = item.videoId,
                title = item.title,
                thumbnailUrl = item.thumbnailUrl,
                durationMs = item.durationMs,
                orderIndex = item.orderIndex,
                addedAt = if (item.addedAt > 0L) item.addedAt else now,
                ownerName = item.ownerName,
                viewCounter = item.viewCounter,
                commentCounter = item.commentCounter,
                likeCounter = item.likeCounter,
                mylistCounter = item.mylistCounter,
            ).toContentValues(itemValues)
            insertWithOnConflict(HycoDatabaseHelper.TABLE_PLAYLIST_ITEMS, null, itemValues, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }
}

private fun SQLiteDatabase.readPlaylistCreatedAt(playlistId: String): Long? = query(
    HycoDatabaseHelper.TABLE_PLAYLISTS,
    arrayOf("created_at"),
    "id = ?",
    arrayOf(playlistId),
    null,
    null,
    null,
).use { if (it.moveToFirst()) it.getLong(0) else null }

private fun SQLiteDatabase.readPlaylistItemsForMerge(playlistId: String): List<BackupPlaylistItemDto> {
    val result = mutableListOf<BackupPlaylistItemDto>()
    query(
        HycoDatabaseHelper.TABLE_PLAYLIST_ITEMS,
        null,
        "playlist_id = ?",
        arrayOf(playlistId),
        null,
        null,
        "order_index ASC, added_at ASC",
    ).use { c ->
        val columns = PlaylistItemCursorColumns(c)
        while (c.moveToNext()) {
            val row = columns.read(c)
            result.add(
                BackupPlaylistItemDto(
                    videoId = row.videoId,
                    title = row.title,
                    thumbnailUrl = row.thumbnailUrl,
                    durationMs = row.durationMs,
                    orderIndex = row.orderIndex,
                    addedAt = row.addedAt,
                    ownerName = row.ownerName,
                    viewCounter = row.viewCounter,
                    commentCounter = row.commentCounter,
                    likeCounter = row.likeCounter,
                    mylistCounter = row.mylistCounter,
                )
            )
        }
    }
    return result
}

private fun SQLiteDatabase.importSearchHistoryBatch(items: List<BackupSearchHistoryDto>) {
    val values = ContentValues()
    val now = System.currentTimeMillis()
    for (item in items) {
        if (item.keyword.isBlank()) continue
        values.clear()
        values.put("keyword", item.keyword)
        values.put("is_pinned", if (item.isPinned) 1 else 0)
        values.put("searched_at", if (item.searchedAt > 0L) item.searchedAt else now)
        insertWithOnConflict(HycoDatabaseHelper.TABLE_SEARCH_HISTORY, null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }
}

private fun SQLiteDatabase.importPlaybackStatsBatch(items: List<BackupPlaybackStatsDto>) {
    for (item in items) {
        val dateText = item.watchDate.trim()
        val videoId = item.videoId.trim()
        val durationMs = item.watchDurationMs.coerceAtLeast(0L)
        val playCount = item.playCount.coerceAtLeast(0)
        if (item.watchHour !in PLAYBACK_STATS_UNKNOWN_HOUR..23) continue
        if (dateText.isEmpty() || videoId.isEmpty() || (durationMs == 0L && playCount == 0)) continue
        // API 26 以降の旧 SQLite 互換のため ON CONFLICT DO UPDATE は使わず、
        // 同一トランザクション内で INSERT OR IGNORE と MAX 統合 UPDATE を実行する。
        execSQL(
            "INSERT OR IGNORE INTO ${PlaybackStatsDao.TABLE_NAME} " +
                "(${PlaybackStatsDao.COL_WATCH_DATE}, ${PlaybackStatsDao.COL_WATCH_HOUR}, ${PlaybackStatsDao.COL_VIDEO_ID}, " +
                "${PlaybackStatsDao.COL_WATCH_DURATION_MS}, ${PlaybackStatsDao.COL_PLAY_COUNT}) " +
                "VALUES (?, ?, ?, 0, 0)",
            arrayOf<Any>(dateText, item.watchHour, videoId),
        )
        execSQL(
            "UPDATE ${PlaybackStatsDao.TABLE_NAME} " +
                "SET ${PlaybackStatsDao.COL_WATCH_DURATION_MS} = MAX(${PlaybackStatsDao.COL_WATCH_DURATION_MS}, ?), " +
                "${PlaybackStatsDao.COL_PLAY_COUNT} = MAX(${PlaybackStatsDao.COL_PLAY_COUNT}, ?) " +
                "WHERE ${PlaybackStatsDao.COL_WATCH_DATE} = ? AND ${PlaybackStatsDao.COL_WATCH_HOUR} = ? AND ${PlaybackStatsDao.COL_VIDEO_ID} = ?",
            arrayOf<Any>(durationMs, playCount, dateText, item.watchHour, videoId),
        )
    }
}

private fun SQLiteDatabase.importPlaybackStatsVideoMetaBatch(items: List<BackupPlaybackStatsVideoMetaDto>) {
    for (item in items) {
        val videoId = item.videoId.trim()
        if (videoId.isEmpty()) continue
        PlaybackStatsVideoMetaDao.upsertInTransaction(
            db = this,
            meta = PlaybackStatsVideoMeta(
                videoId = videoId,
                title = item.title,
                thumbnailUrl = item.thumbnailUrl,
                ownerId = item.ownerId,
                ownerName = item.ownerName,
                genre = item.genre,
                tags = item.tags,
                contentType = item.contentType,
                durationSec = item.durationSec,
                updatedAt = item.updatedAt,
            ),
            onlyWhenNewer = true,
        )
    }
}
