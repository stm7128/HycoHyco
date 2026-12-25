package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.domain.model.ImportedWatchHistoryRecord
import com.github.stm7128.hycohyco.domain.model.LocalPlaylist
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsDelta
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsTotal
import com.github.stm7128.hycohyco.domain.model.PlaylistVideoItem
import com.github.stm7128.hycohyco.domain.model.SearchHistoryItem
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.WatchHistoryDeleteScope
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem
import com.github.stm7128.hycohyco.domain.model.WatchHistoryMerger
import com.github.stm7128.hycohyco.domain.repository.PlaybackStatsStore
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import java.time.LocalDate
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

    @Test
    fun `セッション切替A_B_Aやゲスト切替や同一ID再ログイン後の古い削除要求はDBを変更しない`() = runTest {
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

        // A -> B で A 時代の削除要求を拒否
        val scopeA1 = WatchHistoryDeleteScope(100L, tracker.currentState.generation)
        sessionFlow.value = UserSession(userId = 200L, userSessionCookie = "cookieB")
        assertEquals(0, repo.deleteWatchHistoriesForScope(listOf("smLocal", "smA"), scopeA1))
        assertEquals(listOf("smLocal"), fakeDb.locals.map { it.videoId })
        assertEquals(listOf("smA"), fakeDb.importedByAccount[100L]?.map { it.videoId })
        assertEquals(listOf("smB"), fakeDb.importedByAccount[200L]?.map { it.videoId })

        // A -> B -> A で旧世代の削除要求を拒否
        sessionFlow.value = UserSession(userId = 100L, userSessionCookie = "cookieA")
        assertEquals(false, repo.clearAllWatchHistoryForScope(scopeA1))
        assertEquals(listOf("smLocal"), fakeDb.locals.map { it.videoId })
        assertEquals(listOf("smA"), fakeDb.importedByAccount[100L]?.map { it.videoId })

        // 同一 ID 再ログインで旧世代の取り込み削除を拒否
        val scopeA2 = WatchHistoryDeleteScope(100L, tracker.currentState.generation)
        tracker.markExplicitSessionTransition()
        sessionFlow.value = UserSession(userId = 100L, userSessionCookie = "cookieA")
        assertEquals(false, repo.clearImportedWatchHistory(100L, expectedSessionGeneration = scopeA2.sessionGeneration))
        assertEquals(listOf("smA"), fakeDb.importedByAccount[100L]?.map { it.videoId })

        // ゲスト -> A で旧ゲスト要求を拒否
        sessionFlow.value = UserSession()
        val scopeGuest = WatchHistoryDeleteScope(null, tracker.currentState.generation)
        sessionFlow.value = UserSession(userId = 100L, userSessionCookie = "cookieA")
        assertEquals(false, repo.deleteWatchHistoryForScope("smLocal", scopeGuest))
        assertEquals(listOf("smLocal"), fakeDb.locals.map { it.videoId })

        // 現行セッションでの一括削除は対象アカウント分と端末共通分を消し、他アカウント分を残す
        val currentScopeA = WatchHistoryDeleteScope(100L, tracker.currentState.generation)
        assertEquals(2, repo.deleteWatchHistoriesForScope(listOf("smLocal", "smA"), currentScopeA))
        assertEquals(emptyList<String>(), fakeDb.locals.map { it.videoId })
        assertEquals(emptyList<String>(), fakeDb.importedByAccount[100L]?.map { it.videoId })
        assertEquals(listOf("smB"), fakeDb.importedByAccount[200L]?.map { it.videoId })

        // 設定からの取り込み分のみ削除は端末共通分を残す
        fakeDb.locals += WatchHistoryItem("smLocal2", "端末動画2", "", 60_000L, 10_000L, 1000L)
        fakeDb.importedByAccount[100L]?.add(
            ImportedWatchHistoryRecord(100L, "smA2", "A動画2", "", 60_000L, 25_000L, true, 2000L)
        )
        assertEquals(true, repo.clearImportedWatchHistory(100L, expectedSessionGeneration = currentScopeA.sessionGeneration))
        assertEquals(listOf("smLocal2"), fakeDb.locals.map { it.videoId })
        assertEquals(emptyList<String>(), fakeDb.importedByAccount[100L]?.map { it.videoId })
    }

    @Test
    fun `端末履歴の単件複数全削除に統計削除を連動し取り込み分のみ削除と旧世代要求では変更しない`() = runTest {
        val sessionFlow = MutableStateFlow(UserSession(userId = 100L, userSessionCookie = "cookieA"))
        val trackerScope = kotlinx.coroutines.CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val tracker = AccountSessionTracker().apply { bindSessionFlow(sessionFlow, trackerScope) }
        val fakeDb = InMemoryWatchHistoryLocalDataSource().apply {
            locals += WatchHistoryItem("smLocal", "端末動画", "", 60_000L, 10_000L, 1000L)
            importedByAccount[100L] = mutableListOf(
                ImportedWatchHistoryRecord(100L, "smA", "A動画", "", 60_000L, 25_000L, true, 2000L)
            )
        }
        val statsStore = object : PlaybackStatsStore {
            override suspend fun addDeltas(deltas: List<PlaybackStatsDelta>) = Unit
            override suspend fun getTotalsByPeriod(startDate: LocalDate, endDate: LocalDate): List<PlaybackStatsTotal> = emptyList()
            override suspend fun deleteByVideoIds(videoIds: Collection<String>): Int = videoIds.size
            override suspend fun clearAll(): Int = 1
        }
        val recorder = PlaybackStatsRecorder(
            store = statsStore,
            scope = trackerScope,
            ioDispatcher = UnconfinedTestDispatcher(testScheduler),
        )
        val repo = LibraryRepositoryImpl.createForTesting(fakeDb, tracker, recorder)

        val oldScope = WatchHistoryDeleteScope(100L, tracker.currentState.generation)
        sessionFlow.value = UserSession(userId = 200L, userSessionCookie = "cookieB")
        assertEquals(false, repo.deleteWatchHistoryForScope("smLocal", oldScope))
        assertEquals(emptyList<List<String>>(), fakeDb.deletedStatsBatches)

        val currentScope = WatchHistoryDeleteScope(200L, tracker.currentState.generation)
        assertEquals(true, repo.deleteWatchHistoryForScope("smLocal", currentScope))
        assertEquals(listOf(listOf("smLocal")), fakeDb.deletedStatsBatches)
        assertEquals(0, repo.deleteWatchHistoriesForScope(listOf("smA", "smB"), currentScope))
        assertEquals(listOf(listOf("smLocal"), listOf("smA", "smB")), fakeDb.deletedStatsBatches)
        assertEquals(true, repo.clearImportedWatchHistory(200L, currentScope.sessionGeneration))
        assertEquals(listOf(listOf("smLocal"), listOf("smA", "smB")), fakeDb.deletedStatsBatches)
        assertEquals(0, fakeDb.clearStatsCalls)
        assertEquals(true, repo.clearAllWatchHistoryForScope(currentScope))
        assertEquals(1, fakeDb.clearStatsCalls)
    }

    private class InMemoryWatchHistoryLocalDataSource : LibraryLocalDataSource {
        val locals = mutableListOf<WatchHistoryItem>()
        val importedByAccount = mutableMapOf<Long, MutableList<ImportedWatchHistoryRecord>>()
        val deletedStatsBatches = mutableListOf<List<String>>()
        var clearStatsCalls = 0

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
        override fun deleteMergedWatchHistories(videoIds: Collection<String>, accountId: Long?): Int {
            val idSet = videoIds.toSet()
            var count = 0
            val localRemoved = locals.count { it.videoId in idSet }
            locals.removeAll { it.videoId in idSet }
            count += localRemoved
            if (accountId != null && accountId > 0L) {
                val list = importedByAccount[accountId]
                if (list != null) {
                    val impRemoved = list.count { it.videoId in idSet && locals.none { l -> l.videoId == it.videoId } }
                    list.removeAll { it.videoId in idSet }
                    count += impRemoved
                }
            }
            return count
        }
        override fun deleteMergedWatchHistoriesAndStats(videoIds: Collection<String>, accountId: Long?): Int {
            val normalizedIds = videoIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            deletedStatsBatches += normalizedIds
            return deleteMergedWatchHistories(normalizedIds, accountId)
        }
        override fun clearWatchHistory() { locals.clear() }
        override fun clearMergedWatchHistory(accountId: Long?) {
            locals.clear()
            if (accountId != null && accountId > 0L) importedByAccount[accountId]?.clear()
        }
        override fun clearMergedWatchHistoryAndStats(accountId: Long?): Int {
            clearStatsCalls++
            clearMergedWatchHistory(accountId)
            return 1
        }
        override fun clearImportedWatchHistoryOnly(accountId: Long) {
            importedByAccount[accountId]?.clear()
        }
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
