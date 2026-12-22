package com.github.stm7128.hycohyco.data.repository

import androidx.core.database.sqlite.transaction
import com.github.stm7128.hycohyco.data.local.db.HycoDatabaseHelper
import com.github.stm7128.hycohyco.data.local.db.PlaybackStatsDao
import com.github.stm7128.hycohyco.data.local.db.WatchHistorySyncDao
import com.github.stm7128.hycohyco.data.local.db.appendOrUpdatePlaylistItem
import com.github.stm7128.hycohyco.data.local.db.deletePlaylistItemsAndNormalize
import com.github.stm7128.hycohyco.data.local.db.deletePlaylists as dbDeletePlaylists
import com.github.stm7128.hycohyco.data.local.db.deleteWatchHistories as dbDeleteWatchHistories
import com.github.stm7128.hycohyco.data.local.db.renamePlaylist
import com.github.stm7128.hycohyco.data.local.db.reorderPlaylistItems
import com.github.stm7128.hycohyco.domain.model.LocalPlaylist
import com.github.stm7128.hycohyco.domain.model.PlaylistVideoItem
import com.github.stm7128.hycohyco.domain.model.SearchHistoryItem
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem

internal interface LibraryLocalDataSource {
    fun getAllWatchHistory(): List<WatchHistoryItem>
    fun getLastPosition(videoId: String): Long
    fun getMergedWatchHistory(accountId: Long?): List<WatchHistoryItem> = getAllWatchHistory()
    fun getMergedLastPosition(videoId: String, accountId: Long?): Long = getLastPosition(videoId)
    fun insertOrUpdateWatchProgress(item: WatchHistoryItem)
    fun deleteWatchHistory(videoId: String)
    fun deleteWatchHistories(videoIds: Collection<String>): Int
    fun deleteMergedWatchHistories(videoIds: Collection<String>, accountId: Long?): Int = deleteWatchHistories(videoIds)
    fun deleteMergedWatchHistoriesAndStats(videoIds: Collection<String>, accountId: Long?): Int =
        deleteMergedWatchHistories(videoIds, accountId)
    fun clearWatchHistory()
    fun clearMergedWatchHistory(accountId: Long?) = clearWatchHistory()
    fun clearMergedWatchHistoryAndStats(accountId: Long?): Int {
        clearMergedWatchHistory(accountId)
        return 0
    }
    fun clearImportedWatchHistoryOnly(accountId: Long) {}
    fun getAllPlaylists(): List<LocalPlaylist>
    fun insertPlaylist(playlist: LocalPlaylist)
    fun deletePlaylist(playlistId: String)
    fun deletePlaylists(playlistIds: Collection<String>): Int
    fun renamePlaylist(playlistId: String, title: String)
    fun reorderPlaylistItems(playlistId: String, orderedVideoIds: List<String>)
    fun getPlaylistVideos(playlistId: String): List<PlaylistVideoItem>
    fun appendOrUpdatePlaylistItem(
        playlistId: String,
        videoId: String,
        title: String,
        thumbnailUrl: String,
        durationMs: Long,
        ownerName: String,
        viewCounter: Int,
        commentCounter: Int,
        likeCounter: Int,
        mylistCounter: Int,
    ): PlaylistVideoItem
    fun deletePlaylistItem(playlistId: String, videoId: String)
    fun deletePlaylistItemsAndNormalize(playlistId: String, videoIds: Collection<String>): Int
    fun getAllSearchHistory(): List<SearchHistoryItem>
    fun insertOrUpdateSearch(keyword: String)
    fun togglePinSearch(keyword: String)
    fun deleteSearch(keyword: String)
    fun clearSearchHistory()
}

internal class HycoLibraryLocalDataSource(
    private val dbHelper: HycoDatabaseHelper,
) : LibraryLocalDataSource {
    private val syncDao = WatchHistorySyncDao(dbHelper)
    private val playbackStatsDao = PlaybackStatsDao(dbHelper)

    override fun getAllWatchHistory() = dbHelper.getAllWatchHistory()
    override fun getLastPosition(videoId: String) = dbHelper.getLastPosition(videoId)
    override fun getMergedWatchHistory(accountId: Long?) = syncDao.getMergedWatchHistory(accountId)
    override fun getMergedLastPosition(videoId: String, accountId: Long?) = syncDao.getMergedLastPosition(videoId, accountId)
    override fun insertOrUpdateWatchProgress(item: WatchHistoryItem) = dbHelper.insertOrUpdateWatchProgress(item)
    override fun deleteWatchHistory(videoId: String) = dbHelper.deleteWatchHistory(videoId)
    override fun deleteWatchHistories(videoIds: Collection<String>) = dbHelper.dbDeleteWatchHistories(videoIds)
    override fun deleteMergedWatchHistories(videoIds: Collection<String>, accountId: Long?) = syncDao.deleteMergedWatchHistories(videoIds, accountId)
    override fun deleteMergedWatchHistoriesAndStats(videoIds: Collection<String>, accountId: Long?): Int {
        val normalizedIds = videoIds.asSequence().map { it.trim() }.filter { it.isNotEmpty() }.distinct().toList()
        if (normalizedIds.isEmpty()) return 0
        return dbHelper.writableDatabase.transaction {
            val deleted = syncDao.deleteMergedWatchHistories(normalizedIds, accountId)
            playbackStatsDao.deleteByVideoIds(normalizedIds)
            deleted
        }
    }
    override fun clearWatchHistory() = dbHelper.clearWatchHistory()
    override fun clearMergedWatchHistory(accountId: Long?) = syncDao.clearMergedWatchHistory(accountId)
    override fun clearMergedWatchHistoryAndStats(accountId: Long?): Int =
        dbHelper.writableDatabase.transaction {
            syncDao.clearMergedWatchHistory(accountId)
            playbackStatsDao.clearAll()
        }
    override fun clearImportedWatchHistoryOnly(accountId: Long) = syncDao.clearImportedWatchHistoryOnly(accountId)
    override fun getAllPlaylists() = dbHelper.getAllPlaylists()
    override fun insertPlaylist(playlist: LocalPlaylist) = dbHelper.insertPlaylist(playlist)
    override fun deletePlaylist(playlistId: String) = dbHelper.deletePlaylist(playlistId)
    override fun deletePlaylists(playlistIds: Collection<String>) = dbHelper.dbDeletePlaylists(playlistIds)
    override fun renamePlaylist(playlistId: String, title: String) = dbHelper.renamePlaylist(playlistId, title)
    override fun reorderPlaylistItems(playlistId: String, orderedVideoIds: List<String>) = dbHelper.reorderPlaylistItems(playlistId, orderedVideoIds)
    override fun getPlaylistVideos(playlistId: String) = dbHelper.getPlaylistVideos(playlistId)
    override fun appendOrUpdatePlaylistItem(
        playlistId: String,
        videoId: String,
        title: String,
        thumbnailUrl: String,
        durationMs: Long,
        ownerName: String,
        viewCounter: Int,
        commentCounter: Int,
        likeCounter: Int,
        mylistCounter: Int,
    ) = dbHelper.appendOrUpdatePlaylistItem(playlistId, videoId, title, thumbnailUrl, durationMs, ownerName, viewCounter, commentCounter, likeCounter, mylistCounter)
    override fun deletePlaylistItem(playlistId: String, videoId: String) = dbHelper.deletePlaylistItem(playlistId, videoId)
    override fun deletePlaylistItemsAndNormalize(playlistId: String, videoIds: Collection<String>) =
        dbHelper.deletePlaylistItemsAndNormalize(playlistId, videoIds)
    override fun getAllSearchHistory() = dbHelper.getAllSearchHistory()
    override fun insertOrUpdateSearch(keyword: String) = dbHelper.insertOrUpdateSearch(keyword)
    override fun togglePinSearch(keyword: String) = dbHelper.togglePinSearch(keyword)
    override fun deleteSearch(keyword: String) = dbHelper.deleteSearch(keyword)
    override fun clearSearchHistory() = dbHelper.clearSearchHistory()
}
