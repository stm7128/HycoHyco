package com.github.stm7128.hycohyco.ui.shorts

import com.github.stm7128.hycohyco.data.local.NgPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.PlayerPreferencesDataSource
import com.github.stm7128.hycohyco.data.repository.PlaybackStatsRecorder
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsDelta
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsTotal
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.VideoStreamSession
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.repository.PlaybackStatsStore
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.player.PlaybackStatsPlaybackBridge
import com.github.stm7128.hycohyco.player.model.PlaybackState
import com.github.stm7128.hycohyco.ui.player.PlayerQueueBridgeRaceTest as Fixtures
import com.github.stm7128.hycohyco.ui.player.TestPlaybackEngine
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ShortsPlaybackStatsRetryTest {

    private val tokyo: ZoneId = ZoneId.of("Asia/Tokyo")
    private val baseWall = LocalDateTime.of(2026, 12, 22, 12, 0, 0)
        .atZone(tokyo).toInstant().toEpochMilli()

    private class RecordingStore : PlaybackStatsStore {
        val added = mutableListOf<List<PlaybackStatsDelta>>()

        override suspend fun addDeltas(deltas: List<PlaybackStatsDelta>) {
            added += deltas
        }
        override suspend fun getTotalsByPeriod(startDate: LocalDate, endDate: LocalDate): List<PlaybackStatsTotal> = emptyList()
        override suspend fun deleteByVideoIds(videoIds: Collection<String>): Int = 0
        override suspend fun clearAll(): Int = 0
    }

    private class StatsAwareEngine(
        private val recorder: PlaybackStatsRecorder,
    ) : TestPlaybackEngine(initialState = PlaybackState.Idle) {
        private val bridge = PlaybackStatsPlaybackBridge(recorder)
        val completedPrepareCount = java.util.concurrent.atomic.AtomicInteger(0)
        @Volatile var preservingStops = 0
        @Volatile var closingStops = 0

        override fun prepareAndPlay(
            session: VideoStreamSession,
            title: String,
            artist: String,
            thumbnailUrl: String?,
            artworkData: ByteArray?,
            initialPositionMs: Long,
            playWhenReady: Boolean,
            transitionToken: Long?,
        ): Boolean {
            val prepared = super.prepareAndPlay(
                session, title, artist, thumbnailUrl, artworkData, initialPositionMs, playWhenReady, transitionToken
            )
            if (prepared) {
                bridge.prepareVideo(session.videoId, 0L, initialPositionMs)
                bridge.onPlayingChanged(true)
                playbackState.value = PlaybackState.Ready(true, initialPositionMs, liveDurationMs, initialPositionMs)
                completedPrepareCount.incrementAndGet()
            }
            return prepared
        }

        override fun stop() {
            closingStops++
            bridge.closeSession()
            super.stop()
        }

        override fun stopPreservingPlaybackStatsSession() {
            preservingStops++
            bridge.onPlayingChanged(false)
            super.stop()
        }

        fun simulateError() {
            bridge.onError()
            playbackState.value = PlaybackState.Error("通信エラー")
        }
    }

    private class Harness(
        val vm: ShortsViewModel,
        val engine: StatsAwareEngine,
        val recorder: PlaybackStatsRecorder,
        val store: RecordingStore,
        val monotonicMs: LongArray,
        val wallMs: LongArray,
        val vmScope: CoroutineScope,
        val recorderScope: CoroutineScope,
    ) {
        fun advance(ms: Long) {
            monotonicMs[0] += ms
            wallMs[0] += ms
        }

        fun close() {
            vmScope.cancel()
            recorderScope.cancel()
        }

        fun aggregateFor(videoId: String): Pair<Long, Int> {
            val deltas = store.added.flatten().filter { it.videoId == videoId }
            return deltas.sumOf { it.watchDurationMs } to deltas.sumOf { it.playCount }
        }
    }

    private fun createHarness(scheduler: TestCoroutineScheduler): Harness {
        val vmScope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(scheduler))
        val recorderScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val store = RecordingStore()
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
        val engine = StatsAwareEngine(recorder)
        val authFlow = MutableStateFlow(UserSession(userId = 1L, userSessionCookie = "s1"))
        val vm = ShortsViewModel(
            videoRepository = Fixtures.RaceQueueVideoRepo(),
            playbackManager = engine,
            ngPreferencesDataSource = NgPreferencesDataSource(Fixtures.InMemoryStore()),
            playerPreferencesDataSource = PlayerPreferencesDataSource(Fixtures.InMemoryStore()),
            libraryRepository = Fixtures.RaceLibraryRepo(),
            interactionRepository = Fixtures.unusedProxy(),
            accountSessionTracker = AccountSessionTracker(Fixtures.RaceAuthRepo(authFlow), vmScope),
            requestScope = vmScope,
        )
        return Harness(vm, engine, recorder, store, monotonic, wall, vmScope, recorderScope)
    }

    private suspend fun awaitPrepared(h: Harness, expectedPrepareCount: Int) {
        withContext(Dispatchers.Default) {
            withTimeout(WAIT_TIMEOUT_MS) {
                while (
                    h.vm.uiState.value.activeDetail?.id != "ss1" ||
                    h.vm.uiState.value.isLoadingCurrentVideo ||
                    h.engine.completedPrepareCount.get() < expectedPrepareCount
                ) {
                    kotlinx.coroutines.yield()
                }
            }
        }
    }

    @Test
    fun `5秒到達前のショート再試行は同一セッションを維持し再試行後に5秒で1回加算する`() = runTest {
        val h = createHarness(testScheduler)
        try {
            h.vm.openShortById("ss1", context = null, initialQueue = listOf(shortSummary("ss1")))
            awaitPrepared(h, 1)
            h.engine.preservingStops = 0
            h.engine.closingStops = 0
            h.advance(3_000L)
            h.engine.simulateError()

            h.vm.retryPage(0, "ss1", context = null)
            awaitPrepared(h, 2)
            assertEquals(1, h.engine.preservingStops)
            assertEquals(0, h.engine.closingStops)

            h.advance(2_000L)
            h.recorder.flushPendingDeltas()
            assertEquals(5_000L to 1, h.aggregateFor("ss1"))
        } finally {
            h.close()
        }
    }

    @Test
    fun `5秒到達後のショート再試行は同一セッションを維持し再生回数を重複させない`() = runTest {
        val h = createHarness(testScheduler)
        try {
            h.vm.openShortById("ss1", context = null, initialQueue = listOf(shortSummary("ss1")))
            awaitPrepared(h, 1)
            h.engine.preservingStops = 0
            h.engine.closingStops = 0
            h.advance(6_000L)
            h.engine.simulateError()

            h.vm.retryPage(0, "ss1", context = null)
            awaitPrepared(h, 2)
            assertEquals(1, h.engine.preservingStops)
            assertEquals(0, h.engine.closingStops)

            h.advance(5_000L)
            h.recorder.flushPendingDeltas()
            assertEquals(11_000L to 1, h.aggregateFor("ss1"))
        } finally {
            h.close()
        }
    }

    private companion object {
        const val WAIT_TIMEOUT_MS = 5_000L
        fun shortSummary(id: String) = VideoSummary(id, id, 0, 0, 0, 0, 30, "", "", contentType = "short")
    }
}
