package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.domain.model.LocalPlaylist
import com.github.stm7128.hycohyco.domain.model.PlaylistVideoItem
import com.github.stm7128.hycohyco.domain.model.SearchHistoryItem
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M68-F6（L11）：[LibraryRepositoryImpl] の更新シグナル分離（変更系統のみ 1 回通知・他系統非発火）を Channel で検証。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryRepositoryBatchSignalTest {

    @Test
    fun `L11_一括削除で変更系統のFlowのみ1回発火し0件削除時は再通知しない`() = runTest {
        val fakeDb = FakeLibraryLocalDataSource()
        val repo = LibraryRepositoryImpl.createForTesting(fakeDb)

        val historyChannel = Channel<List<WatchHistoryItem>>(Channel.UNLIMITED)
        val playlistChannel = Channel<List<LocalPlaylist>>(Channel.UNLIMITED)
        val detailChannel = Channel<List<PlaylistVideoItem>>(Channel.UNLIMITED)
        val collectorJob = launch(UnconfinedTestDispatcher(testScheduler)) {
            launch { repo.getWatchHistory().collect { historyChannel.send(it) } }
            launch { repo.getPlaylists().collect { playlistChannel.send(it) } }
            launch { repo.getPlaylistVideos("pl1").collect { detailChannel.send(it) } }
        }
        try {
            // replay=1 の初回購読分を消費（Dispatchers.IO からの初回 emit 完了を同期待機）
            assertEquals(1, historyChannel.receive().size)
            assertEquals(2, playlistChannel.receive().size)
            assertEquals(2, detailChannel.receive().size)

            // 1. 視聴履歴 0 件削除 -> どの系統も発火しない
            fakeDb.nextHistoryDeleteResult = 0
            assertEquals(0, repo.deleteWatchHistories(listOf("missing")))
            assertTrue(historyChannel.isEmpty)
            assertTrue(playlistChannel.isEmpty)
            assertTrue(detailChannel.isEmpty)

            // 2. 視聴履歴 1 件削除 -> history のみ 1 回発火し、playlist 系統は無通知
            fakeDb.watchHistories.removeAll { it.videoId == "sm1" }
            fakeDb.nextHistoryDeleteResult = 1
            assertEquals(1, repo.deleteWatchHistories(listOf("sm1")))
            assertEquals(emptyList<WatchHistoryItem>(), historyChannel.receive())
            assertTrue(historyChannel.isEmpty)
            assertTrue(playlistChannel.isEmpty)
            assertTrue(detailChannel.isEmpty)

            // 3. プレイリスト内動画削除 -> playlist 系統のみ 1 回発火し、history は無通知
            fakeDb.playlistItems.getValue("pl1").removeAll { it.videoId == "sm1" }
            fakeDb.nextPlaylistItemsDeleteResult = 1
            assertEquals(1, repo.removeVideosFromPlaylist("pl1", listOf("sm1")))
            assertEquals(2, playlistChannel.receive().size)
            assertEquals(listOf("sm2"), detailChannel.receive().map { it.videoId })
            assertTrue(historyChannel.isEmpty)
            assertTrue(playlistChannel.isEmpty)
            assertTrue(detailChannel.isEmpty)

            // 4. プレイリスト本体削除 -> playlist 系統のみ 1 回発火し、history は無通知
            fakeDb.playlists.removeAll { it.id == "pl2" }
            fakeDb.nextPlaylistsDeleteResult = 1
            assertEquals(1, repo.deletePlaylists(listOf("pl2")))
            assertEquals(listOf("pl1"), playlistChannel.receive().map { it.id })
            assertEquals(listOf("sm2"), detailChannel.receive().map { it.videoId })
            assertTrue(historyChannel.isEmpty)
        } finally {
            collectorJob.cancel()
        }
    }

    private class FakeLibraryLocalDataSource : LibraryLocalDataSource {
        val watchHistories = mutableListOf(WatchHistoryItem("sm1", "動画1", "", 60_000L, 1_000L, 100L))
        val playlists = mutableListOf(
            LocalPlaylist("pl1", "PL1"),
            LocalPlaylist("pl2", "PL2"),
        )
        val playlistItems = mutableMapOf(
            "pl1" to mutableListOf(
                PlaylistVideoItem("pl1", "sm1", "A", "", 1000L, 0, 1L),
                PlaylistVideoItem("pl1", "sm2", "B", "", 1000L, 1, 2L),
            ),
            "pl2" to mutableListOf(),
        )
        var nextHistoryDeleteResult = 0
        var nextPlaylistsDeleteResult = 0
        var nextPlaylistItemsDeleteResult = 0

        override fun getAllWatchHistory(): List<WatchHistoryItem> = watchHistories.toList()
        override fun getLastPosition(videoId: String) = 0L
        override fun insertOrUpdateWatchProgress(item: WatchHistoryItem) = Unit
        override fun deleteWatchHistory(videoId: String) = Unit
        override fun deleteWatchHistories(videoIds: Collection<String>): Int = nextHistoryDeleteResult
        override fun clearWatchHistory() = Unit
        override fun getAllPlaylists(): List<LocalPlaylist> = playlists.toList()
        override fun insertPlaylist(playlist: LocalPlaylist) = Unit
        override fun deletePlaylist(playlistId: String) = Unit
        override fun deletePlaylists(playlistIds: Collection<String>): Int = nextPlaylistsDeleteResult
        override fun renamePlaylist(playlistId: String, title: String) = Unit
        override fun reorderPlaylistItems(playlistId: String, orderedVideoIds: List<String>) = Unit
        override fun getPlaylistVideos(playlistId: String): List<PlaylistVideoItem> = playlistItems[playlistId].orEmpty().toList()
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
        ): PlaylistVideoItem = PlaylistVideoItem(playlistId, videoId, title, thumbnailUrl, durationMs, 0, 0L)
        override fun deletePlaylistItem(playlistId: String, videoId: String) = Unit
        override fun deletePlaylistItemsAndNormalize(playlistId: String, videoIds: Collection<String>): Int = nextPlaylistItemsDeleteResult
        override fun getAllSearchHistory(): List<SearchHistoryItem> = emptyList()
        override fun insertOrUpdateSearch(keyword: String) = Unit
        override fun togglePinSearch(keyword: String) = Unit
        override fun deleteSearch(keyword: String) = Unit
        override fun clearSearchHistory() = Unit
    }
}
