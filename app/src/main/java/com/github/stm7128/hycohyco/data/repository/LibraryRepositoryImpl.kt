package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.data.local.db.HycoDatabaseHelper
import com.github.stm7128.hycohyco.domain.model.LocalPlaylist
import com.github.stm7128.hycohyco.domain.model.PlaylistVideoItem
import com.github.stm7128.hycohyco.domain.model.SearchHistoryItem
import com.github.stm7128.hycohyco.domain.model.WatchHistoryContentType
import com.github.stm7128.hycohyco.domain.model.WatchHistoryDeleteScope
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import com.github.stm7128.hycohyco.domain.repository.WatchHistoryLocalProgressStore
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * SQLite ヘルパーを用いたライブラリ (履歴・プレイリスト・検索履歴) のリポジトリ実装
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryRepositoryImpl private constructor(
    private val dbHelper: LibraryLocalDataSource,
    private val accountSessionTracker: AccountSessionTracker? = null,
    private val playbackStatsRecorder: PlaybackStatsRecorder? = null,
) : LibraryRepository, WatchHistoryLocalProgressStore {
    constructor(dbHelper: HycoDatabaseHelper, accountSessionTracker: AccountSessionTracker? = null, playbackStatsRecorder: PlaybackStatsRecorder? = null) :
        this(HycoLibraryLocalDataSource(dbHelper), accountSessionTracker, playbackStatsRecorder)

    internal companion object {
        fun createForTesting(localDataSource: LibraryLocalDataSource, accountSessionTracker: AccountSessionTracker? = null, playbackStatsRecorder: PlaybackStatsRecorder? = null): LibraryRepositoryImpl =
            LibraryRepositoryImpl(localDataSource, accountSessionTracker, playbackStatsRecorder)
    }

    // データの変更を購読者へ即座に通知するためのシグナル Flow
    private val historyUpdateSignal = MutableSharedFlow<Unit>(replay = 1).apply { tryEmit(Unit) }
    private val playlistUpdateSignal = MutableSharedFlow<Unit>(replay = 1).apply { tryEmit(Unit) }
    private val searchUpdateSignal = MutableSharedFlow<Unit>(replay = 1).apply { tryEmit(Unit) }

    private val activeAccountFlow: Flow<Long?> = accountSessionTracker?.state
        ?.map { state -> state.session.takeIf { it.isLoggedIn }?.userId }
        ?.distinctUntilChanged()
        ?: flowOf(null)

    private fun currentAccountId(): Long? =
        accountSessionTracker?.currentState?.session?.takeIf { it.isLoggedIn }?.userId

    private fun currentDeleteScope(): WatchHistoryDeleteScope {
        val state = accountSessionTracker?.currentState
        return WatchHistoryDeleteScope(
            accountId = state?.session?.takeIf { it.isLoggedIn }?.userId,
            sessionGeneration = state?.generation ?: 0L,
        )
    }

    private fun matchesDeleteScope(scope: WatchHistoryDeleteScope): Boolean {
        val tracker = accountSessionTracker ?: return true
        val state = tracker.currentState
        val currentId = state.session.takeIf { it.isLoggedIn }?.userId
        return currentId == scope.accountId && state.generation == scope.sessionGeneration
    }

    // --- 視聴履歴 ---

    override fun getWatchHistory(): Flow<List<WatchHistoryItem>> =
        combine(historyUpdateSignal, activeAccountFlow) { _, accountId -> accountId }
            .mapLatest { accountId -> dbHelper.getMergedWatchHistory(accountId) }
            .flowOn(Dispatchers.IO)

    override suspend fun getLastPosition(videoId: String): Long = withContext(Dispatchers.IO) {
        dbHelper.getMergedLastPosition(videoId, currentAccountId())
    }

    override suspend fun getLocalLastPosition(videoId: String): Long = withContext(Dispatchers.IO) {
        dbHelper.getLastPosition(videoId)
    }

    override suspend fun saveWatchProgress(
        videoId: String,
        title: String,
        thumbnailUrl: String,
        durationMs: Long,
        positionMs: Long,
        ownerName: String,
    ) = saveWatchProgressWithType(
        videoId = videoId,
        title = title,
        thumbnailUrl = thumbnailUrl,
        durationMs = durationMs,
        positionMs = positionMs,
        ownerName = ownerName,
        contentType = WatchHistoryContentType.UNKNOWN,
    )

    override suspend fun saveWatchProgressWithType(
        videoId: String,
        title: String,
        thumbnailUrl: String,
        durationMs: Long,
        positionMs: Long,
        ownerName: String,
        contentType: WatchHistoryContentType,
    ) = withContext(Dispatchers.IO) {
        val item = WatchHistoryItem(
            videoId = videoId,
            title = title,
            thumbnailUrl = thumbnailUrl,
            durationMs = durationMs,
            lastPositionMs = positionMs,
            lastWatchedAt = System.currentTimeMillis(),
            ownerName = ownerName,
            contentType = contentType,
        )
        dbHelper.insertOrUpdateWatchProgress(item)
        historyUpdateSignal.emit(Unit)
    }

    private suspend inline fun <T> runIfDeleteScopeMatches(
        scope: WatchHistoryDeleteScope,
        defaultValue: T,
        crossinline block: suspend () -> T,
    ): T {
        if (!matchesDeleteScope(scope)) return defaultValue
        return withContext(Dispatchers.IO) {
            if (!matchesDeleteScope(scope)) return@withContext defaultValue
            block()
        }
    }

    override suspend fun deleteWatchHistory(videoId: String) {
        deleteWatchHistoryForScope(videoId, currentDeleteScope())
    }

    override suspend fun deleteWatchHistoryForScope(videoId: String, scope: WatchHistoryDeleteScope): Boolean =
        deleteWatchHistoriesForScope(listOf(videoId), scope) > 0

    override suspend fun deleteWatchHistories(videoIds: Collection<String>): Int =
        deleteWatchHistoriesForScope(videoIds, currentDeleteScope())

    override suspend fun deleteWatchHistoriesForScope(videoIds: Collection<String>, scope: WatchHistoryDeleteScope): Int =
        runIfDeleteScopeMatches(scope, 0) {
            val deleted = dbHelper.deleteMergedWatchHistories(videoIds, scope.accountId)
            playbackStatsRecorder?.deleteStatsForVideoIds(videoIds)
            if (deleted > 0) historyUpdateSignal.emit(Unit)
            deleted
        }

    override suspend fun clearAllWatchHistory() {
        clearAllWatchHistoryForScope(currentDeleteScope())
    }

    override suspend fun clearAllWatchHistoryForScope(scope: WatchHistoryDeleteScope): Boolean =
        runIfDeleteScopeMatches(scope, false) {
            dbHelper.clearMergedWatchHistory(scope.accountId)
            playbackStatsRecorder?.clearAllStats()
            historyUpdateSignal.emit(Unit)
            true
        }

    override suspend fun clearImportedWatchHistory(accountId: Long, expectedSessionGeneration: Long?): Boolean {
        if (accountId <= 0L) return false
        val expectedGen = expectedSessionGeneration ?: accountSessionTracker?.currentState?.generation ?: 0L
        return runIfDeleteScopeMatches(WatchHistoryDeleteScope(accountId, expectedGen), false) {
            dbHelper.clearImportedWatchHistoryOnly(accountId)
            historyUpdateSignal.emit(Unit)
            true
        }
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
