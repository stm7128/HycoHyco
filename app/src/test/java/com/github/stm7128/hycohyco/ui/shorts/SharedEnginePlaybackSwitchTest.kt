package com.github.stm7128.hycohyco.ui.shorts

import com.github.stm7128.hycohyco.data.local.NgPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.PlayerPreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.QualityPreference
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.VideoDetail
import com.github.stm7128.hycohyco.domain.model.VideoStreamSession
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.repository.VideoRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import com.github.stm7128.hycohyco.player.PlaybackQueueBridge
import com.github.stm7128.hycohyco.player.QueueSkipAvailability
import com.github.stm7128.hycohyco.ui.player.PlaybackQueueLaunchPlan
import com.github.stm7128.hycohyco.ui.player.PlaybackQueueOrigin
import com.github.stm7128.hycohyco.ui.player.PlayerDisplayMode
import com.github.stm7128.hycohyco.ui.player.PlayerQueueBridgeRaceTest as Fixtures
import com.github.stm7128.hycohyco.ui.player.PlayerViewModel
import com.github.stm7128.hycohyco.ui.player.TestPlaybackEngine
import com.github.stm7128.hycohyco.ui.player.buildPlaybackQueuePlan
import com.github.stm7128.hycohyco.ui.player.playQueueWithPlan
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 通常プレイヤーとショートが同一の [TestPlaybackEngine]・[PlaybackQueueBridge] を共有する切替回帰テスト。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SharedEnginePlaybackSwitchTest {

    private class RecordingEngine : TestPlaybackEngine() {
        val ops = java.util.concurrent.CopyOnWriteArrayList<String>()
        override fun prepareAndPlay(
            session: VideoStreamSession,
            title: String,
            artist: String,
            thumbnailUrl: String?,
            artworkData: ByteArray?,
            initialPositionMs: Long,
            playWhenReady: Boolean,
            transitionToken: Long?,
        ): Boolean = super.prepareAndPlay(
            session, title, artist, thumbnailUrl, artworkData, initialPositionMs, playWhenReady, transitionToken
        ).also { if (it) ops.add("prepare:${session.videoId}") }

        override fun setPlaybackSpeed(speed: Float) {
            super.setPlaybackSpeed(speed)
            ops.add("speed:$speed")
        }

        override fun setRepeatOne(enabled: Boolean) {
            super.setRepeatOne(enabled)
            ops.add("repeat:$enabled")
        }

        override fun stop() {
            super.stop()
            ops.add("stop")
        }
    }

    private fun createPair(
        scope: CoroutineScope,
        engine: RecordingEngine,
        bridge: PlaybackQueueBridge,
        repo: VideoRepository,
    ): Pair<PlayerViewModel, ShortsViewModel> {
        val auth = Fixtures.RaceAuthRepo(MutableStateFlow(UserSession(userId = 1L, userSessionCookie = "s1")))
        val lib = Fixtures.RaceLibraryRepo()
        val tracker = AccountSessionTracker(authRepository = auth, scope = scope)
        val playerVm = PlayerViewModel(
            videoRepository = repo,
            playbackManager = engine,
            ngPreferencesDataSource = NgPreferencesDataSource(Fixtures.InMemoryStore()),
            libraryRepository = lib,
            playerPreferencesDataSource = PlayerPreferencesDataSource(Fixtures.InMemoryStore()),
            accountSessionTracker = tracker,
            requestScope = scope,
            playbackQueueBridge = bridge,
        )
        val shortsVm = ShortsViewModel(
            videoRepository = repo,
            playbackManager = engine,
            ngPreferencesDataSource = NgPreferencesDataSource(Fixtures.InMemoryStore()),
            playerPreferencesDataSource = PlayerPreferencesDataSource(Fixtures.InMemoryStore()),
            libraryRepository = lib,
            interactionRepository = Fixtures.unusedProxy(),
            accountSessionTracker = tracker,
            requestScope = scope,
            playbackQueueBridge = bridge,
        )
        return playerVm to shortsVm
    }

    @Test
    fun `通常からショート経由で通常へ戻ると共有エンジンの速度とリピートとBridgeが復帰する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val engine = RecordingEngine()
        val bridge = PlaybackQueueBridge()
        val (playerVm, shortsVm) = createPair(scope, engine, bridge, Fixtures.RaceQueueVideoRepo())

        playerVm.playQueueWithPlan(threePlan("sm2"))
        runCurrent()
        engine.setPlaybackSpeed(1.5f)
        engine.setRepeatOne(false)
        assertEquals(ACTIVE_BOTH, bridge.availability.value)
        assertEquals("sm2", engine.lastPreparedVideoId)

        // ショート開始: 退避・Bridge クリア・stop・repeatOne=true・speed=1.0f・prepare(ss1)
        shortsVm.openShortById("ss1", context = null)
        withContext(Dispatchers.Default) {
            withTimeout(WAIT_TIMEOUT_MS) {
                while (
                    shortsVm.uiState.value.activeDetail?.id != "ss1" ||
                    shortsVm.uiState.value.isLoadingCurrentVideo ||
                    engine.lastPreparedVideoId != "ss1"
                ) {
                    kotlinx.coroutines.yield()
                }
            }
        }
        assertEquals(QueueSkipAvailability(), bridge.availability.value)
        assertTrue(engine.isRepeatOne)
        assertEquals(1.0f, engine.currentPlaybackSpeed)
        assertEquals("ss1", engine.lastPreparedVideoId)

        // ショート停止: 速度とリピートを復元して stop
        shortsVm.stopShortsPlayback()
        runCurrent()
        assertEquals(1.5f, engine.currentPlaybackSpeed)
        assertFalse(engine.isRepeatOne)
        assertEquals("stop", engine.ops.last())

        // 通常復帰: sm3 を再生し Bridge 前後スキップが復活する
        playerVm.playQueueWithPlan(threePlan("sm3"))
        runCurrent()
        assertEquals("sm3", engine.lastPreparedVideoId)
        assertEquals(QueueSkipAvailability(isQueueActive = true, canSkipPrevious = true, canSkipNext = false), bridge.availability.value)
        assertTrue(bridge.requestSkipPrevious())
        runCurrent()
        assertEquals("sm2", engine.lastPreparedVideoId)
        assertEquals(ACTIVE_BOTH, bridge.availability.value)
    }

    @Test
    fun `ショート読込中に離脱して通常再生へ移った後の旧ショート遅延応答は共有エンジンに触れない`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val engine = RecordingEngine()
        val bridge = PlaybackQueueBridge()
        val pendingShortDetail = CompletableDeferred<Result<VideoDetail>>()
        val repo = object : VideoRepository by Fixtures.RaceQueueVideoRepo() {
            override suspend fun getVideoDetail(videoId: String, expectedSession: SessionRequestGuard?): Result<VideoDetail> {
                if (videoId == "ssSlow") {
                    return withContext(NonCancellable) { pendingShortDetail.await() }
                }
                return Result.success(VideoDetail(videoId, videoId, "", 60L, "", 1L, 0L, 0L, 0L, ownerName = "u"))
            }
            override suspend fun getStreamSession(
                videoId: String, preferredQualityId: String?, qualityPreference: QualityPreference, expectedSession: SessionRequestGuard?,
            ) = Result.success(VideoStreamSession(videoId, "https://example.com/$videoId.m3u8", "b", "720p", "a"))
        }
        val (playerVm, shortsVm) = createPair(scope, engine, bridge, repo)

        shortsVm.openShortById("ssSlow", context = null)
        runCurrent()
        shortsVm.stopShortsPlayback()
        runCurrent()

        playerVm.playQueueWithPlan(threePlan("sm2"))
        runCurrent()
        val opsAfterNormal = engine.ops.size
        assertEquals("sm2", engine.lastPreparedVideoId)
        assertEquals(ACTIVE_BOTH, bridge.availability.value)

        // 旧ショートの遅延詳細が後から完了しても共有エンジンを停止・再準備しない
        pendingShortDetail.complete(Result.success(VideoDetail("ssSlow", "遅いショート", "", 30L, "", 1L, 0L, 0L, 0L, ownerName = "u")))
        runCurrent()
        assertEquals(opsAfterNormal, engine.ops.size)
        assertEquals("sm2", engine.lastPreparedVideoId)
        assertEquals(ACTIVE_BOTH, bridge.availability.value)
        assertTrue(bridge.requestSkipNext())
    }

    @Test
    fun `外部停止は共有エンジン上のショート読込と通常キューの両方を停止する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + StandardTestDispatcher(testScheduler))
        val engine = RecordingEngine()
        val bridge = PlaybackQueueBridge()
        val pendingFeed = CompletableDeferred<Result<List<VideoSummary>>>()
        val repo = object : VideoRepository by Fixtures.RaceQueueVideoRepo() {
            override suspend fun getRecommendedShorts(limit: Int, expectedSession: SessionRequestGuard?) =
                withContext(NonCancellable) { pendingFeed.await() }
        }
        val (playerVm, shortsVm) = createPair(scope, engine, bridge, repo)
        runCurrent()

        playerVm.playQueueWithPlan(threePlan("sm2"))
        runCurrent()
        assertEquals(ACTIVE_BOTH, bridge.availability.value)

        shortsVm.ensureTabFeedLoaded(context = null)
        runCurrent()
        assertTrue(shortsVm.uiState.value.isLoadingFeed)

        engine.stopFromSession()
        runCurrent()
        assertEquals(PlayerDisplayMode.HIDDEN, playerVm.uiState.value.displayMode)
        assertTrue(playerVm.uiState.value.playbackQueue.isEmpty())
        assertEquals(QueueSkipAvailability(), bridge.availability.value)
        assertFalse(shortsVm.uiState.value.isLoadingFeed)

        pendingFeed.complete(Result.success(listOf(VideoSummary("ssLate", "遅延", 0, 0, 0, 0, 30, "", "", contentType = "short"))))
        runCurrent()
        assertTrue(shortsVm.uiState.value.items.isEmpty())
    }

    private fun threePlan(startId: String): PlaybackQueueLaunchPlan {
        val videos = listOf("sm1", "sm2", "sm3").map { VideoSummary(it, it, 0, 0, 0, 0, 60, "", "") }
        return buildPlaybackQueuePlan(videos, videos.first { it.contentId == startId }, PlaybackQueueOrigin.PLAYLIST)!!
    }

    private companion object {
        const val WAIT_TIMEOUT_MS = 5_000L
        val ACTIVE_BOTH = QueueSkipAvailability(isQueueActive = true, canSkipPrevious = true, canSkipNext = true)
    }
}
