package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.domain.model.PlaybackStatsDelta
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsTotal
import com.github.stm7128.hycohyco.domain.repository.PlaybackStatsStore
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackStatsRecorderTickerTest {

    private val tokyo: ZoneId = ZoneId.of("Asia/Tokyo")
    private val baseWall = LocalDateTime.of(2026, 12, 22, 12, 0, 0)
        .atZone(tokyo).toInstant().toEpochMilli()

    private class RecordingStore : PlaybackStatsStore {
        val added = mutableListOf<List<PlaybackStatsDelta>>()
        var failNextAdd = false

        override suspend fun addDeltas(deltas: List<PlaybackStatsDelta>) {
            if (failNextAdd) {
                failNextAdd = false
                throw IllegalStateException("保存失敗")
            }
            added += deltas
        }
        override suspend fun getTotalsByPeriod(startDate: LocalDate, endDate: LocalDate): List<PlaybackStatsTotal> = emptyList()
        override suspend fun deleteByVideoIds(videoIds: Collection<String>): Int = 0
        override suspend fun clearAll(): Int = 0
    }

    @Test
    fun `定期保存ジョブは再生中のみ動作し一時停止と再開で重複なく再起動する`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(backgroundScope.coroutineContext + dispatcher)
        val store = RecordingStore()
        val recorder = PlaybackStatsRecorder(
            store = store,
            scope = scope,
            ioDispatcher = dispatcher,
            monotonicClockMs = { testScheduler.currentTime },
            wallClockMs = { baseWall + testScheduler.currentTime },
            zoneIdProvider = { tokyo },
            saveIntervalMs = 30_000L,
        )

        recorder.openVideo("smTick", 600_000L)
        recorder.onPlayingChanged(true)
        advanceTimeBy(30_000L)
        runCurrent()
        assertEquals(1, store.added.size)
        assertEquals(30_000L, store.added.single().single().watchDurationMs)

        recorder.onPlayingChanged(false)
        runCurrent()
        advanceTimeBy(60_000L)
        runCurrent()
        assertEquals(1, store.added.size)

        recorder.onPlayingChanged(true)
        advanceTimeBy(30_000L)
        runCurrent()
        assertEquals(2, store.added.size)
        assertEquals(30_000L, store.added.last().single().watchDurationMs)

        recorder.closeSession()
        runCurrent()
        advanceTimeBy(60_000L)
        runCurrent()
        assertEquals(2, store.added.size)
    }

    @Test
    fun `定期保存の失敗分は次のティックで再試行し終了時の保存も維持する`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(backgroundScope.coroutineContext + dispatcher)
        val store = RecordingStore()
        val recorder = PlaybackStatsRecorder(
            store = store,
            scope = scope,
            ioDispatcher = dispatcher,
            monotonicClockMs = { testScheduler.currentTime },
            wallClockMs = { baseWall + testScheduler.currentTime },
            zoneIdProvider = { tokyo },
            saveIntervalMs = 30_000L,
        )

        recorder.openVideo("smRetryTick", 600_000L)
        recorder.onPlayingChanged(true)
        store.failNextAdd = true
        advanceTimeBy(30_000L)
        runCurrent()
        assertTrue(store.added.isEmpty())

        advanceTimeBy(30_000L)
        runCurrent()
        assertEquals(1, store.added.size)
        assertEquals(60_000L, store.added.single().single().watchDurationMs)
        assertEquals(1, store.added.single().single().playCount)

        advanceTimeBy(10_000L)
        recorder.closeSession()
        runCurrent()
        assertEquals(2, store.added.size)
        assertEquals(10_000L, store.added.last().single().watchDurationMs)
    }
}
