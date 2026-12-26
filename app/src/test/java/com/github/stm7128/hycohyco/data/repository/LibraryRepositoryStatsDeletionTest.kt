package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.domain.model.LocalPlaylist
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsDelta
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsTotal
import com.github.stm7128.hycohyco.domain.model.PlaylistVideoItem
import com.github.stm7128.hycohyco.domain.model.SearchHistoryItem
import com.github.stm7128.hycohyco.domain.model.WatchHistoryDeleteScope
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem
import com.github.stm7128.hycohyco.domain.repository.PlaybackStatsStore
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryRepositoryStatsDeletionTest {

    private val tokyo: ZoneId = ZoneId.of("Asia/Tokyo")
    private val baseWall = LocalDateTime.of(2026, 12, 22, 12, 0, 0)
        .atZone(tokyo).toInstant().toEpochMilli()

    private class FakeStore : PlaybackStatsStore {
        val added = mutableListOf<List<PlaybackStatsDelta>>()
        var addStarted: CompletableDeferred<Unit>? = null
        var addGate: CompletableDeferred<Unit>? = null

        override suspend fun addDeltas(deltas: List<PlaybackStatsDelta>) {
            addStarted?.complete(Unit)
            addGate?.await()
            added += deltas
        }
        override suspend fun getTotalsByPeriod(startDate: LocalDate, endDate: LocalDate): List<PlaybackStatsTotal> = emptyList()
        override suspend fun deleteByVideoIds(videoIds: Collection<String>): Int = videoIds.size
        override suspend fun clearAll(): Int = 1
    }

    private class FakeLocalDataSource : LibraryLocalDataSource {
        var deleteCalls = 0
        var clearCalls = 0
        var failDelete = false
        var emptyHistory = false

        override fun deleteMergedWatchHistoriesAndStats(videoIds: Collection<String>, accountId: Long?): Int {
            deleteCalls++
            if (failDelete) throw IllegalStateException("DB削除失敗")
            return if (emptyHistory) 0 else videoIds.size
        }

        override fun clearMergedWatchHistoryAndStats(accountId: Long?): Int {
            clearCalls++
            if (failDelete) throw IllegalStateException("DB削除失敗")
            return if (emptyHistory) 0 else 1
        }

        override fun getAllWatchHistory(): List<WatchHistoryItem> = emptyList()
        override fun getLastPosition(videoId: String): Long = 0L
        override fun insertOrUpdateWatchProgress(item: WatchHistoryItem) = Unit
        override fun deleteWatchHistory(videoId: String) = Unit
        override fun deleteWatchHistories(videoIds: Collection<String>): Int = 0
        override fun clearWatchHistory() = Unit
        override fun getAllPlaylists(): List<LocalPlaylist> = emptyList()
        override fun insertPlaylist(playlist: LocalPlaylist) = Unit
        override fun deletePlaylist(playlistId: String) = Unit
        override fun deletePlaylists(playlistIds: Collection<String>): Int = 0
        override fun renamePlaylist(playlistId: String, title: String) = Unit
        override fun reorderPlaylistItems(playlistId: String, orderedVideoIds: List<String>) = Unit
        override fun getPlaylistVideos(playlistId: String): List<PlaylistVideoItem> = emptyList()
        override fun appendOrUpdatePlaylistItem(
            playlistId: String, videoId: String, title: String, thumbnailUrl: String, durationMs: Long,
            ownerName: String, viewCounter: Int, commentCounter: Int, likeCounter: Int, mylistCounter: Int,
        ): PlaylistVideoItem = PlaylistVideoItem(playlistId, videoId, title, thumbnailUrl, durationMs, 0, 0L)
        override fun deletePlaylistItem(playlistId: String, videoId: String) = Unit
        override fun deletePlaylistItemsAndNormalize(playlistId: String, videoIds: Collection<String>): Int = 0
        override fun getAllSearchHistory(): List<SearchHistoryItem> = emptyList()
        override fun insertOrUpdateSearch(keyword: String) = Unit
        override fun togglePinSearch(keyword: String) = Unit
        override fun deleteSearch(keyword: String) = Unit
        override fun clearSearchHistory() = Unit
    }

    @Test
    fun `端末履歴削除のDB失敗時は保留差分と計測セッションを破棄しない`() = runTest {
        val recorderScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val store = FakeStore()
            val db = FakeLocalDataSource()
            val monotonic = longArrayOf(0L)
            val wall = longArrayOf(baseWall)
            val recorder = PlaybackStatsRecorder(
                store = store,
                scope = recorderScope,
                ioDispatcher = Dispatchers.Unconfined,
                monotonicClockMs = { monotonic[0] },
                wallClockMs = { wall[0] },
                zoneIdProvider = { tokyo },
            )
            val repo = LibraryRepositoryImpl.createForTesting(db, null, recorder)
            val scopeValue = WatchHistoryDeleteScope(null, 0L)
            recorder.openVideo("smFail", 60_000L)
            recorder.onPlayingChanged(true)
            monotonic[0] += 3_000L
            wall[0] += 3_000L
            db.failDelete = true

            try {
                repo.deleteWatchHistoryForScope("smFail", scopeValue)
                fail("削除失敗が伝播される必要があります")
            } catch (_: IllegalStateException) {
                // 失敗を確認
            }
            assertEquals(1, db.deleteCalls)

            monotonic[0] += 2_000L
            wall[0] += 2_000L
            recorder.flushPendingDeltas()
            assertEquals(
                listOf(listOf(PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smFail", 5_000L, 1, hour = 12))),
                store.added,
            )
        } finally {
            recorderScope.cancel()
        }
    }

    @Test
    fun `Mutex待機中の削除キャンセルでは履歴と統計のDB削除を実行しない`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val recorderScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val store = FakeStore()
            val db = FakeLocalDataSource()
            val monotonic = longArrayOf(0L)
            val wall = longArrayOf(baseWall)
            val recorder = PlaybackStatsRecorder(
                store = store,
                scope = recorderScope,
                ioDispatcher = Dispatchers.Unconfined,
                monotonicClockMs = { monotonic[0] },
                wallClockMs = { wall[0] },
                zoneIdProvider = { tokyo },
            )
            recorder.openVideo("smCancel", 60_000L)
            recorder.onPlayingChanged(true)
            monotonic[0] += 3_000L
            wall[0] += 3_000L

            val addStarted = CompletableDeferred<Unit>()
            val addGate = CompletableDeferred<Unit>()
            store.addStarted = addStarted
            store.addGate = addGate
            val saveJob = launch(dispatcher) { recorder.flushPendingDeltas() }
            assertTrue(addStarted.isCompleted)

            val deleteJob = launch(dispatcher) {
                deleteWatchHistoriesWithStats(
                    videoIds = listOf("smCancel"),
                    scope = WatchHistoryDeleteScope(null, 0L),
                    dbHelper = db,
                    recorder = recorder,
                )
            }
            assertTrue(deleteJob.isActive)
            deleteJob.cancel()
            deleteJob.join()
            assertEquals(0, db.deleteCalls)

            addGate.complete(Unit)
            runCurrent()
            saveJob.join()
            assertEquals(
                listOf(listOf(PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smCancel", 3_000L, 0, hour = 12))),
                store.added,
            )
        } finally {
            recorderScope.cancel()
        }
    }

    @Test
    fun `保存待ち中のアカウント切替で単件と複数削除を拒否する`() = runTest {
        verifyStaleDeletion(WatchHistoryDeleteScope(20L, 2L))
    }

    @Test
    fun `保存待ち中の同一ID再ログインで全削除を拒否する`() = runTest {
        verifyStaleDeletion(WatchHistoryDeleteScope(10L, 2L))
    }

    private suspend fun verifyStaleDeletion(next: WatchHistoryDeleteScope) = kotlinx.coroutines.coroutineScope {
        val recorderScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val gate = CompletableDeferred<Unit>()
        try {
            val store = FakeStore().apply { addGate = gate }
            val db = FakeLocalDataSource()
            var time = 0L
            val recorder = PlaybackStatsRecorder(
                store, recorderScope, Dispatchers.Unconfined,
                monotonicClockMs = { time }, wallClockMs = { baseWall + time }, zoneIdProvider = { tokyo },
            )
            recorder.openVideo("smSwitch", 60_000L)
            recorder.onPlayingChanged(true)
            time = 3_000L
            val saveJob = launch(Dispatchers.Unconfined) { recorder.flushPendingDeltas() }
            val original = WatchHistoryDeleteScope(10L, 1L)
            var current = original
            val single = async(Dispatchers.Unconfined) {
                deleteWatchHistoriesWithStats(listOf("smSwitch"), original, db, recorder) { it == current }
            }
            val multiple = async(Dispatchers.Unconfined) {
                deleteWatchHistoriesWithStats(listOf("smSwitch", "smOther"), original, db, recorder) { it == current }
            }
            val clear = async(Dispatchers.Unconfined) {
                clearAllWatchHistoryWithStats(original, db, recorder) { it == current }
            }
            assertTrue(single.isActive && multiple.isActive && clear.isActive)
            current = next
            time = 4_000L
            recorder.onSeek(0L)
            gate.complete(Unit)
            saveJob.join()
            assertEquals(0, single.await())
            assertEquals(0, multiple.await())
            assertEquals(false, clear.await())
            assertEquals(0, db.deleteCalls)
            assertEquals(0, db.clearCalls)
            time = 5_000L
            recorder.flushPendingDeltas()
            assertEquals(5_000L, store.added.flatten().sumOf { it.watchDurationMs })
            assertEquals(1, store.added.flatten().sumOf { it.playCount })
        } finally {
            gate.complete(Unit)
            recorderScope.cancel()
        }
    }

    @Test
    fun `履歴が0件でも有効な削除なら統計の保留差分を破棄する`() = runTest {
        val db = FakeLocalDataSource().apply { emptyHistory = true }
        val store = FakeStore()
        var time = 0L
        val recorder = PlaybackStatsRecorder(
            store, backgroundScope, Dispatchers.Unconfined,
            monotonicClockMs = { time }, wallClockMs = { baseWall + time },
        )
        val scope = WatchHistoryDeleteScope(10L, 1L)
        recorder.openVideo("smZero", 60_000L)
        recorder.onPlayingChanged(true)
        time = 3_000L
        assertEquals(0, deleteWatchHistoriesWithStats(listOf("smZero"), scope, db, recorder) { it == scope })
        recorder.flushPendingDeltas()
        assertTrue(store.added.isEmpty())
        time = 6_000L
        assertTrue(clearAllWatchHistoryWithStats(scope, db, recorder) { it == scope })
        recorder.flushPendingDeltas()
        assertTrue(store.added.isEmpty())
        assertEquals(1, db.deleteCalls)
        assertEquals(1, db.clearCalls)
    }
}
