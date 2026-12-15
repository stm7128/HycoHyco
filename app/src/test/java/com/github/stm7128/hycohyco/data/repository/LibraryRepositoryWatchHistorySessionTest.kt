package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.domain.model.ImportedWatchHistoryRecord
import com.github.stm7128.hycohyco.domain.model.LocalPlaylist
import com.github.stm7128.hycohyco.domain.model.PlaylistVideoItem
import com.github.stm7128.hycohyco.domain.model.SearchHistoryItem
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem
import com.github.stm7128.hycohyco.domain.model.WatchHistoryMerger
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryRepositoryWatchHistorySessionTest {

    @Test
    fun `アカウント切替A_B_A_ゲストで表示履歴と再開位置が分離され端末共通行へ転記されない`() = runTest {
        val sessionFlow = MutableStateFlow(UserSession(userId = 100L, userSessionCookie = "cookieA"))
        val trackerScope = kotlinx.coroutines.CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val tracker = AccountSessionTracker().apply {
            bindSessionFlow(sessionFlow, trackerScope)
        }
        val fakeDb = InMemoryWatchHistoryLocalDataSource().apply {
            locals += WatchHistoryItem("smLocal", "端末動画", "", 60_000L, 10_000L, 1000L)
            importedByAccount[100L] = mutableListOf(
                ImportedWatchHistoryRecord(100L, "smA", "A動画", "", 60_000L, 25_000L, true, 2000L)
            )
            importedByAccount[200L] = mutableListOf(
                ImportedWatchHistoryRecord(200L, "smB", "B動画", "", 60_000L, 40_000L, true, 3000L)
            )
        }
        val repo = LibraryRepositoryImpl.createForTesting(fakeDb, tracker)
        val channel = Channel<List<WatchHistoryItem>>(Channel.UNLIMITED)
        val job = launch(UnconfinedTestDispatcher(testScheduler)) {
            repo.getWatchHistory().collect { channel.send(it) }
        }
        try {
            assertEquals(listOf("smA", "smLocal"), channel.receive().map { it.videoId })
            assertEquals(25_000L, repo.getLastPosition("smA"))
            assertEquals(0L, repo.getLocalLastPosition("smA"))

            sessionFlow.value = UserSession(userId = 200L, userSessionCookie = "cookieB")
            assertEquals(listOf("smB", "smLocal"), channel.receive().map { it.videoId })
            assertEquals(0L, repo.getLastPosition("smA"))
            assertEquals(40_000L, repo.getLastPosition("smB"))

            sessionFlow.value = UserSession(userId = 100L, userSessionCookie = "cookieA2")
            assertEquals(listOf("smA", "smLocal"), channel.receive().map { it.videoId })

            sessionFlow.value = UserSession()
            assertEquals(listOf("smLocal"), channel.receive().map { it.videoId })
            assertEquals(0L, repo.getLastPosition("smA"))
            assertEquals(10_000L, repo.getLastPosition("smLocal"))
        } finally {
            job.cancel()
        }
    }

    private class InMemoryWatchHistoryLocalDataSource : LibraryLocalDataSource {
        val locals = mutableListOf<WatchHistoryItem>()
        val importedByAccount = mutableMapOf<Long, MutableList<ImportedWatchHistoryRecord>>()

        override fun getAllWatchHistory(): List<WatchHistoryItem> = locals.toList()
        override fun getLastPosition(videoId: String): Long = locals.firstOrNull { it.videoId == videoId }?.lastPositionMs ?: 0L
        override fun getMergedWatchHistory(accountId: Long?): List<WatchHistoryItem> =
            WatchHistoryMerger.mergeAll(locals, accountId?.let { importedByAccount[it].orEmpty() }.orEmpty())

        override fun getMergedLastPosition(videoId: String, accountId: Long?): Long =
            WatchHistoryMerger.resolveMergedPositionMs(
                locals.firstOrNull { it.videoId == videoId },
                accountId?.let { importedByAccount[it]?.firstOrNull { r -> r.videoId == videoId } },
            )

        override fun insertOrUpdateWatchProgress(item: WatchHistoryItem) {
            locals.removeAll { it.videoId == item.videoId }
            locals.add(item)
        }
        override fun deleteWatchHistory(videoId: String) { locals.removeAll { it.videoId == videoId } }
        override fun deleteWatchHistories(videoIds: Collection<String>): Int {
            val before = locals.size
            locals.removeAll { it.videoId in videoIds }
            return before - locals.size
        }
        override fun clearWatchHistory() { locals.clear() }
        override fun getAllPlaylists(): List<LocalPlaylist> = emptyList()
        override fun insertPlaylist(playlist: LocalPlaylist) = Unit
        override fun deletePlaylist(playlistId: String) = Unit
        override fun deletePlaylists(playlistIds: Collection<String>) = 0
        override fun renamePlaylist(playlistId: String, title: String) = Unit
        override fun reorderPlaylistItems(playlistId: String, orderedVideoIds: List<String>) = Unit
        override fun getPlaylistVideos(playlistId: String): List<PlaylistVideoItem> = emptyList()
        override fun appendOrUpdatePlaylistItem(playlistId: String, videoId: String, title: String, thumbnailUrl: String, durationMs: Long, ownerName: String, viewCounter: Int, commentCounter: Int, likeCounter: Int, mylistCounter: Int) = PlaylistVideoItem(playlistId, videoId, title, thumbnailUrl, durationMs, 0, 0L)
        override fun deletePlaylistItem(playlistId: String, videoId: String) = Unit
        override fun deletePlaylistItemsAndNormalize(playlistId: String, videoIds: Collection<String>) = 0
        override fun getAllSearchHistory(): List<SearchHistoryItem> = emptyList()
        override fun insertOrUpdateSearch(keyword: String) = Unit
        override fun togglePinSearch(keyword: String) = Unit
        override fun deleteSearch(keyword: String) = Unit
        override fun clearSearchHistory() = Unit
    }
}
