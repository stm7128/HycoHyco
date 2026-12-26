package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.domain.model.PlaybackStatsDelta
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsTotal
import com.github.stm7128.hycohyco.domain.repository.PlaybackStatsStore
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackStatsRecorderTest {

    private val tokyo: ZoneId = ZoneId.of("Asia/Tokyo")
    private val baseWall = LocalDateTime.of(2026, 12, 22, 12, 0, 0)
        .atZone(tokyo).toInstant().toEpochMilli()

    private class FakeStore : PlaybackStatsStore {
        val added = mutableListOf<List<PlaybackStatsDelta>>()
        val deletedIds = mutableListOf<List<String>>()
        var clearAllCount = 0
        var failNextAdd = false
        var throwCancellationNext = false
        var addStarted: CompletableDeferred<Unit>? = null
        var addGate: CompletableDeferred<Unit>? = null

        override suspend fun addDeltas(deltas: List<PlaybackStatsDelta>) {
            addStarted?.complete(Unit)
            addGate?.await()
            if (throwCancellationNext) {
                throwCancellationNext = false
                throw CancellationException("保存取消")
            }
            if (failNextAdd) {
                failNextAdd = false
                throw IllegalStateException("保存失敗")
            }
            added += deltas
        }

        override suspend fun getTotalsByPeriod(startDate: LocalDate, endDate: LocalDate): List<PlaybackStatsTotal> =
            emptyList()

        override suspend fun deleteByVideoIds(videoIds: Collection<String>): Int {
            deletedIds += videoIds.toList()
            return videoIds.size
        }

        override suspend fun clearAll(): Int {
            clearAllCount++
            return 1
        }
    }

    private class Harness(
        val store: FakeStore,
        scope: CoroutineScope,
        dispatcher: TestDispatcher,
        zoneId: ZoneId,
        startWallMs: Long,
    ) {
        var monotonicMs: Long = 0L
        var wallMs: Long = startWallMs
        val recorder = PlaybackStatsRecorder(
            store = store,
            scope = scope,
            ioDispatcher = dispatcher,
            monotonicClockMs = { monotonicMs },
            wallClockMs = { wallMs },
            zoneIdProvider = { zoneId },
        )

        fun advance(ms: Long) {
            monotonicMs += ms
            wallMs += ms
        }
    }

    private fun createHarness(
        scope: CoroutineScope,
        dispatcher: TestDispatcher,
        store: FakeStore = FakeStore(),
    ): Harness = Harness(store, scope, dispatcher, tokyo, baseWall)

    private fun delta(date: LocalDate, videoId: String, durationMs: Long, playCount: Int, hour: Int = 12) =
        PlaybackStatsDelta(date, videoId, durationMs, playCount, hour)

    @Test
    fun `保存失敗時は差分を復元し次の保存機会に再試行する`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val scope = CoroutineScope(backgroundScope.coroutineContext + dispatcher)
        val harness = createHarness(scope, dispatcher)
        val recorder = harness.recorder
        recorder.openVideo("smRetry", 60_000L)
        recorder.onPlayingChanged(true)
        harness.advance(3_000L)

        harness.store.failNextAdd = true
        recorder.flushPendingDeltas()
        assertTrue(harness.store.added.isEmpty())

        harness.advance(2_000L)
        recorder.flushPendingDeltas()
        assertEquals(
            listOf(listOf(delta(LocalDate.of(2026, 12, 22), "smRetry", 5_000L, 1))),
            harness.store.added,
        )
    }

    @Test
    fun `保存時のキャンセルは差分を復元して再送出する`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val scope = CoroutineScope(backgroundScope.coroutineContext + dispatcher)
        val harness = createHarness(scope, dispatcher)
        val recorder = harness.recorder
        recorder.openVideo("smCancel", 60_000L)
        recorder.onPlayingChanged(true)
        harness.advance(4_000L)

        harness.store.throwCancellationNext = true
        try {
            recorder.flushPendingDeltas()
            fail("キャンセルが再送出される必要があります")
        } catch (_: CancellationException) {
            // 再送出を確認
        }
        assertTrue(harness.store.added.isEmpty())

        recorder.flushPendingDeltas()
        assertEquals(
            listOf(listOf(delta(LocalDate.of(2026, 12, 22), "smCancel", 4_000L, 0))),
            harness.store.added,
        )
    }

    @Test
    fun `保存中の削除は直列化され削除前の差分を復活させず削除後から再計測する`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val scope = CoroutineScope(backgroundScope.coroutineContext + dispatcher)
        val harness = createHarness(scope, dispatcher)
        val recorder = harness.recorder
        recorder.openVideo("smDel", 60_000L)
        recorder.onPlayingChanged(true)
        harness.advance(6_000L)

        val addStarted = CompletableDeferred<Unit>()
        val addGate = CompletableDeferred<Unit>()
        harness.store.addStarted = addStarted
        harness.store.addGate = addGate
        val saveJob = launch(dispatcher) { recorder.flushPendingDeltas() }
        assertTrue(addStarted.isCompleted)

        harness.advance(2_000L)
        val deleteJob = launch(dispatcher) { recorder.deleteStatsForVideoIds(listOf("smDel")) }
        assertTrue(harness.store.deletedIds.isEmpty())

        addGate.complete(Unit)
        runCurrent()
        saveJob.join()
        deleteJob.join()
        assertEquals(listOf(listOf("smDel")), harness.store.deletedIds)

        harness.advance(5_000L)
        recorder.flushPendingDeltas()
        assertEquals(
            listOf(
                listOf(delta(LocalDate.of(2026, 12, 22), "smDel", 6_000L, 1)),
                listOf(delta(LocalDate.of(2026, 12, 22), "smDel", 5_000L, 1)),
            ),
            harness.store.added,
        )
    }

    @Test
    fun `全削除は保留差分を破棄して全件削除を呼び出す`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val scope = CoroutineScope(backgroundScope.coroutineContext + dispatcher)
        val harness = createHarness(scope, dispatcher)
        val recorder = harness.recorder
        recorder.openVideo("smAll", 60_000L)
        recorder.onPlayingChanged(true)
        harness.advance(3_000L)

        recorder.clearAllStats()
        recorder.flushPendingDeltas()
        assertEquals(1, harness.store.clearAllCount)
        assertTrue(harness.store.added.isEmpty())
    }

    @Test
    fun `削除DB失敗時は保留差分と計測セッションを維持し次の保存で再計測を続ける`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val scope = CoroutineScope(backgroundScope.coroutineContext + dispatcher)
        val harness = createHarness(scope, dispatcher)
        val recorder = harness.recorder
        recorder.openVideo("smFailDelete", 60_000L)
        recorder.onPlayingChanged(true)
        harness.advance(3_000L)

        try {
            recorder.deleteStatsForVideoIds(listOf("smFailDelete")) {
                throw IllegalStateException("DB削除失敗")
            }
            fail("DB削除失敗が伝播される必要があります")
        } catch (_: IllegalStateException) {
            // 失敗を確認
        }
        assertTrue(harness.store.deletedIds.isEmpty())

        harness.advance(2_000L)
        recorder.flushPendingDeltas()
        assertEquals(
            listOf(listOf(delta(LocalDate.of(2026, 12, 22), "smFailDelete", 5_000L, 1))),
            harness.store.added,
        )
    }

    @Test
    fun `保存失敗後に削除すると復元された保留差分は復活せず削除後から再計測する`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val scope = CoroutineScope(backgroundScope.coroutineContext + dispatcher)
        val harness = createHarness(scope, dispatcher)
        val recorder = harness.recorder
        recorder.openVideo("smFailSaveDelete", 60_000L)
        recorder.onPlayingChanged(true)
        harness.advance(6_000L)

        harness.store.failNextAdd = true
        recorder.flushPendingDeltas()
        assertTrue(harness.store.added.isEmpty())

        assertEquals(1, recorder.deleteStatsForVideoIds(listOf("smFailSaveDelete")) { 1 })
        harness.advance(5_000L)
        recorder.flushPendingDeltas()
        assertEquals(
            listOf(listOf(delta(LocalDate.of(2026, 12, 22), "smFailSaveDelete", 5_000L, 1))),
            harness.store.added,
        )
    }

    @Test
    fun `Mutex待機中の削除キャンセルはDB削除と保留差分破棄を行わない`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val scope = CoroutineScope(backgroundScope.coroutineContext + dispatcher)
        val harness = createHarness(scope, dispatcher)
        val recorder = harness.recorder
        recorder.openVideo("smCancelDelete", 60_000L)
        recorder.onPlayingChanged(true)
        harness.advance(3_000L)

        val addStarted = CompletableDeferred<Unit>()
        val addGate = CompletableDeferred<Unit>()
        harness.store.addStarted = addStarted
        harness.store.addGate = addGate
        val saveJob = launch(dispatcher) { recorder.flushPendingDeltas() }
        assertTrue(addStarted.isCompleted)

        var deleteCalls = 0
        val deleteJob = launch(dispatcher) {
            recorder.deleteStatsForVideoIds(listOf("smCancelDelete")) {
                deleteCalls++
                1
            }
        }
        assertTrue(deleteJob.isActive)
        deleteJob.cancel()
        deleteJob.join()
        assertEquals(0, deleteCalls)

        addGate.complete(Unit)
        runCurrent()
        saveJob.join()
        assertEquals(
            listOf(listOf(delta(LocalDate.of(2026, 12, 22), "smCancelDelete", 3_000L, 0))),
            harness.store.added,
        )
    }
}
