package com.github.stm7128.hycohyco.di

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.github.stm7128.hycohyco.data.diagnostics.CrashDiagnosticsSnapshot
import com.github.stm7128.hycohyco.data.diagnostics.CrashDiagnosticsStore
import com.github.stm7128.hycohyco.data.diagnostics.CrashRecordReadResult
import com.github.stm7128.hycohyco.data.repository.LibraryLocalDataSource
import com.github.stm7128.hycohyco.domain.model.*
import com.github.stm7128.hycohyco.domain.repository.WatchHistorySyncRepository
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import java.lang.reflect.Proxy

internal class EmptyLibraryLocalDataSource : LibraryLocalDataSource {
    override fun getAllWatchHistory(): List<WatchHistoryItem> = emptyList()
    override fun getLastPosition(videoId: String) = 0L
    override fun insertOrUpdateWatchProgress(item: WatchHistoryItem) = Unit
    override fun deleteWatchHistory(videoId: String) = Unit
    override fun deleteWatchHistories(videoIds: Collection<String>) = 0
    override fun clearWatchHistory() = Unit
    override fun getAllPlaylists(): List<LocalPlaylist> = emptyList()
    override fun insertPlaylist(playlist: LocalPlaylist) = Unit
    override fun deletePlaylist(playlistId: String) = Unit
    override fun deletePlaylists(playlistIds: Collection<String>) = 0
    override fun renamePlaylist(playlistId: String, title: String) = Unit
    override fun reorderPlaylistItems(playlistId: String, orderedVideoIds: List<String>) = Unit
    override fun getPlaylistVideos(playlistId: String): List<PlaylistVideoItem> = emptyList()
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
    ) = PlaylistVideoItem(playlistId, videoId, title, thumbnailUrl, durationMs, 0, 0L)
    override fun deletePlaylistItem(playlistId: String, videoId: String) = Unit
    override fun deletePlaylistItemsAndNormalize(playlistId: String, videoIds: Collection<String>) = 0
    override fun getAllSearchHistory(): List<SearchHistoryItem> = emptyList()
    override fun insertOrUpdateSearch(keyword: String) = Unit
    override fun togglePinSearch(keyword: String) = Unit
    override fun deleteSearch(keyword: String) = Unit
    override fun clearSearchHistory() = Unit
}

internal class InMemoryPrefsStore : DataStore<Preferences> {
    private val flow = MutableStateFlow(emptyPreferences())
    override val data: Flow<Preferences> = flow
    override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
        transform(flow.value).also { flow.value = it }
}

internal class FakeSyncRepo : WatchHistorySyncRepository {
    override val syncProgress = MutableStateFlow(WatchHistorySyncProgress())
    override fun observeSyncState(accountId: Long): Flow<WatchHistorySyncState> = emptyFlow()
    override suspend fun getSyncState(accountId: Long) = WatchHistorySyncState(accountId)
    override suspend fun sync(
        trigger: WatchHistorySyncTrigger,
        fullReimport: Boolean,
        expectedSession: SessionRequestGuard?,
    ) = WatchHistorySyncSummary(WatchHistorySyncStatus.SUCCESS)
    override suspend fun cancelActiveSync() = Unit
    override suspend fun updateSyncSettings(
        accountId: Long,
        interval: WatchHistorySyncInterval,
        wifiOnly: Boolean,
    ) = Unit
}

internal inline fun <reified T> unusedProxy(): T = T::class.java.let { type ->
    type.cast(Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, _, _ ->
        error("JVM DI 検証中に境界メソッドは呼ばれない想定")
    })!!
}

internal fun fakeCrashStore(): CrashDiagnosticsStore {
    val type = CrashDiagnosticsStore::class.java
    return type.cast(Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, m, _ ->
        when (m.name) {
            "currentGeneration" -> 0L
            "isEnabled" -> false
            "isAvailable" -> true
            "pendingFailure" -> null
            "readRecord" -> CrashRecordReadResult.Empty
            "readSnapshot" -> CrashDiagnosticsSnapshot()
            "getAppVersion" -> "1.12.0"
            "getApiLevel" -> 34
            else -> Result.success(Unit)
        }
    })!!
}
