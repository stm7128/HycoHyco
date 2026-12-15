package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.domain.model.ImportedWatchHistoryRecord
import com.github.stm7128.hycohyco.domain.model.LocalPlaylist
import com.github.stm7128.hycohyco.domain.model.PlaylistVideoItem
import com.github.stm7128.hycohyco.domain.model.SearchHistoryItem
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncInterval
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncState
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncStatus
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncSummary
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

internal class InMemoryWatchHistorySyncStorage : WatchHistorySyncStorage {
    val states = mutableMapOf<Long, WatchHistorySyncState>()
    val imported = mutableMapOf<Long, MutableMap<String, ImportedWatchHistoryRecord>>()

    override fun getSyncState(accountId: Long): WatchHistorySyncState =
        states[accountId] ?: WatchHistorySyncState(accountId = accountId)

    override fun updateSyncSettings(accountId: Long, interval: WatchHistorySyncInterval, wifiOnly: Boolean) {
        states[accountId] = getSyncState(accountId).copy(autoSyncInterval = interval, wifiOnly = wifiOnly)
    }

    override fun recordOutcomeWithoutAdvancingSuccess(accountId: Long, status: WatchHistorySyncStatus, message: String) {
        states[accountId] = getSyncState(accountId).copy(lastSyncStatus = status, lastSyncMessage = message)
    }

    override fun commitSyncBatch(
        accountId: Long,
        candidates: List<ImportedWatchHistoryRecord>,
        completedAllPages: Boolean,
        excludedCount: Int,
        duplicateCount: Int,
        nowMs: Long,
        incompleteMessage: String?,
    ): WatchHistorySyncSummary {
        val map = imported.getOrPut(accountId) { mutableMapOf() }
        var added = 0
        var updated = 0
        var unchanged = 0
        for (c in candidates) {
            val cur = map[c.videoId]
            when {
                cur == null -> { map[c.videoId] = c; added++ }
                cur.lastWatchedAt == c.lastWatchedAt && cur.lastPositionMs == c.lastPositionMs -> unchanged++
                else -> { map[c.videoId] = c; updated++ }
            }
        }
        val prev = getSyncState(accountId)
        val status = if (completedAllPages) WatchHistorySyncStatus.SUCCESS else WatchHistorySyncStatus.PARTIAL
        states[accountId] = prev.copy(
            lastSyncSuccessAt = if (completedAllPages) nowMs else prev.lastSyncSuccessAt,
            lastSyncStatus = status,
            initialImportCompleted = completedAllPages || prev.initialImportCompleted,
        )
        return WatchHistorySyncSummary(
            status = status,
            addedCount = added,
            updatedCount = updated,
            unchangedCount = unchanged,
            excludedCount = excludedCount,
            duplicateCount = duplicateCount,
            message = incompleteMessage ?: "ok",
        )
    }
}

internal class CountingSyncLibraryRepo : LibraryRepository {
    var notifyCount = 0
    override fun getWatchHistory(): Flow<List<WatchHistoryItem>> = emptyFlow()
    override suspend fun getLastPosition(videoId: String) = 0L
    override suspend fun saveWatchProgress(videoId: String, title: String, thumbnailUrl: String, durationMs: Long, positionMs: Long, ownerName: String) = Unit
    override suspend fun deleteWatchHistory(videoId: String) = Unit
    override suspend fun clearAllWatchHistory() = Unit
    override fun getPlaylists(): Flow<List<LocalPlaylist>> = emptyFlow()
    override suspend fun createPlaylist(title: String) = ""
    override suspend fun deletePlaylist(playlistId: String) = Unit
    override suspend fun renamePlaylist(playlistId: String, newTitle: String) = Unit
    override suspend fun updatePlaylistOrder(playlistId: String, orderedVideoIds: List<String>) = Unit
    override fun getPlaylistVideos(playlistId: String): Flow<List<PlaylistVideoItem>> = emptyFlow()
    override suspend fun addVideoToPlaylist(playlistId: String, videoId: String, title: String, thumbnailUrl: String, durationMs: Long, ownerName: String, viewCounter: Int, commentCounter: Int, likeCounter: Int, mylistCounter: Int) = Unit
    override suspend fun removeVideoFromPlaylist(playlistId: String, videoId: String) = Unit
    override fun getSearchHistory(): Flow<List<SearchHistoryItem>> = emptyFlow()
    override suspend fun recordSearch(keyword: String) = Unit
    override suspend fun togglePinSearch(keyword: String) = Unit
    override suspend fun deleteSearch(keyword: String) = Unit
    override suspend fun clearSearchHistory() = Unit
    override suspend fun notifyDataChanged() { notifyCount++ }
}
