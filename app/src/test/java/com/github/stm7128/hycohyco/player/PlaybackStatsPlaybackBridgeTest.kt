package com.github.stm7128.hycohyco.player

import com.github.stm7128.hycohyco.data.repository.PlaybackStatsRecorder
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsDelta
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsTotal
import com.github.stm7128.hycohyco.domain.repository.PlaybackStatsStore
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackStatsPlaybackBridgeTest {

    private val tokyo: ZoneId = ZoneId.of("Asia/Tokyo")
    private val baseWall = LocalDateTime.of(2026, 12, 22, 12, 0, 0)
        .atZone(tokyo).toInstant().toEpochMilli()

    private class CollectingStore : PlaybackStatsStore {
        val added = mutableListOf<List<PlaybackStatsDelta>>()
        override suspend fun addDeltas(deltas: List<PlaybackStatsDelta>) {
            added += deltas
        }
        override suspend fun getTotalsByPeriod(startDate: LocalDate, endDate: LocalDate): List<PlaybackStatsTotal> = emptyList()
        override suspend fun deleteByVideoIds(videoIds: Collection<String>): Int = 0
        override suspend fun clearAll(): Int = 0
    }

    @Test
    fun `同一動画の再試行と再準備ではセッションを維持し明示的な開き直しと別動画切替では区切る`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val scope = CoroutineScope(backgroundScope.coroutineContext + dispatcher)
        val store = CollectingStore()
        var monotonic = 0L
        var wall = baseWall
        val recorder = PlaybackStatsRecorder(
            store = store,
            scope = scope,
            ioDispatcher = dispatcher,
            monotonicClockMs = { monotonic },
            wallClockMs = { wall },
            zoneIdProvider = { tokyo },
        )
        val bridge = PlaybackStatsPlaybackBridge(recorder)
        fun advance(ms: Long) {
            monotonic += ms
            wall += ms
        }

        bridge.beginTransition("smA", isRetry = false)
        bridge.prepareVideo("smA", 60_000L, 0L)
        bridge.onPlayingChanged(true)
        advance(3_000L)

        // 画質変更など同一動画の再準備ではセッションをリセットしない
        bridge.prepareVideo("smA", 60_000L, 3_000L)
        advance(2_000L)
        recorder.flushPendingDeltas()
        assertEquals(listOf(listOf(PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smA", 5_000L, 1, hour = 12))), store.added)

        // エラー後の再試行でも同じ動画の累計回数を維持する
        bridge.onError()
        bridge.beginTransition("smA", isRetry = true)
        bridge.prepareVideo("smA", 60_000L, 5_000L)
        bridge.onPlayingChanged(true)
        advance(6_000L)
        recorder.flushPendingDeltas()
        assertEquals(PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smA", 6_000L, 0, hour = 12), store.added.last().single())

        // 明示的な開き直しは新しいセッションとして再生回数を数え直す
        bridge.beginTransition("smA", isRetry = false)
        bridge.prepareVideo("smA", 60_000L, 0L)
        bridge.onPlayingChanged(true)
        advance(5_000L)
        recorder.flushPendingDeltas()
        assertEquals(PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smA", 5_000L, 1, hour = 12), store.added.last().single())

        // 別動画への切替は旧区間を閉じてから新しい動画へ紐付ける
        bridge.beginTransition("smB", isRetry = false)
        bridge.prepareVideo("smB", 60_000L, 0L)
        bridge.onPlayingChanged(true)
        advance(5_000L)
        recorder.flushPendingDeltas()
        assertEquals(PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smB", 5_000L, 1, hour = 12), store.added.last().single())
    }

    @Test
    fun `切替失敗時は旧区間を閉じて失敗先へ付け替えず旧動画の時間だけ保存する`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val scope = CoroutineScope(backgroundScope.coroutineContext + dispatcher)
        val store = CollectingStore()
        var monotonic = 0L
        var wall = baseWall
        val recorder = PlaybackStatsRecorder(
            store = store,
            scope = scope,
            ioDispatcher = dispatcher,
            monotonicClockMs = { monotonic },
            wallClockMs = { wall },
            zoneIdProvider = { tokyo },
        )
        val bridge = PlaybackStatsPlaybackBridge(recorder)

        bridge.beginTransition("smA", isRetry = false)
        bridge.prepareVideo("smA", 60_000L, 0L)
        bridge.onPlayingChanged(true)
        monotonic += 3_000L
        wall += 3_000L

        // 切替先の準備に失敗し prepareVideo が呼ばれないまま中断・停止する
        bridge.beginTransition("smB", isRetry = false)
        bridge.onError()
        bridge.closeSession()
        recorder.flushPendingDeltas()
        assertEquals(listOf(listOf(PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smA", 3_000L, 0, hour = 12))), store.added)

        // 失敗後は計測対象がなく、再生イベントだけでは新しい計測を始めない
        bridge.onPlayingChanged(true)
        monotonic += 5_000L
        wall += 5_000L
        bridge.onPlayingChanged(false)
        recorder.flushPendingDeltas()
        assertEquals(1, store.added.size)
    }

    @Test
    fun `アカウント切替で停止した計測は旧動画を閉じ切替だけでは回数を加算しない`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val scope = CoroutineScope(backgroundScope.coroutineContext + dispatcher)
        val store = CollectingStore()
        var monotonic = 0L
        var wall = baseWall
        val recorder = PlaybackStatsRecorder(
            store = store,
            scope = scope,
            ioDispatcher = dispatcher,
            monotonicClockMs = { monotonic },
            wallClockMs = { wall },
            zoneIdProvider = { tokyo },
        )
        val bridge = PlaybackStatsPlaybackBridge(recorder)

        bridge.beginTransition("smA", isRetry = false)
        bridge.prepareVideo("smA", 60_000L, 0L)
        bridge.onPlayingChanged(true)
        monotonic += 3_000L
        wall += 3_000L
        // アカウント切替に伴う停止・解放で旧動画の計測を終了する
        bridge.closeSession()
        recorder.flushPendingDeltas()
        assertEquals(listOf(listOf(PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smA", 3_000L, 0, hour = 12))), store.added)

        // 切替後の新規再生は別セッションとして計測し、2 秒では回数を加算しない
        bridge.beginTransition("smA", isRetry = false)
        bridge.prepareVideo("smA", 60_000L, 0L)
        bridge.onPlayingChanged(true)
        monotonic += 2_000L
        wall += 2_000L
        bridge.onPlayingChanged(false)
        recorder.flushPendingDeltas()
        assertEquals(PlaybackStatsDelta(LocalDate.of(2026, 12, 22), "smA", 2_000L, 0, hour = 12), store.added.last().single())
        assertEquals(0, store.added.flatten().sumOf { it.playCount })
    }
}
