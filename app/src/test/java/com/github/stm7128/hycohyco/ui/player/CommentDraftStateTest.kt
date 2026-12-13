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
import com.github.stm7128.hycohyco.ui.shorts.submitComment as shortsSubmitComment
import com.github.stm7128.hycohyco.ui.shorts.toggleCommentInput as shortsToggleCommentInput
import com.github.stm7128.hycohyco.ui.shorts.updateCommentDraft as shortsUpdateCommentDraft
import java.lang.reflect.Proxy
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
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CommentDraftStateTest {

    @Test
    fun `CommentDraftStoreはアカウントと動画ID別に保持し指定動画のみ消去する`() {
        val store = CommentDraftStore()
        val draftA1 = CommentDraft(body = "Aの動画1", colorCommand = "red")
        val draftA2 = CommentDraft(body = "Aの動画2")
        val draftB1 = CommentDraft(body = "Bの動画1")

        store.saveDraft("user:1", "sm1", draftA1)
        store.saveDraft("user:1", "sm2", draftA2)
        store.saveDraft("user:2", "sm1", draftB1)

        assertEquals(draftA1, store.getDraft("user:1", "sm1"))
        assertEquals(draftA2, store.getDraft("user:1", "sm2"))
        assertEquals(draftB1, store.getDraft("user:2", "sm1"))

        store.clearDraft("user:1", "sm1")
        assertEquals(CommentDraft(), store.getDraft("user:1", "sm1"))
        assertEquals(draftA2, store.getDraft("user:1", "sm2"))
        assertEquals(draftB1, store.getDraft("user:2", "sm1"))
    }

    @Test
    fun `通常プレイヤーは未ログイン投稿を拒否し下書きを動画・アカウント別に分離し成功時のみ消去する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val sessionFlow = MutableStateFlow(UserSession())
        val tracker = AccountSessionTracker().apply { bindSessionFlow(sessionFlow, scope) }
        val interactionRepo = FakeCommentInteractionRepo()
        val draftStore = CommentDraftStore()
        val vm = createPlayerVm(scope, tracker, interactionRepo, draftStore)

        vm.playVideo("sm1")
        awaitState(vm.uiState) { it.videoDetail?.id == "sm1" && !it.isLoading }

        assertFalse(vm.uiState.value.isLoggedIn)
        vm.toggleCommentInputSheet(true)
        vm.submitComment("未ログイン送信", listOf("184"))
        assertEquals(0, interactionRepo.postCalls)
        assertTrue(vm.uiState.value.userFeedbackMessage?.contains("ログイン") == true)

        sessionFlow.value = UserSession(userId = 100L, userSessionCookie = "user_session=a")
        awaitState(vm.uiState) { it.isLoggedIn }

        vm.updateCommentDraft(CommentDraft(body = "Aの下書き1", sizeCommand = "big"))
        vm.playVideo("sm2")
        awaitState(vm.uiState) { it.videoDetail?.id == "sm2" && !it.isLoading }
        assertEquals("", vm.uiState.value.activeCommentDraft.body)

        vm.playVideo("sm1")
        awaitState(vm.uiState) { it.videoDetail?.id == "sm1" && !it.isLoading }
        assertEquals("Aの下書き1", vm.uiState.value.activeCommentDraft.body)

        interactionRepo.nextPostResult = Result.failure(IllegalStateException("通信失敗"))
        vm.toggleCommentInputSheet(true)
        vm.submitComment("Aの下書き1", listOf("184", "big"))
        awaitState(vm.uiState) { !it.isCommentSubmitting }
        assertTrue(vm.uiState.value.isCommentInputSheetVisible)
        assertEquals("Aの下書き1", vm.uiState.value.activeCommentDraft.body)

        sessionFlow.value = UserSession(userId = 200L, userSessionCookie = "user_session=b")
        awaitState(vm.uiState) { it.sessionGeneration > 1L && it.activeCommentDraft.body.isEmpty() }

        sessionFlow.value = UserSession(userId = 100L, userSessionCookie = "user_session=a")
        awaitState(vm.uiState) { it.activeCommentDraft.body == "Aの下書き1" }

        interactionRepo.nextPostResult = Result.success(
            CommentItem(id = "real-1", no = 10L, vposMs = 1_000L, body = "Aの下書き1", isMyComment = true)
        )
        vm.submitComment("Aの下書き1", listOf("184", "big"))
        awaitState(vm.uiState) { !it.isCommentSubmitting && !it.isCommentInputSheetVisible }
        assertEquals("", vm.uiState.value.activeCommentDraft.body)
        assertEquals("", draftStore.getDraft("user:100", "sm1").body)
    }

    @Test
    fun `ショート画面でも失敗時は下書きを保持し投稿成功時のみ消去する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val sessionFlow = MutableStateFlow(UserSession(userId = 300L, userSessionCookie = "user_session=s"))
        val tracker = AccountSessionTracker().apply { bindSessionFlow(sessionFlow, scope) }
        val interactionRepo = FakeCommentInteractionRepo()
        val draftStore = CommentDraftStore()
        val vm = createShortsVm(scope, tracker, interactionRepo, draftStore)

        vm.openShortById("ss1", context = null)
        awaitState(vm.uiState) { it.activeDetail?.id == "ss1" && !it.isLoadingCurrentVideo }

        vm.shortsToggleCommentInput(true)
        vm.shortsUpdateCommentDraft(CommentDraft(body = "ショート草"))
        interactionRepo.nextPostResult = Result.failure(IllegalStateException("一時失敗"))
        vm.shortsSubmitComment("ショート草", listOf("184"))
        awaitState(vm.uiState) { !it.isCommentSubmitting }
        assertTrue(vm.uiState.value.isCommentInputVisible)
        assertEquals("ショート草", vm.uiState.value.activeCommentDraft.body)

        interactionRepo.nextPostResult = Result.success(
            CommentItem(id = "real-s1", no = 20L, vposMs = 500L, body = "ショート草", isMyComment = true)
        )
        vm.shortsSubmitComment("ショート草", listOf("184"))
        awaitState(vm.uiState) { !it.isCommentSubmitting && !it.isCommentInputVisible }
        assertEquals("", vm.uiState.value.activeCommentDraft.body)
        assertEquals("", draftStore.getDraft("user:300", "ss1").body)
    }

    private fun createPlayerVm(
        scope: CoroutineScope,
        tracker: AccountSessionTracker,
        interactionRepo: InteractionRepository,
        draftStore: CommentDraftStore,
    ): PlayerViewModel {
        val libraryRepo = object : LibraryRepository by unusedProxy() {
            override fun getPlaylists(): Flow<List<LocalPlaylist>> = emptyFlow()
            override suspend fun getLastPosition(videoId: String) = 0L
            override suspend fun saveWatchProgress(videoId: String, title: String, thumbnailUrl: String, durationMs: Long, positionMs: Long, ownerName: String) = Unit
        }
        return PlayerViewModel(
            videoRepository = FakeVideoRepo(),
            playbackManager = StubPlaybackEngine(),
            ngPreferencesDataSource = NgPreferencesDataSource(inMemoryStore()),
            libraryRepository = libraryRepo,
            interactionRepository = interactionRepo,
            accountSessionTracker = tracker,
            commentDraftStore = draftStore,
            requestScope = scope,
        )
    }

    private fun createShortsVm(
        scope: CoroutineScope,
        tracker: AccountSessionTracker,
        interactionRepo: InteractionRepository,
        draftStore: CommentDraftStore,
    ): ShortsViewModel {
        val libraryRepo = object : LibraryRepository by unusedProxy() {
            override fun getPlaylists(): Flow<List<LocalPlaylist>> = emptyFlow()
            override suspend fun saveWatchProgress(videoId: String, title: String, thumbnailUrl: String, durationMs: Long, positionMs: Long, ownerName: String) = Unit
        }
        return ShortsViewModel(
            videoRepository = FakeVideoRepo(),
            playbackManager = StubPlaybackEngine(),
            ngPreferencesDataSource = NgPreferencesDataSource(inMemoryStore()),
            playerPreferencesDataSource = PlayerPreferencesDataSource(inMemoryStore()),
            libraryRepository = libraryRepo,
            interactionRepository = interactionRepo,
            accountSessionTracker = tracker,
            commentDraftStore = draftStore,
            requestScope = scope,
        )
    }

    private class FakeVideoRepo : VideoRepository by unusedProxy() {
        override suspend fun getVideoDetail(videoId: String, expectedSession: SessionRequestGuard?) =
            Result.success(
                VideoDetail(
                    id = videoId, title = videoId, description = "", durationSeconds = 60L, thumbnailUrl = "",
                    viewCount = 1L, commentCount = 0L, mylistCount = 0L, likeCount = 0L, ownerId = 10L,
                    ownerName = "投稿者", defaultThreadId = 1L, nvCommentServer = "https://public.nvcomment.nicovideo.jp",
                )
            )
        override suspend fun getStreamSession(videoId: String, preferredQualityId: String?, qualityPreference: QualityPreference, expectedSession: SessionRequestGuard?) =
            Result.success(VideoStreamSession(videoId, "https://example.com/$videoId.m3u8", "bid", "720p", "a1"))
        override suspend fun getVideoComments(videoId: String, whenTimestampSec: Long?, expectedSession: SessionRequestGuard?) =
            Result.success(emptyList<CommentItem>())
        override suspend fun getRecommendVideos(videoId: String, expectedSession: SessionRequestGuard?) =
            Result.success(emptyList<VideoSummary>())
        override suspend fun getContentTreeRelatives(videoId: String, limit: Int) =
            Result.success(ContentTreeRelatives())
        override suspend fun getShortsPlaylist(seedVideoId: String, expectedSession: SessionRequestGuard?) =
            Result.success(emptyList<VideoSummary>())
        override suspend fun getRecommendedShorts(limit: Int, expectedSession: SessionRequestGuard?) =
            Result.success(emptyList<VideoSummary>())
        override suspend fun enrichTagsWithNicodic(tags: List<VideoTag>) = tags
    }

    private class FakeCommentInteractionRepo : InteractionRepository by unusedProxy() {
        var postCalls = 0
        var nextPostResult: Result<CommentItem> = Result.failure(IllegalStateException("unset"))
        override suspend fun isUserFollowed(userId: Long, expectedSession: SessionRequestGuard?) = Result.success(false)
        override suspend fun postComment(videoId: String, threadId: Long, serverUrl: String, body: String, commands: List<String>, vposMs: Long, expectedSession: SessionRequestGuard?): Result<CommentItem> {
            postCalls++
            return nextPostResult
        }
    }

    private class StubPlaybackEngine : PlaybackEngine by unusedProxy() {
        override val playbackState = MutableStateFlow<PlaybackState>(PlaybackState.Ready(true, 1_000L, 60_000L, 1_000L))
        override val isRepeatOne = false
        override val currentPlaybackSpeed = 1.0f
        override val currentPositionMs = 1_000L
        override var shouldPlayWhenReady = true
        override fun setAudioCoexistence(enabled: Boolean) = Unit
        override fun prepareAndPlay(session: VideoStreamSession, title: String, artist: String, thumbnailUrl: String?, artworkData: ByteArray?, initialPositionMs: Long, playWhenReady: Boolean) = Unit
        override fun setPlaybackSpeed(speed: Float) = Unit
        override fun setRepeatOne(enabled: Boolean) = Unit
        override fun stop() = Unit
    }

    private companion object {
        fun inMemoryStore(): DataStore<Preferences> = object : DataStore<Preferences> {
            private val state = MutableStateFlow(emptyPreferences())
            override val data = state
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
                transform(state.value).also { state.value = it }
        }
        suspend fun <T> awaitState(flow: StateFlow<T>, predicate: (T) -> Boolean) {
            val deadline = System.nanoTime() + 2_000_000_000L
            while (!predicate(flow.value)) {
                if (System.nanoTime() > deadline) error("条件待機タイムアウト: ${flow.value}")
                withContext(Dispatchers.IO) { Thread.sleep(5) }
            }
        }
        inline fun <reified T> unusedProxy(): T = T::class.java.let { t ->
            t.cast(Proxy.newProxyInstance(t.classLoader, arrayOf(t)) { _, m, _ -> error("想定外: ${m.name}") })!!
        }
    }
}
