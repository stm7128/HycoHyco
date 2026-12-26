package com.github.stm7128.hycohyco.ui.player

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.github.stm7128.hycohyco.data.local.NgPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.PlayerPreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.domain.model.ContentTreeRelatives
import com.github.stm7128.hycohyco.domain.model.LocalPlaylist
import com.github.stm7128.hycohyco.domain.model.QualityPreference
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.VideoDetail
import com.github.stm7128.hycohyco.domain.model.VideoStreamSession
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.model.VideoTag
import com.github.stm7128.hycohyco.domain.repository.InteractionRepository
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import com.github.stm7128.hycohyco.domain.repository.VideoRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import com.github.stm7128.hycohyco.player.PlaybackEngine
import com.github.stm7128.hycohyco.player.model.PlaybackState
import com.github.stm7128.hycohyco.ui.shorts.ShortsViewModel
import com.github.stm7128.hycohyco.data.repository.PlaybackStatsRecorder
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsDelta
import com.github.stm7128.hycohyco.domain.repository.PlaybackStatsStore
import com.github.stm7128.hycohyco.player.PlaybackStatsPlaybackBridge
import java.lang.reflect.Proxy
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerCommentSessionIsolationTest {

    @Test
    fun `アカウント切替時に既存コメントの所有情報とニコ済み状態が即座に初期化され遅延過去ログ応答は破棄される`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val scope = CoroutineScope(backgroundScope.coroutineContext + dispatcher)
        val sessionFlow = MutableStateFlow(UserSession(userId = 100L, userSessionCookie = "cookieA"))
        val tracker = AccountSessionTracker().apply { bindSessionFlow(sessionFlow, scope) }
        val repo = FakeSessionCommentRepo()
        val vm = createPlayerVm(scope, repo, tracker, danmakuDispatcher = dispatcher)

        repo.commentsHandler = { _, _, guard ->
            when (guard?.userId) {
                100L -> CompletableDeferred(
                    Result.success(listOf(CommentItem("c1", 1L, 500L, "A自コメ", isMyComment = true, nicoruId = "nicA")))
                )
                200L -> repo.bCommentsDeferred ?: CompletableDeferred(
                    Result.success(listOf(CommentItem("c1", 1L, 500L, "B視点", isMyComment = false, nicoruId = null)))
                )
                300L -> repo.cCommentsDeferred ?: CompletableDeferred(Result.success(emptyList()))
                else -> CompletableDeferred(Result.success(emptyList()))
            }
        }

        vm.playVideo("sm1")
        awaitState(vm.uiState) { it.videoDetail?.id == "sm1" && it.comments.singleOrNull()?.isMyComment == true }
        assertTrue(vm.uiState.value.danmakuRenderItems.single().comment.isMyComment)

        // B の再取得を待機させたままセッションを切り替えると、即時に A の isMyComment / nicoruId と弾幕枠が消える
        val bDeferred = CompletableDeferred<Result<List<CommentItem>>>()
        repo.bCommentsDeferred = bDeferred
        sessionFlow.value = UserSession(userId = 200L, userSessionCookie = "cookieB")

        awaitState(vm.uiState) { it.sessionGeneration > 0L && it.comments.singleOrNull()?.isMyComment == false && it.comments.single().nicoruId == null }
        assertFalse(vm.uiState.value.danmakuRenderItems.single().comment.isMyComment)

        // 古いセッション A 時代に発行した過去ログ取得が遅れて成功しても B の画面へ反映されない
        val pastA = CompletableDeferred<Result<List<CommentItem>>>()
        repo.pastCommentsDeferred = pastA
        val pastLogJob = CompletableDeferred<Unit>()
        // B で先に過去ログ要求を実行して旧結果を待つケース
        bDeferred.complete(Result.success(listOf(CommentItem("cB", 2L, 600L, "B最新", isMyComment = false, nicoruId = null))))
        awaitState(vm.uiState) { it.comments.singleOrNull()?.id == "cB" }

        val genBeforeC = vm.uiState.value.sessionGeneration
        val delayedCComments = CompletableDeferred<Result<List<CommentItem>>>()
        repo.cCommentsDeferred = delayedCComments
        vm.loadPastComments(1_700_000_000L, "2023/11/15")
        sessionFlow.value = UserSession(userId = 300L, userSessionCookie = "cookieC")
        pastA.complete(Result.success(listOf(CommentItem("cOld", 9L, 100L, "遅延過去ログ", isMyComment = true, nicoruId = "n9"))))
        pastLogJob.complete(Unit)
        awaitState(vm.uiState) { it.sessionGeneration > genBeforeC && !it.isCommentLoading }

        assertFalse(vm.uiState.value.comments.any { it.id == "cOld" })
        assertNull(vm.uiState.value.pastLogDateLabel)
        assertFalse(vm.uiState.value.isCommentLoading)

        // セッション切替に伴う通常コメント再取得が遅れて到着しても、後から実行した過去ログ表示を上書きしない
        repo.pastCommentsDeferred = CompletableDeferred(
            Result.success(listOf(CommentItem("cPast", 3L, 200L, "過去ログ表示中", isMyComment = false, nicoruId = null)))
        )
        vm.loadPastComments(1_700_000_000L, "2023/11/15")
        awaitState(vm.uiState) { it.pastLogDateLabel == "2023/11/15" && !it.isCommentLoading }
        delayedCComments.complete(Result.success(listOf(CommentItem("cLateC", 10L, 400L, "遅延通常C", isMyComment = false, nicoruId = null))))
        assertEquals("2023/11/15", vm.uiState.value.pastLogDateLabel)
        assertEquals("cPast", vm.uiState.value.comments.single().id)

        val stalledPast = CompletableDeferred<Result<List<CommentItem>>>()
        try {
            repo.pastCommentsDeferred = stalledPast
            vm.loadPastComments(1_700_100_000L, "2023/11/16")
            awaitState(vm.uiState) { it.isCommentLoading }

            val genBeforeD = vm.uiState.value.sessionGeneration
            sessionFlow.value = UserSession(userId = 400L, userSessionCookie = "cookieD")
            awaitState(vm.uiState) { it.sessionGeneration > genBeforeD }
            assertFalse(vm.uiState.value.isCommentLoading)
        } finally {
            stalledPast.cancel()
        }
    }

    @Test
    fun `Shortsオーバーレイ再生中のアカウント切替でも既存コメントの所有状態と弾幕が即初期化される`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val sessionFlow = MutableStateFlow(UserSession(userId = 100L, userSessionCookie = "cookieA"))
        val tracker = AccountSessionTracker().apply { bindSessionFlow(sessionFlow, scope) }
        val bShortsDeferred = CompletableDeferred<Result<List<CommentItem>>>()
        val repo = FakeSessionCommentRepo().apply {
            commentsHandler = { _, _, guard ->
                if (guard?.userId == 100L) {
                    CompletableDeferred(Result.success(listOf(CommentItem("s1", 1L, 300L, "A短", isMyComment = true, nicoruId = "nsA"))))
                } else {
                    bShortsDeferred
                }
            }
        }
        val shortsVm = createShortsVm(scope, repo, tracker)
        shortsVm.openShortById("ss1", null)
        shortsVm.onPageSettled(0, null)
        awaitState(shortsVm.uiState) { it.comments.singleOrNull()?.isMyComment == true }

        sessionFlow.value = UserSession(userId = 200L, userSessionCookie = "cookieB")
        awaitState(shortsVm.uiState) { it.sessionGeneration > 0L && it.comments.none { c -> c.isMyComment || c.nicoruId != null } }
        assertTrue(shortsVm.uiState.value.danmakuItems.none { it.comment.isMyComment })

        bShortsDeferred.complete(Result.success(listOf(CommentItem("s1", 1L, 300L, "B短", isMyComment = false, nicoruId = null))))
        awaitState(shortsVm.uiState) { it.comments.singleOrNull()?.body == "B短" && !it.isLoadingCurrentVideo }
        assertFalse(shortsVm.uiState.value.comments.single().isMyComment)
        assertNull(shortsVm.uiState.value.comments.single().nicoruId)
    }

    @Test
    fun `通常動画の再生を継続したアカウント切替では前後の3秒と2秒を合算して1回だけ計上する`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val scope = CoroutineScope(backgroundScope.coroutineContext + dispatcher)
        val sessions = MutableStateFlow(UserSession(userId = 100L, userSessionCookie = "cookieA"))
        val tracker = AccountSessionTracker().apply { bindSessionFlow(sessions, scope) }
        val saved = mutableListOf<PlaybackStatsDelta>()
        val store = object : PlaybackStatsStore by unusedProxy() {
            override suspend fun addDeltas(deltas: List<PlaybackStatsDelta>) { saved.addAll(deltas) }
        }
        var elapsed = 0L
        val recorder = PlaybackStatsRecorder(
            store, scope, dispatcher,
            monotonicClockMs = { elapsed }, wallClockMs = { elapsed }, zoneIdProvider = { ZoneOffset.UTC },
        )
        val engine = TestPlaybackEngine(statsBridge = PlaybackStatsPlaybackBridge(recorder))
        val vm = createPlayerVm(scope, FakeSessionCommentRepo(), tracker, engine, danmakuDispatcher = dispatcher)
        vm.playVideo("sm1")
        awaitState(vm.uiState) { !it.isLoading && engine.lastPreparedVideoId == "sm1" }
        val before = vm.uiState.value.sessionGeneration
        elapsed = 3_000L
        sessions.value = UserSession(userId = 200L, userSessionCookie = "cookieB")
        awaitState(vm.uiState) { it.sessionGeneration > before && it.sessionGeneration == tracker.currentState.generation }
        assertEquals(200L, tracker.currentState.session.userId)
        elapsed = 5_000L
        recorder.flushPendingDeltas()
        assertEquals(1, engine.prepareInvocationCount)
        assertTrue(engine.shouldPlayWhenReady)
        assertEquals(listOf(PlaybackStatsDelta(LocalDate.ofEpochDay(0), "sm1", 5_000L, 1, hour = 0)), saved)
    }

    private fun createPlayerVm(
        scope: CoroutineScope,
        repo: VideoRepository,
        tracker: AccountSessionTracker,
        engine: PlaybackEngine = StubPlaybackEngine(),
        danmakuDispatcher: CoroutineDispatcher = Dispatchers.Default,
    ): PlayerViewModel {
        val libraryRepo = object : LibraryRepository by unusedProxy() {
            override fun getPlaylists(): Flow<List<LocalPlaylist>> = emptyFlow()
            override suspend fun getLastPosition(videoId: String) = 0L
            override suspend fun saveWatchProgress(videoId: String, title: String, thumbnailUrl: String, durationMs: Long, positionMs: Long, ownerName: String) = Unit
        }
        return PlayerViewModel(
            repo,
            engine,
            NgPreferencesDataSource(inMemoryStore()),
            libraryRepo,
            accountSessionTracker = tracker,
            requestScope = scope,
            danmakuDispatcher = danmakuDispatcher,
        )
    }

    private fun createShortsVm(scope: CoroutineScope, repo: VideoRepository, tracker: AccountSessionTracker): ShortsViewModel {
        val libraryRepo = object : LibraryRepository by unusedProxy() {
            override fun getPlaylists(): Flow<List<LocalPlaylist>> = emptyFlow()
            override suspend fun saveWatchProgress(videoId: String, title: String, thumbnailUrl: String, durationMs: Long, positionMs: Long, ownerName: String) = Unit
        }
        return ShortsViewModel(repo, StubPlaybackEngine(), NgPreferencesDataSource(inMemoryStore()), PlayerPreferencesDataSource(inMemoryStore()), libraryRepo, object : InteractionRepository by unusedProxy() {
            override suspend fun isUserFollowed(userId: Long, expectedSession: SessionRequestGuard?) = Result.success(false)
        }, accountSessionTracker = tracker, requestScope = scope)
    }

    private class FakeSessionCommentRepo : VideoRepository by unusedProxy() {
        var bCommentsDeferred: CompletableDeferred<Result<List<CommentItem>>>? = null
        var cCommentsDeferred: CompletableDeferred<Result<List<CommentItem>>>? = null
        var pastCommentsDeferred: CompletableDeferred<Result<List<CommentItem>>>? = null
        var commentsHandler: (String, Long?, SessionRequestGuard?) -> CompletableDeferred<Result<List<CommentItem>>> = { _, _, _ ->
            CompletableDeferred(Result.success(emptyList()))
        }
        override suspend fun getVideoDetail(videoId: String, expectedSession: SessionRequestGuard?) =
            Result.success(VideoDetail(videoId, videoId, "", 60L, "", 1L, 0L, 0L, 0L, ownerId = 1L, ownerName = "u"))
        override suspend fun getStreamSession(videoId: String, preferredQualityId: String?, qualityPreference: QualityPreference, expectedSession: SessionRequestGuard?) =
            Result.success(VideoStreamSession(videoId, "https://example.com/$videoId.m3u8", "b", "720p", "a"))
        override suspend fun getVideoComments(videoId: String, whenTimestampSec: Long?, expectedSession: SessionRequestGuard?): Result<List<CommentItem>> =
            if (whenTimestampSec != null && pastCommentsDeferred != null) {
                pastCommentsDeferred!!.await()
            } else {
                commentsHandler(videoId, whenTimestampSec, expectedSession).await()
            }
        override suspend fun getRecommendVideos(videoId: String, expectedSession: SessionRequestGuard?) = Result.success(emptyList<VideoSummary>())
        override suspend fun getContentTreeRelatives(videoId: String, limit: Int) = Result.success(ContentTreeRelatives())
        override suspend fun getShortsPlaylist(seedVideoId: String, expectedSession: SessionRequestGuard?) = Result.success(emptyList<VideoSummary>())
        override suspend fun getRecommendedShorts(limit: Int, expectedSession: SessionRequestGuard?) = Result.success(emptyList<VideoSummary>())
        override suspend fun enrichTagsWithNicodic(tags: List<VideoTag>) = tags
    }

    private class StubPlaybackEngine : TestPlaybackEngine()

    private companion object {
        fun inMemoryStore(): DataStore<Preferences> = object : DataStore<Preferences> {
            private val state = MutableStateFlow(emptyPreferences())
            override val data = state
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
                transform(state.value).also { state.value = it }
        }
        suspend fun <T> awaitState(flow: StateFlow<T>, predicate: (T) -> Boolean) {
            val deadline = System.nanoTime() + 5_000_000_000L
            while (!predicate(flow.value)) {
                if (System.nanoTime() > deadline) error("タイムアウト: ${flow.value}")
                withContext(Dispatchers.IO) { Thread.sleep(5) }
            }
        }
        inline fun <reified T> unusedProxy(): T = T::class.java.let { t ->
            t.cast(Proxy.newProxyInstance(t.classLoader, arrayOf(t)) { _, m, _ -> error("想定外: ${m.name}") })!!
        }
    }
}
