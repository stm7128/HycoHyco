package com.github.stm7128.hycohyco.ui.player

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.github.stm7128.hycohyco.data.local.NgPreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.domain.model.ContentTreeRelatives
import com.github.stm7128.hycohyco.domain.model.LocalPlaylist
import com.github.stm7128.hycohyco.domain.model.QualityPreference
import com.github.stm7128.hycohyco.domain.model.VideoDetail
import com.github.stm7128.hycohyco.domain.model.VideoStreamSession
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.model.VideoTag
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import com.github.stm7128.hycohyco.domain.repository.VideoRepository
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import com.github.stm7128.hycohyco.player.NicoPlaybackTransitionGuard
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
 * M68-F6（P09, P11, P13, P18）：初回画質変更の旧位置非混入・切替中 closePlayer・playWhenReady=false・保存先行順序/連続画質世代。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayerTransitionEdgeCasesTest {

    @Test
    fun `P09_P18_初回準備中画質変更で旧位置混入を防ぎ連続画質要求の旧世代を破棄する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val repo = FakeEdgeVideoRepo()
        val engine = TestPlaybackEngine(initialState = PlaybackState.Ready(true, 45_000L, 120_000L, 45_000L))
        val vm = createViewModel(scope, repo, engine)

        // 先行動画 A が 45_000ms にあった状態で、B へ切替
        repo.detailDeferreds["smB"] = CompletableDeferred(Result.success(detail("smB")))
        val initialB = CompletableDeferred<Result<VideoStreamSession>>()
        val stream360 = CompletableDeferred<Result<VideoStreamSession>>()
        val stream1080 = CompletableDeferred<Result<VideoStreamSession>>()
        repo.streamDeferreds["smB"] = ArrayDeque(listOf(initialB, stream360, stream1080))

        vm.playVideo("smB")
        advanceUntilIdle()
        assertTrue(engine.isTransitioning)

        // B の初回準備完了前に画質変更を連続発行 (360p -> 1080p)
        vm.changeQuality("360p")
        vm.changeQuality("1080p")
        advanceUntilIdle()

        // 古い initialB / 360p が後から返っても破棄され、最新の 1080p だけが initialPositionMs=0L で適用される
        initialB.complete(Result.success(stream("smB", "720p")))
        stream360.complete(Result.success(stream("smB", "360p")))
        advanceUntilIdle()
        assertTrue(engine.isTransitioning)
        assertEquals(0, engine.prepareInvocationCount)

        stream1080.complete(Result.success(stream("smB", "1080p")))
        advanceUntilIdle()
        assertFalse(engine.isTransitioning)
        assertEquals(1, engine.prepareInvocationCount)
        assertEquals("1080p", vm.uiState.value.selectedQualityId)
        assertEquals("旧位置 45_000ms が混入しないこと", 0L, engine.livePositionMs)
    }

    @Test
    fun `P11_Transitioning中にclosePlayerを呼ぶと読み込み中止とTransitioning即解除が行われる`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val repo = FakeEdgeVideoRepo()
        val pendingDetail = CompletableDeferred<Result<VideoDetail>>()
        repo.detailDeferreds["smLoad"] = pendingDetail
        val engine = TestPlaybackEngine(initialState = PlaybackState.Idle)
        val vm = createViewModel(scope, repo, engine)

        vm.playVideo("smLoad")
        assertTrue(engine.isTransitioning)
        assertEquals("smLoad", vm.uiState.value.activeVideoId)

        vm.closePlayer()
        advanceUntilIdle()
        assertFalse(engine.isTransitioning)
        assertNull(vm.uiState.value.activeVideoId)
        assertFalse(vm.uiState.value.isLoading)

        pendingDetail.complete(Result.success(detail("smLoad")))
        advanceUntilIdle()
        assertEquals(0, engine.prepareInvocationCount)
    }

    @Test
    fun `P13_playWhenReadyFalseのprepareAndPlayでも遷移解除を短絡せず停止準備状態を維持する`() {
        val guard = NicoPlaybackTransitionGuard(sessionExtrasFactory = { null })
        guard.beginTransition(token = 10L, targetVideoId = "sm1", targetTitle = "T", targetArtist = "A", desiredPlayWhenReady = true)
        assertTrue(guard.resolveForPrepare(10L))
        // playWhenReady=false であっても completeTransition により遷移解除されるべきで短絡しない
        guard.completeTransition(10L)
        assertFalse(guard.isTransitioning)

        val engine = TestPlaybackEngine(initialState = PlaybackState.Idle)
        engine.beginTransition(transitionToken = 20L, targetVideoId = "sm2", desiredPlayWhenReady = false)
        assertTrue(
            engine.prepareAndPlay(
                session = stream("sm2", "720p"),
                title = "sm2",
                artist = "u",
                playWhenReady = false,
                transitionToken = 20L,
            ),
        )
        assertFalse(engine.isTransitioning)
        assertFalse(engine.shouldPlayWhenReady)
    }

    @Test
    fun `P18_動画切替時は旧動画の進捗保存を行ってから新動画詳細取得へ進む`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val eventLog = mutableListOf<String>()
        val repo = object : FakeEdgeVideoRepo() {
            override suspend fun getVideoDetail(videoId: String, expectedSession: SessionRequestGuard?): Result<VideoDetail> {
                eventLog += "detail:$videoId"
                return super.getVideoDetail(videoId, expectedSession)
            }
        }
        val libRepo = object : LibraryRepository by unusedProxy() {
            override fun getPlaylists(): Flow<List<LocalPlaylist>> = emptyFlow()
            override suspend fun getLastPosition(videoId: String) = 0L
            override suspend fun saveWatchProgress(videoId: String, title: String, thumbnailUrl: String, durationMs: Long, positionMs: Long, ownerName: String) {
                eventLog += "save:$videoId"
            }
        }
        val engine = TestPlaybackEngine(initialState = PlaybackState.Idle, livePositionMs = 25_000L, liveDurationMs = 120_000L)
        val vm = PlayerViewModel(
            videoRepository = repo,
            playbackManager = engine,
            ngPreferencesDataSource = NgPreferencesDataSource(inMemoryStore()),
            libraryRepository = libRepo,
            requestScope = scope,
        )

        vm.playVideo("smA")
        advanceUntilIdle()
        // READY 到達時の自動保存を消化してログをクリアした上で再生位置を進め、動画切替時の順序を厳密検証
        engine.playbackState.value = PlaybackState.Ready(true, 1_000L, 120_000L, 1_000L)
        advanceUntilIdle()
        eventLog.clear()
        engine.livePositionMs = 25_000L
        vm.playVideo("smB")
        advanceUntilIdle()

        val saveAIndex = eventLog.indexOf("save:smA")
        val detailBIndex = eventLog.indexOf("detail:smB")
        assertTrue("save:smA が記録されること: $eventLog", saveAIndex >= 0)
        assertTrue("detail:smB より先に save:smA が実行されること: $eventLog", saveAIndex < detailBIndex)
    }

    private fun createViewModel(scope: CoroutineScope, repo: FakeEdgeVideoRepo, engine: TestPlaybackEngine): PlayerViewModel {
        val libRepo = object : LibraryRepository by unusedProxy() {
            override fun getPlaylists(): Flow<List<LocalPlaylist>> = emptyFlow()
            override suspend fun getLastPosition(videoId: String) = 0L
            override suspend fun saveWatchProgress(videoId: String, title: String, thumbnailUrl: String, durationMs: Long, positionMs: Long, ownerName: String) = Unit
        }
        return PlayerViewModel(
            videoRepository = repo,
            playbackManager = engine,
            ngPreferencesDataSource = NgPreferencesDataSource(inMemoryStore()),
            libraryRepository = libRepo,
            requestScope = scope,
        )
    }

    private open class FakeEdgeVideoRepo : VideoRepository by transitionEdgeUnusedProxy() {
        val detailDeferreds = mutableMapOf<String, CompletableDeferred<Result<VideoDetail>>>()
        val streamDeferreds = mutableMapOf<String, ArrayDeque<CompletableDeferred<Result<VideoStreamSession>>>>()
        override suspend fun getVideoDetail(videoId: String, expectedSession: SessionRequestGuard?) =
            detailDeferreds.getOrPut(videoId) { CompletableDeferred(Result.success(edgeDetail(videoId))) }.await()
        override suspend fun getStreamSession(videoId: String, preferredQualityId: String?, qualityPreference: QualityPreference, expectedSession: SessionRequestGuard?) =
            streamDeferreds[videoId]?.removeFirstOrNull()?.await() ?: Result.success(edgeStream(videoId, preferredQualityId ?: "720p"))
        override suspend fun getVideoComments(videoId: String, whenTimestampSec: Long?, expectedSession: SessionRequestGuard?) = Result.success(emptyList<CommentItem>())
        override suspend fun getRecommendVideos(videoId: String, expectedSession: SessionRequestGuard?) = Result.success(emptyList<VideoSummary>())
        override suspend fun getContentTreeRelatives(videoId: String, limit: Int) = Result.success(ContentTreeRelatives())
        override suspend fun enrichTagsWithNicodic(tags: List<VideoTag>) = tags
    }

    private fun detail(id: String) = edgeDetail(id)
    private fun stream(id: String, q: String) = edgeStream(id, q)
    private fun inMemoryStore(): DataStore<Preferences> = object : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        override val data = state
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences) =
            transform(state.value).also { state.value = it }
    }
    private inline fun <reified T> unusedProxy(): T = transitionEdgeUnusedProxy()
}

private fun edgeDetail(id: String) = VideoDetail(id, id, "", 120L, "", 1L, 0L, 0L, 0L, ownerName = "u")
private fun edgeStream(id: String, q: String) = VideoStreamSession(id, "https://example.com/$id-$q.m3u8", q, q, "a")
private inline fun <reified T> transitionEdgeUnusedProxy(): T = T::class.java.let { t ->
    t.cast(Proxy.newProxyInstance(t.classLoader, arrayOf(t)) { _, m, _ -> error("想定外: ${m.name}") })!!
}
