package com.github.stm7128.hycohyco.ui.player

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.github.stm7128.hycohyco.data.local.NgPreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.domain.model.ContentTreeRelatives
import com.github.stm7128.hycohyco.domain.model.LocalPlaylist
import com.github.stm7128.hycohyco.domain.model.QualityPreference
import com.github.stm7128.hycohyco.domain.model.VideoDetail
import com.github.stm7128.hycohyco.domain.model.VideoStreamSession
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.model.VideoTag
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.domain.repository.DownloadRepository
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import com.github.stm7128.hycohyco.domain.repository.VideoRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import com.github.stm7128.hycohyco.domain.usecase.OfflinePlaybackData
import com.github.stm7128.hycohyco.domain.usecase.OfflinePlaybackResolver
import com.github.stm7128.hycohyco.player.model.PlaybackState
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
 * M68-F1 の OS 停止伝搬・遷移ライフサイクル解放・進捗スナップショット・オフライン失敗保護の回帰テスト（FR-01, FR-03〜FR-06）。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayerTransitionStopAndProgressTest {

    @Test
    fun `FR-01_切替中のOS停止後に遅延ストリームが返っても再生が復活せずIdleを維持する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val repo = FakeTransitionVideoRepo()
        val engine = TestPlaybackEngine(initialState = PlaybackState.Idle)
        val vm = createViewModel(scope, repo, engine)

        repo.detailDeferreds["smA"] = CompletableDeferred(Result.success(detail("smA")))
        repo.streamDeferreds["smA"] = ArrayDeque(listOf(CompletableDeferred(Result.success(stream("smA")))))
        vm.playVideo("smA")
        advanceUntilIdle()
        assertEquals(1, engine.prepareInvocationCount)
        assertEquals("smA", engine.lastPreparedVideoId)

        // B への切替中にストリーム取得を遅延させた状態で OS STOP を実行
        val delayedStreamB = CompletableDeferred<Result<VideoStreamSession>>()
        repo.detailDeferreds["smB"] = CompletableDeferred(Result.success(detail("smB")))
        repo.streamDeferreds["smB"] = ArrayDeque(listOf(delayedStreamB))
        vm.playVideo("smB")
        advanceUntilIdle()
        assertTrue(engine.isTransitioning)

        engine.stopFromSession()
        assertFalse(engine.isTransitioning)
        assertNull(vm.uiState.value.activeVideoId)
        assertFalse(vm.uiState.value.isLoading)

        // STOP 後に遅延していた B のストリーム応答が成功しても再生されない
        delayedStreamB.complete(Result.success(stream("smB")))
        advanceUntilIdle()
        assertEquals(1, engine.prepareInvocationCount)
        assertEquals(PlaybackState.Idle, engine.playbackState.value)
        assertFalse(engine.prepareAndPlay(stream("smB"), "B", transitionToken = 2L))
    }

    @Test
    fun `FR-03_AからBさらにCへの連打中にBが失敗してもCの遷移が維持され再生に成功する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val repo = FakeTransitionVideoRepo()
        val engine = TestPlaybackEngine(initialState = PlaybackState.Idle)
        val vm = createViewModel(scope, repo, engine)

        val detailB = CompletableDeferred<Result<VideoDetail>>()
        val detailC = CompletableDeferred<Result<VideoDetail>>()
        val streamC = CompletableDeferred<Result<VideoStreamSession>>()
        repo.detailDeferreds["smB"] = detailB
        repo.detailDeferreds["smC"] = detailC
        repo.streamDeferreds["smC"] = ArrayDeque(listOf(streamC))

        vm.playVideo("smB")
        vm.playVideo("smC")
        detailB.complete(Result.failure(IllegalStateException("B の遅延失敗")))
        advanceUntilIdle()

        assertTrue(engine.isTransitioning)
        assertEquals("smC", vm.uiState.value.activeVideoId)

        detailC.complete(Result.success(detail("smC")))
        streamC.complete(Result.success(stream("smC")))
        advanceUntilIdle()

        assertFalse(engine.isTransitioning)
        assertEquals("smC", engine.lastPreparedVideoId)
        assertEquals("smC", vm.uiState.value.videoDetail?.id)
    }

    @Test
    fun `FR-04_ViewModel破棄と初回準備前画質変更中のアカウント切替で遷移残留を防ぐ`() = runTest {
        val scopeA = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler))
        val repoA = FakeTransitionVideoRepo()
        val engineA = TestPlaybackEngine(initialState = PlaybackState.Idle)
        repoA.detailDeferreds["smA"] = CompletableDeferred()
        val store = ViewModelStore()
        @Suppress("UNCHECKED_CAST")
        val vmA = ViewModelProvider(
            store,
            object : ViewModelProvider.Factory {
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    createViewModel(scopeA, repoA, engineA) as T
            },
        )[PlayerViewModel::class.java]
        vmA.playVideo("smA")
        assertTrue(engineA.isTransitioning)
        store.clear()
        scopeA.cancel()
        assertFalse(engineA.isTransitioning)

        val scopeB = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val authFlow = MutableStateFlow(UserSession(userId = 1L, userSessionCookie = "s1"))
        val tracker = AccountSessionTracker(authRepository = FakeAuthRepo(authFlow), scope = scopeB)
        val repoB = FakeTransitionVideoRepo()
        val engineB = TestPlaybackEngine(initialState = PlaybackState.Idle)
        val initialStream = CompletableDeferred<Result<VideoStreamSession>>()
        val qualityStream = CompletableDeferred<Result<VideoStreamSession>>()
        repoB.detailDeferreds["smQ"] = CompletableDeferred(Result.success(detail("smQ")))
        repoB.streamDeferreds["smQ"] = ArrayDeque(listOf(initialStream, qualityStream))
        val vmB = createViewModel(scopeB, repoB, engineB, sessionTracker = tracker)

        vmB.playVideo("smQ")
        advanceUntilIdle()
        vmB.changeQuality("1080p")
        advanceUntilIdle()
        initialStream.complete(Result.success(stream("smQ")))
        advanceUntilIdle()
        assertTrue(engineB.isTransitioning)

        authFlow.value = UserSession(userId = 2L, userSessionCookie = "s2")
        advanceUntilIdle()
        assertFalse(engineB.isTransitioning)
        assertFalse(vmB.uiState.value.isLoading)
    }

    @Test
    fun `FR-05_FR-06_進捗保存はライブ位置とEnded尺を同期採取し初回エラー時は履歴保存しない`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val repo = FakeTransitionVideoRepo()
        val engine = TestPlaybackEngine(initialState = PlaybackState.Idle, livePositionMs = 120_000L, liveDurationMs = 200_000L)
        val libraryRepo = RecordingLibraryRepo()
        val vm = createViewModel(scope, repo, engine, libraryRepo)

        repo.detailDeferreds["smLive"] = CompletableDeferred(Result.success(detail("smLive", durationSec = 200L)))
        repo.streamDeferreds["smLive"] = ArrayDeque(listOf(CompletableDeferred(Result.success(stream("smLive")))))
        vm.playVideo("smLive")
        advanceUntilIdle()

        // UI の再生位置は 90s でも、ライブ位置 120s が優先保存される
        engine.livePositionMs = 90_000L
        engine.playbackState.value = PlaybackState.Ready(true, 90_000L, 200_000L, 90_000L)
        advanceUntilIdle()
        engine.livePositionMs = 120_000L

        repo.detailDeferreds["smEnd"] = CompletableDeferred(Result.success(detail("smEnd", durationSec = 180L)))
        repo.streamDeferreds["smEnd"] = ArrayDeque(listOf(CompletableDeferred(Result.success(stream("smEnd")))))
        vm.playVideo("smEnd")
        advanceUntilIdle()
        assertEquals(120_000L, libraryRepo.saved.last { it.first == "smLive" }.second)

        // Ready 到達後に Ended 状態での閉鎖時も durationMs=0L ではなく 180s で保存される
        engine.livePositionMs = 10_000L
        engine.liveDurationMs = 180_000L
        engine.playbackState.value = PlaybackState.Ready(true, 10_000L, 180_000L, 10_000L)
        advanceUntilIdle()
        engine.playbackState.value = PlaybackState.Ended
        advanceUntilIdle()
        vm.closePlayer()
        advanceUntilIdle()
        val endedRecord = libraryRepo.saved.last { it.first == "smEnd" }
        assertEquals(180_000L, endedRecord.second)
        assertEquals(180_000L, endedRecord.third)

        // オフライン動画が STATE_READY 未到達で非同期エラーになると履歴保存されない
        val beforeCount = libraryRepo.saved.size
        val localVm = createViewModel(scope, repo, engine, libraryRepo)
        val offlineData = OfflinePlaybackData("smOff", "オフライン", 90_000L, "u", "/v.mp4", "/a.m4a", null, emptyList(), isAudioOnly = false)
        PlayerOfflinePlaybackHelper.playOffline(
            viewModel = localVm,
            offline = offlineData,
            isStillCurrent = { true },
            onPrepared = { localVm.requestCoordinator.markInitialVideoPrepared(localVm.requestCoordinator.beginPlayback(PlaybackStartRequest("smOff"))) },
        )
        assertEquals(beforeCount, libraryRepo.saved.size)
        engine.playbackState.value = PlaybackState.Error("デコードエラー")
        advanceUntilIdle()
        assertNull(localVm.requestCoordinator.preparedVideoId)
        assertEquals("デコードエラー", localVm.uiState.value.errorMessage)
        localVm.closePlayer()
        advanceUntilIdle()
        assertEquals(beforeCount, libraryRepo.saved.size)
    }

    private fun createViewModel(
        scope: CoroutineScope,
        repo: FakeTransitionVideoRepo,
        engine: TestPlaybackEngine,
        libraryRepo: RecordingLibraryRepo = RecordingLibraryRepo(),
        sessionTracker: AccountSessionTracker? = null,
        offlineResolver: OfflinePlaybackResolver? = null,
    ) = PlayerViewModel(
        videoRepository = repo,
        playbackManager = engine,
        ngPreferencesDataSource = NgPreferencesDataSource(inMemoryStore()),
        libraryRepository = libraryRepo,
        offlinePlaybackResolver = offlineResolver,
        accountSessionTracker = sessionTracker,
        requestScope = scope,
    )

    private class FakeAuthRepo(
        override val userSession: MutableStateFlow<UserSession>,
    ) : AuthRepository by unusedProxy()

    private class RecordingLibraryRepo : LibraryRepository by unusedProxy() {
        val saved = mutableListOf<Triple<String, Long, Long>>()
        override fun getPlaylists(): Flow<List<LocalPlaylist>> = emptyFlow()
        override suspend fun getLastPosition(videoId: String): Long = 0L
        override suspend fun saveWatchProgress(
            videoId: String,
            title: String,
            thumbnailUrl: String,
            durationMs: Long,
            positionMs: Long,
            ownerName: String,
        ) {
            saved += Triple(videoId, positionMs, durationMs)
        }
    }

    private class FakeTransitionVideoRepo : VideoRepository by unusedProxy() {
        val detailDeferreds = mutableMapOf<String, CompletableDeferred<Result<VideoDetail>>>()
        val streamDeferreds = mutableMapOf<String, ArrayDeque<CompletableDeferred<Result<VideoStreamSession>>>>()
        override suspend fun getVideoDetail(videoId: String, expectedSession: SessionRequestGuard?) =
            detailDeferreds.getOrPut(videoId) { CompletableDeferred(Result.success(detail(videoId))) }.await()
        override suspend fun getStreamSession(videoId: String, preferredQualityId: String?, qualityPreference: QualityPreference, expectedSession: SessionRequestGuard?) =
            streamDeferreds[videoId]?.removeFirstOrNull()?.await() ?: Result.success(stream(videoId))
        override suspend fun getVideoComments(videoId: String, whenTimestampSec: Long?, expectedSession: SessionRequestGuard?) =
            Result.success(emptyList<CommentItem>())
        override suspend fun getRecommendVideos(videoId: String, expectedSession: SessionRequestGuard?) = Result.success(emptyList<VideoSummary>())
        override suspend fun getContentTreeRelatives(videoId: String, limit: Int) = Result.success(ContentTreeRelatives())
        override suspend fun enrichTagsWithNicodic(tags: List<VideoTag>) = tags
    }

    private companion object {
        fun detail(id: String, durationSec: Long = 120L) =
            VideoDetail(id, id, "", durationSec, "", 1L, 0L, 0L, 0L, ownerName = "u")
        fun stream(id: String) =
            VideoStreamSession(id, "https://example.com/$id.m3u8", "b", "720p", "a")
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
