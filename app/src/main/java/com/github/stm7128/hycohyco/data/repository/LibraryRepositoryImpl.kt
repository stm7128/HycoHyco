package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.data.local.db.HycoDatabaseHelper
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
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.util.UUID

internal interface LibraryLocalDataSource {
    fun getAllWatchHistory(): List<WatchHistoryItem>
    fun getLastPosition(videoId: String): Long
    fun insertOrUpdateWatchProgress(item: WatchHistoryItem)
    fun deleteWatchHistory(videoId: String)
    fun deleteWatchHistories(videoIds: Collection<String>): Int
    fun clearWatchHistory()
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

private class HycoLibraryLocalDataSource(
    private val dbHelper: HycoDatabaseHelper,
) : LibraryLocalDataSource {
    override fun getAllWatchHistory() = dbHelper.getAllWatchHistory()
    override fun getLastPosition(videoId: String) = dbHelper.getLastPosition(videoId)
    override fun insertOrUpdateWatchProgress(item: WatchHistoryItem) = dbHelper.insertOrUpdateWatchProgress(item)
    override fun deleteWatchHistory(videoId: String) = dbHelper.deleteWatchHistory(videoId)
    override fun deleteWatchHistories(videoIds: Collection<String>) = dbHelper.dbDeleteWatchHistories(videoIds)
    override fun clearWatchHistory() = dbHelper.clearWatchHistory()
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

/**
 * SQLite ヘルパーを用いたライブラリ (履歴・プレイリスト・検索履歴) のリポジトリ実装
 */
class LibraryRepositoryImpl private constructor(
    private val dbHelper: LibraryLocalDataSource,
) : LibraryRepository {

    constructor(dbHelper: HycoDatabaseHelper) : this(HycoLibraryLocalDataSource(dbHelper))

    internal companion object {
        fun createForTesting(localDataSource: LibraryLocalDataSource): LibraryRepositoryImpl =
            LibraryRepositoryImpl(localDataSource)
    }

    // データの変更を購読者へ即座に通知するためのシグナル Flow
    private val historyUpdateSignal = MutableSharedFlow<Unit>(replay = 1).apply { tryEmit(Unit) }
    private val playlistUpdateSignal = MutableSharedFlow<Unit>(replay = 1).apply { tryEmit(Unit) }
    private val searchUpdateSignal = MutableSharedFlow<Unit>(replay = 1).apply { tryEmit(Unit) }

    // --- 視聴履歴 ---

    override fun getWatchHistory(): Flow<List<WatchHistoryItem>> = flow {
        historyUpdateSignal.collect {
            emit(dbHelper.getAllWatchHistory())
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun getLastPosition(videoId: String): Long = withContext(Dispatchers.IO) {
        dbHelper.getLastPosition(videoId)
    }

    override suspend fun saveWatchProgress(
        videoId: String,
        title: String,
        thumbnailUrl: String,
        durationMs: Long,
        positionMs: Long,
        ownerName: String
    ) = withContext(Dispatchers.IO) {
        val item = WatchHistoryItem(
            videoId = videoId,
            title = title,
            thumbnailUrl = thumbnailUrl,
            durationMs = durationMs,
            lastPositionMs = positionMs,
            lastWatchedAt = System.currentTimeMillis(),
            ownerName = ownerName
        )
        dbHelper.insertOrUpdateWatchProgress(item)
        historyUpdateSignal.emit(Unit)
    }

    override suspend fun deleteWatchHistory(videoId: String) = withContext(Dispatchers.IO) {
        dbHelper.deleteWatchHistory(videoId)
        historyUpdateSignal.emit(Unit)
    }

    override suspend fun deleteWatchHistories(videoIds: Collection<String>): Int = withContext(Dispatchers.IO) {
        val deleted = dbHelper.deleteWatchHistories(videoIds)
        if (deleted > 0) historyUpdateSignal.emit(Unit)
        deleted
    }

    override suspend fun clearAllWatchHistory() = withContext(Dispatchers.IO) {
        dbHelper.clearWatchHistory()
        historyUpdateSignal.emit(Unit)
    }

    // --- ローカルプレイリスト ---

    override fun getPlaylists(): Flow<List<LocalPlaylist>> = flow {
        playlistUpdateSignal.collect {
            emit(dbHelper.getAllPlaylists())
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun createPlaylist(title: String): String = withContext(Dispatchers.IO) {
        val id = UUID.randomUUID().toString()
        val playlist = LocalPlaylist(id = id, title = title.trim())
        dbHelper.insertPlaylist(playlist)
        playlistUpdateSignal.emit(Unit)
        id
    }

    override suspend fun deletePlaylist(playlistId: String) = withContext(Dispatchers.IO) {
        dbHelper.deletePlaylist(playlistId)
        playlistUpdateSignal.emit(Unit)
    }

    override suspend fun deletePlaylists(playlistIds: Collection<String>): Int = withContext(Dispatchers.IO) {
        val deleted = dbHelper.deletePlaylists(playlistIds)
        if (deleted > 0) playlistUpdateSignal.emit(Unit)
        deleted
    }

    override suspend fun renamePlaylist(playlistId: String, newTitle: String) = withContext(Dispatchers.IO) {
        val title = newTitle.trim()
        if (title.isEmpty()) return@withContext
        dbHelper.renamePlaylist(playlistId, title)
        playlistUpdateSignal.emit(Unit)
    }

    override suspend fun updatePlaylistOrder(playlistId: String, orderedVideoIds: List<String>) = withContext(Dispatchers.IO) {
        dbHelper.reorderPlaylistItems(playlistId, orderedVideoIds)
        playlistUpdateSignal.emit(Unit)
    }

    override fun getPlaylistVideos(playlistId: String): Flow<List<PlaylistVideoItem>> = flow {
        playlistUpdateSignal.collect {
            emit(dbHelper.getPlaylistVideos(playlistId))
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun addVideoToPlaylist(
        playlistId: String,
        videoId: String,
        title: String,
        thumbnailUrl: String,
        durationMs: Long,
        ownerName: String,
        viewCounter: Int,
        commentCounter: Int,
        likeCounter: Int,
        mylistCounter: Int
    ) = withContext(Dispatchers.IO) {
        dbHelper.appendOrUpdatePlaylistItem(
            playlistId = playlistId,
            videoId = videoId,
            title = title,
            thumbnailUrl = thumbnailUrl,
            durationMs = durationMs,
            ownerName = ownerName,
            viewCounter = viewCounter,
            commentCounter = commentCounter,
            likeCounter = likeCounter,
            mylistCounter = mylistCounter,
        )
        playlistUpdateSignal.emit(Unit)
    }

    override suspend fun removeVideoFromPlaylist(playlistId: String, videoId: String) = withContext(Dispatchers.IO) {
        dbHelper.deletePlaylistItem(playlistId, videoId)
        playlistUpdateSignal.emit(Unit)
    }

    override suspend fun removeVideosFromPlaylist(playlistId: String, videoIds: Collection<String>): Int = withContext(Dispatchers.IO) {
        val deleted = dbHelper.deletePlaylistItemsAndNormalize(playlistId, videoIds)
        if (deleted > 0) playlistUpdateSignal.emit(Unit)
        deleted
    }

    // --- 検索履歴 & ピン留めタグ ---

    override fun getSearchHistory(): Flow<List<SearchHistoryItem>> = flow {
        searchUpdateSignal.collect {
            emit(dbHelper.getAllSearchHistory())
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun recordSearch(keyword: String) = withContext(Dispatchers.IO) {
        val trimmed = keyword.trim()
        if (trimmed.isNotBlank()) {
            dbHelper.insertOrUpdateSearch(trimmed)
            searchUpdateSignal.emit(Unit)
        }
    }

    override suspend fun togglePinSearch(keyword: String) = withContext(Dispatchers.IO) {
        dbHelper.togglePinSearch(keyword)
        searchUpdateSignal.emit(Unit)
    }

    override suspend fun deleteSearch(keyword: String) = withContext(Dispatchers.IO) {
        dbHelper.deleteSearch(keyword)
        searchUpdateSignal.emit(Unit)
    }

    override suspend fun clearSearchHistory() = withContext(Dispatchers.IO) {
        dbHelper.clearSearchHistory()
        searchUpdateSignal.emit(Unit)
    }

    override suspend fun notifyDataChanged() {
        historyUpdateSignal.emit(Unit)
        playlistUpdateSignal.emit(Unit)
        searchUpdateSignal.emit(Unit)
    }
}
