package com.github.stm7128.hycohyco.ui.player

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.github.stm7128.hycohyco.data.local.NgPreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.domain.model.ContentTreeRelatives
import com.github.stm7128.hycohyco.domain.model.LocalPlaylist
import com.github.stm7128.hycohyco.domain.model.QualityPreference
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.VideoDetail
import com.github.stm7128.hycohyco.domain.model.VideoStreamSession
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.model.VideoTag
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import com.github.stm7128.hycohyco.domain.repository.VideoRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import com.github.stm7128.hycohyco.player.PlaybackQueueBridge
import com.github.stm7128.hycohyco.player.QueueSkipAvailability
import com.github.stm7128.hycohyco.player.model.PlaybackState
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M68-F7 Step 1 の再生競合・READY 進捗保護・OS STOP スナップショット保存回帰テスト。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayerFinalStabilizationTest {

    @Test
    fun `F-B01_初回ストリームと画質変更ストリームの双方が未完了でアカウント切替しても遷移が残留しない`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val authFlow = MutableStateFlow(UserSession(userId = 1L, userSessionCookie = "s1"))
        val tracker = AccountSessionTracker(authRepository = FakeAuthRepo(authFlow), scope = scope)
        val repo = FakeFinalVideoRepo()
        val engine = TestPlaybackEngine(initialState = PlaybackState.Idle)
        val initialStream = CompletableDeferred<Result<VideoStreamSession>>()
        val qualityStream = CompletableDeferred<Result<VideoStreamSession>>()
        repo.detailDeferreds["smQ"] = CompletableDeferred(Result.success(detail("smQ", 180L)))
        repo.streamDeferreds["smQ"] = ArrayDeque(listOf(initialStream, qualityStream))
        val vm = createViewModel(scope, repo, engine, sessionTracker = tracker)

        vm.playVideo("smQ")
        advanceUntilIdle()
        vm.changeQuality("1080p")
        advanceUntilIdle()
        assertTrue(engine.isTransitioning)

        // initialStream も qualityStream も未完了のままアカウント B へ切替
        authFlow.value = UserSession(userId = 2L, userSessionCookie = "s2")
        advanceUntilIdle()
        assertFalse(engine.isTransitioning)
        assertFalse(vm.uiState.value.isLoading)

        // 切替後に両ストリームが遅延完了しても準備されない
        initialStream.complete(Result.success(stream("smQ", "720p")))
        qualityStream.complete(Result.success(stream("smQ", "1080p")))
        advanceUntilIdle()
        assertEquals(0, engine.prepareInvocationCount)
        assertFalse(engine.isTransitioning)
    }

    @Test
    fun `F-R03_READY未到達のBuffering中にclosePlayerまたは別動画切替しても履歴保存されない`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val repo = FakeFinalVideoRepo()
        val libRepo = RecordingLibraryRepo()
        val engine = TestPlaybackEngine(initialState = PlaybackState.Idle, livePositionMs = 45_000L, liveDurationMs = 120_000L)
        val vm = createViewModel(scope, repo, engine, libraryRepo = libRepo)

        repo.detailDeferreds["smBuf1"] = CompletableDeferred(Result.success(detail("smBuf1", 120L)))
        repo.streamDeferreds["smBuf1"] = ArrayDeque(listOf(CompletableDeferred(Result.success(stream("smBuf1")))))
        vm.playVideo("smBuf1")
        advanceUntilIdle()
        assertEquals("smBuf1", vm.requestCoordinator.preparedVideoId)
        assertFalse(vm.requestCoordinator.hasReachedReadyForCurrentVideo)

        // Ready に到達する前に別動画へ切り替え -> smBuf1 の進捗は保存されない
        repo.detailDeferreds["smBuf2"] = CompletableDeferred(Result.success(detail("smBuf2", 120L)))
        repo.streamDeferreds["smBuf2"] = ArrayDeque(listOf(CompletableDeferred(Result.success(stream("smBuf2")))))
        vm.playVideo("smBuf2")
        advanceUntilIdle()
        assertTrue(libRepo.saved.none { it.first == "smBuf1" })

        // Buffering のまま closePlayer -> smBuf2 も保存されない
        vm.closePlayer()
        advanceUntilIdle()
        assertTrue(libRepo.saved.isEmpty())
    }

    @Test
    fun `F-R05_F7-B01_OS_STOP受信時に停止前位置を保存しUIとキューとBridgeを完全初期化する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val repo = FakeFinalVideoRepo()
        val libRepo = RecordingLibraryRepo()
        val bridge = PlaybackQueueBridge()
        val engine = TestPlaybackEngine(initialState = PlaybackState.Idle, livePositionMs = 0L, liveDurationMs = 900_000L)
        val vm = createViewModel(scope, repo, engine, libraryRepo = libRepo, playbackQueueBridge = bridge)

        repo.detailDeferreds["sm1"] = CompletableDeferred(Result.success(detail("sm1", 900L)))
        repo.streamDeferreds["sm1"] = ArrayDeque(listOf(CompletableDeferred(Result.success(stream("sm1")))))
        vm.setPlaybackQueue(listOf("sm1", "sm2"), origin = PlaybackQueueOrigin.PLAYLIST)
        vm.playVideo("sm1", queueMode = PlaybackStartQueueMode.KEEP_EXISTING)
        advanceUntilIdle()
        engine.liveDurationMs = 900_000L
        engine.playbackState.value = PlaybackState.Ready(true, 1_000L, 900_000L, 1_000L)
        advanceUntilIdle()
        assertTrue(bridge.availability.value.isQueueActive)

        // 10分(600,000ms)地点で OS STOP 受信（stop() により engine の livePositionMs は 0 に消える）
        libRepo.saved.clear()
        engine.livePositionMs = 600_000L
        engine.stopFromSession()
        advanceUntilIdle()

        val savedRecord = libRepo.saved.single { it.first == "sm1" }
        assertEquals(600_000L, savedRecord.second)
        assertEquals(900_000L, savedRecord.third)
        val ui = vm.uiState.value
        assertEquals(PlayerDisplayMode.HIDDEN, ui.displayMode)
        assertNull(ui.activeVideoId)
        assertNull(ui.videoDetail)
        assertTrue(ui.playbackQueue.isEmpty())
        assertEquals(PlaybackQueueOrigin.NONE, ui.queueOrigin)
        assertNull(ui.resolvedCurrentVideoId)
        assertFalse(ui.isLoading)
        assertEquals(QueueSkipAvailability(), bridge.availability.value)

        // 遷移中の OS STOP では未準備動画を保存しない
        libRepo.saved.clear()
        repo.detailDeferreds["smNext"] = CompletableDeferred()
        vm.playVideo("smNext")
        assertTrue(engine.isTransitioning)
        engine.stopFromSession()
        advanceUntilIdle()
        assertTrue(libRepo.saved.isEmpty())
        assertEquals(PlayerDisplayMode.HIDDEN, vm.uiState.value.displayMode)
    }

    private fun createViewModel(
        scope: CoroutineScope,
        repo: FakeFinalVideoRepo,
        engine: TestPlaybackEngine,
        libraryRepo: RecordingLibraryRepo = RecordingLibraryRepo(),
        sessionTracker: AccountSessionTracker? = null,
        playbackQueueBridge: PlaybackQueueBridge? = null,
    ) = PlayerViewModel(
        videoRepository = repo,
        playbackManager = engine,
        ngPreferencesDataSource = NgPreferencesDataSource(inMemoryStore()),
        libraryRepository = libraryRepo,
        accountSessionTracker = sessionTracker,
        requestScope = scope,
        playbackQueueBridge = playbackQueueBridge,
    )

    private class FakeAuthRepo(override val userSession: MutableStateFlow<UserSession>) : AuthRepository by unusedProxy()

    private class RecordingLibraryRepo : LibraryRepository by unusedProxy() {
        val saved = mutableListOf<Triple<String, Long, Long>>()
        override fun getPlaylists(): Flow<List<LocalPlaylist>> = emptyFlow()
        override suspend fun getLastPosition(videoId: String): Long = 0L
        override suspend fun saveWatchProgress(videoId: String, title: String, thumbnailUrl: String, durationMs: Long, positionMs: Long, ownerName: String) {
            saved += Triple(videoId, positionMs, durationMs)
        }
    }

    private class FakeFinalVideoRepo : VideoRepository by unusedProxy() {
        val detailDeferreds = mutableMapOf<String, CompletableDeferred<Result<VideoDetail>>>()
        val streamDeferreds = mutableMapOf<String, ArrayDeque<CompletableDeferred<Result<VideoStreamSession>>>>()
        override suspend fun getVideoDetail(videoId: String, expectedSession: SessionRequestGuard?) =
            detailDeferreds.getOrPut(videoId) { CompletableDeferred(Result.success(detail(videoId, 120L))) }.await()
        override suspend fun getStreamSession(videoId: String, preferredQualityId: String?, qualityPreference: QualityPreference, expectedSession: SessionRequestGuard?) =
            streamDeferreds[videoId]?.removeFirstOrNull()?.await() ?: Result.success(stream(videoId))
        override suspend fun getVideoComments(videoId: String, whenTimestampSec: Long?, expectedSession: SessionRequestGuard?) = Result.success(emptyList<CommentItem>())
        override suspend fun getRecommendVideos(videoId: String, expectedSession: SessionRequestGuard?) = Result.success(emptyList<VideoSummary>())
        override suspend fun getContentTreeRelatives(videoId: String, limit: Int) = Result.success(ContentTreeRelatives())
        override suspend fun enrichTagsWithNicodic(tags: List<VideoTag>) = tags
    }

    private companion object {
        fun detail(id: String, durationSec: Long) = VideoDetail(id, id, "", durationSec, "", 1L, 0L, 0L, 0L, ownerName = "u")
        fun stream(id: String, quality: String = "720p") = VideoStreamSession(id, "https://example.com/$id-$quality.m3u8", "b", quality, "a")
        fun inMemoryStore(): DataStore<Preferences> = object : DataStore<Preferences> {
            private val state = MutableStateFlow(emptyPreferences())
            override val data = state
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
                transform(state.value).also { state.value = it }
        }
        inline fun <reified T> unusedProxy(): T = T::class.java.let { t ->
            t.cast(Proxy.newProxyInstance(t.classLoader, arrayOf(t)) { _, m, _ -> error("想定外: ${m.name}") })!!
        }
    }
}
