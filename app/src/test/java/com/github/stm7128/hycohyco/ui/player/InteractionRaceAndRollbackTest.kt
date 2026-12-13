package com.github.stm7128.hycohyco.ui.player

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.github.stm7128.hycohyco.data.local.NgPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.PlayerPreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.domain.model.CommentNgConfig
import com.github.stm7128.hycohyco.domain.model.ContentTreeRelatives
import com.github.stm7128.hycohyco.domain.model.LikeResult
import com.github.stm7128.hycohyco.domain.model.LocalPlaylist
import com.github.stm7128.hycohyco.domain.model.QualityPreference
import com.github.stm7128.hycohyco.domain.model.VideoDetail
import com.github.stm7128.hycohyco.domain.model.VideoStreamSession
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.model.VideoTag
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.repository.InteractionRepository
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import com.github.stm7128.hycohyco.domain.repository.VideoRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import com.github.stm7128.hycohyco.player.PlaybackEngine
import com.github.stm7128.hycohyco.player.model.PlaybackState
import com.github.stm7128.hycohyco.ui.shorts.ShortsViewModel
import com.github.stm7128.hycohyco.ui.shorts.submitComment as shortsSubmitComment
import com.github.stm7128.hycohyco.ui.shorts.toggleFollowOwner as shortsToggleFollowOwner
import com.github.stm7128.hycohyco.ui.shorts.toggleLike as shortsToggleLike
import com.github.stm7128.hycohyco.ui.shorts.toggleNicoru as shortsToggleNicoru
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Dispatchers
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
class InteractionRaceAndRollbackTest {

    @Test
    fun `コメント削除失敗時に同一動画内で対象だけを復元し新着コメントやNG変更を巻き戻さない`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val videoRepo = FakeInteractionVideoRepo().apply {
            commentsByVideo["smA"] = listOf(comment("c1", 1_000L, "通常コメント"), comment("c2", 2_000L, "削除予定"))
        }
        val interactionRepo = FakeRaceInteractionRepo()
        val vm = createPlayerViewModel(scope, videoRepo, interactionRepo)

        vm.playVideo("smA")
        awaitState(vm.uiState) { it.videoDetail?.id == "smA" && it.comments.size == 2 }
        assertEquals(listOf("c1", "c2"), vm.uiState.value.comments.map { it.id })

        val deleteGate = CompletableDeferred<Result<Unit>>()
        interactionRepo.deleteCommentQueue += deleteGate
        vm.deleteComment(comment("c2", 2_000L, "削除予定"))
        assertEquals(listOf("c1"), vm.uiState.value.comments.map { it.id })

        // 削除応答待ちの間に新着コメント投稿と NG 設定変更を行う
        interactionRepo.postCommentQueue += CompletableDeferred(Result.success(comment("c3", 3_000L, "新着")))
        vm.submitComment("新着", emptyList())
        vm.updateNgConfig(CommentNgConfig(ngWords = listOf("通常")))
        awaitState(vm.uiState) { !it.isCommentSubmitting && it.comments.any { c -> c.id == "c3" } && it.ngConfig.ngWords == listOf("通常") && it.danmakuRenderItems.size == 1 }
        assertEquals(listOf("c1", "c3"), vm.uiState.value.comments.map { it.id })
        assertEquals(listOf("新着"), vm.uiState.value.danmakuRenderItems.map { it.comment.body })

        deleteGate.complete(Result.failure(IllegalStateException("削除失敗")))
        awaitState(vm.uiState) { it.comments.size == 3 && it.userFeedbackMessage != null }

        assertEquals(listOf("c1", "c2", "c3"), vm.uiState.value.comments.map { it.id })
        assertEquals(listOf("通常"), vm.uiState.value.ngConfig.ngWords)
        assertEquals(listOf("削除予定", "新着"), vm.uiState.value.danmakuRenderItems.map { it.comment.body })
        assertTrue(vm.uiState.value.userFeedbackMessage?.contains("コメント削除失敗") == true)
    }

    @Test
    fun `プレイヤーの動画切替とclose後に旧動画のいいねフォローコメント応答が新状態を上書きしない`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val videoRepo = FakeInteractionVideoRepo().apply {
            commentsByVideo["smA"] = listOf(comment("a1", 1_000L, "A1"), comment("a2", 2_000L, "A2"))
            commentsByVideo["smB"] = listOf(comment("b1", 1_000L, "B1"))
        }
        val interactionRepo = FakeRaceInteractionRepo()
        val vm = createPlayerViewModel(scope, videoRepo, interactionRepo)

        vm.playVideo("smA")
        val likeA = CompletableDeferred<Result<LikeResult>>()
        val followA = CompletableDeferred<Result<Unit>>()
        val postA = CompletableDeferred<Result<CommentItem>>()
        val deleteA = CompletableDeferred<Result<Unit>>()
        val nicoruA = CompletableDeferred<Result<Pair<String, Int>>>()
        interactionRepo.likeQueue += likeA
        interactionRepo.followQueue += followA
        interactionRepo.postCommentQueue += postA
        interactionRepo.deleteCommentQueue += deleteA
        interactionRepo.postNicoruQueue += nicoruA

        vm.toggleLike()
        vm.toggleFollowOwner()
        vm.submitComment("A新着", emptyList())
        vm.toggleNicoru(comment("a1", 1_000L, "A1"))
        vm.deleteComment(comment("a2", 2_000L, "A2"))
        assertTrue(vm.uiState.value.isLikeSubmitting)
        assertTrue(vm.uiState.value.isFollowSubmitting)
        assertTrue(vm.uiState.value.isCommentSubmitting)

        // smB へ切り替えると送信中フラグは即座にリセットされる
        vm.playVideo("smB")
        assertEquals("smB", vm.uiState.value.videoDetail?.id)
        assertFalse(vm.uiState.value.isLikeSubmitting)
        assertFalse(vm.uiState.value.isFollowSubmitting)
        assertFalse(vm.uiState.value.isCommentSubmitting)
        assertFalse(vm.uiState.value.isLiked)
        assertFalse(vm.uiState.value.isOwnerFollowed)

        likeA.complete(Result.success(LikeResult(true, "ありがとう")))
        followA.complete(Result.failure(IllegalStateException("Aフォロー失敗")))
        postA.complete(Result.success(comment("a3", 3_000L, "A3")))
        deleteA.complete(Result.failure(IllegalStateException("A削除失敗")))
        nicoruA.complete(Result.success("n1" to 9))

        assertEquals("smB", vm.uiState.value.videoDetail?.id)
        assertFalse(vm.uiState.value.isLiked)
        assertEquals(0L, vm.uiState.value.likeCount)
        assertNull(vm.uiState.value.likeThanksMessage)
        assertFalse(vm.uiState.value.isOwnerFollowed)
        assertEquals(listOf("b1"), vm.uiState.value.comments.map { it.id })
        assertNull(vm.uiState.value.userFeedbackMessage)

        val likeB = CompletableDeferred<Result<LikeResult>>()
        val followB = CompletableDeferred<Result<Unit>>()
        interactionRepo.likeQueue += likeB
        interactionRepo.followQueue += followB
        vm.toggleLike()
        vm.toggleFollowOwner()
        vm.closePlayer()
        assertFalse(vm.uiState.value.isLikeSubmitting)
        assertFalse(vm.uiState.value.isFollowSubmitting)

        likeB.complete(Result.success(LikeResult(true, "閉鎖後")))
        followB.complete(Result.success(Unit))
        assertNull(vm.uiState.value.videoDetail)
        assertFalse(vm.uiState.value.isLiked)
        assertFalse(vm.uiState.value.isOwnerFollowed)
    }

    @Test
    fun `ショートのページ遷移後に旧ページのいいねフォローコメントニコる応答が次ページを上書きしない`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val videoRepo = FakeInteractionVideoRepo().apply {
            commentsByVideo["ss1"] = listOf(comment("s1", 1_000L, "S1"))
            commentsByVideo["ss2"] = listOf(comment("s2", 1_000L, "S2"))
        }
        val interactionRepo = FakeRaceInteractionRepo()
        val vm = createShortsViewModel(scope, videoRepo, interactionRepo)

        vm.openShortById("ss1", context = null, initialQueue = listOf(summary("ss1"), summary("ss2")))
        awaitState(vm.uiState) { it.activeDetail?.id == "ss1" }

        val like1 = CompletableDeferred<Result<LikeResult>>()
        val follow1 = CompletableDeferred<Result<Unit>>()
        val post1 = CompletableDeferred<Result<CommentItem>>()
        val nicoru1 = CompletableDeferred<Result<Pair<String, Int>>>()
        interactionRepo.likeQueue += like1
        interactionRepo.followQueue += follow1
        interactionRepo.postCommentQueue += post1
        interactionRepo.postNicoruQueue += nicoru1

        vm.shortsToggleLike()
        vm.shortsToggleFollowOwner()
        vm.shortsSubmitComment("S1コメ", emptyList())
        vm.shortsToggleNicoru(comment("s1", 1_000L, "S1"))

        // ss2 へページ遷移
        vm.onPageSettled(1, context = null)
        awaitState(vm.uiState) { it.activeDetail?.id == "ss2" }
        assertFalse(vm.uiState.value.isLikeSubmitting)
        assertFalse(vm.uiState.value.isFollowSubmitting)
        assertFalse(vm.uiState.value.isCommentSubmitting)

        like1.complete(Result.success(LikeResult(true, "SS1")))
        follow1.complete(Result.failure(IllegalStateException("SS1失敗")))
        post1.complete(Result.success(comment("s1_new", 2_000L, "S1新規")))
        nicoru1.complete(Result.success("ns1" to 3))

        assertEquals("ss2", vm.uiState.value.activeDetail?.id)
        assertFalse(vm.uiState.value.isLiked)
        assertNull(vm.uiState.value.likeThanksMessage)
        assertFalse(vm.uiState.value.isOwnerFollowed)
        assertEquals(listOf("s2"), vm.uiState.value.comments.map { it.id })
        assertNull(vm.uiState.value.feedbackMessage)
    }

    private fun createPlayerViewModel(scope: CoroutineScope, videoRepo: VideoRepository, interactionRepo: InteractionRepository): PlayerViewModel {
        val libraryRepo = object : LibraryRepository by unusedProxy() {
            override fun getPlaylists(): Flow<List<LocalPlaylist>> = emptyFlow()
            override suspend fun getLastPosition(videoId: String) = 0L
            override suspend fun saveWatchProgress(videoId: String, title: String, thumbnailUrl: String, durationMs: Long, positionMs: Long, ownerName: String) = Unit
        }
        val tracker = AccountSessionTracker().apply {
            bindSessionFlow(MutableStateFlow(UserSession(userId = 100L, userSessionCookie = "user_session=test")), scope)
        }
        return PlayerViewModel(videoRepo, StubPlaybackEngine(), NgPreferencesDataSource(inMemoryStore()), libraryRepo, interactionRepository = interactionRepo, accountSessionTracker = tracker, requestScope = scope)
    }

    private fun createShortsViewModel(scope: CoroutineScope, videoRepo: VideoRepository, interactionRepo: InteractionRepository): ShortsViewModel {
        val libraryRepo = object : LibraryRepository by unusedProxy() {
            override fun getPlaylists(): Flow<List<LocalPlaylist>> = emptyFlow()
            override suspend fun saveWatchProgress(videoId: String, title: String, thumbnailUrl: String, durationMs: Long, positionMs: Long, ownerName: String) = Unit
        }
        val tracker = AccountSessionTracker().apply {
            bindSessionFlow(MutableStateFlow(UserSession(userId = 100L, userSessionCookie = "user_session=test")), scope)
        }
        return ShortsViewModel(videoRepo, StubPlaybackEngine(), NgPreferencesDataSource(inMemoryStore()), PlayerPreferencesDataSource(inMemoryStore()), libraryRepo, interactionRepo, accountSessionTracker = tracker, requestScope = scope)
    }

    private class FakeInteractionVideoRepo : VideoRepository by unusedProxy() {
        val commentsByVideo = mutableMapOf<String, List<CommentItem>>()
        override suspend fun getVideoDetail(videoId: String, expectedSession: SessionRequestGuard?) =
            Result.success(detail(videoId, ownerId = if (videoId.endsWith("2") || videoId == "smB") 202L else 101L))
        override suspend fun getStreamSession(videoId: String, preferredQualityId: String?, qualityPreference: QualityPreference, expectedSession: SessionRequestGuard?) =
            Result.success(VideoStreamSession(videoId, "https://example.com/$videoId.m3u8", "bid", "720p", "a1"))
        override suspend fun getVideoComments(videoId: String, whenTimestampSec: Long?, expectedSession: SessionRequestGuard?) =
            Result.success(commentsByVideo[videoId].orEmpty())
        override suspend fun getRecommendVideos(videoId: String, expectedSession: SessionRequestGuard?) = Result.success(emptyList<VideoSummary>())
        override suspend fun getContentTreeRelatives(videoId: String, limit: Int) = Result.success(ContentTreeRelatives())
        override suspend fun getShortsPlaylist(seedVideoId: String, expectedSession: SessionRequestGuard?) = Result.success(emptyList<VideoSummary>())
        override suspend fun getRecommendedShorts(limit: Int, expectedSession: SessionRequestGuard?) = Result.success(emptyList<VideoSummary>())
        override suspend fun enrichTagsWithNicodic(tags: List<VideoTag>) = tags
    }

    private class FakeRaceInteractionRepo : InteractionRepository {
        val likeQueue = ArrayDeque<CompletableDeferred<Result<LikeResult>>>()
        val followQueue = ArrayDeque<CompletableDeferred<Result<Unit>>>()
        val postCommentQueue = ArrayDeque<CompletableDeferred<Result<CommentItem>>>()
        val deleteCommentQueue = ArrayDeque<CompletableDeferred<Result<Unit>>>()
        val postNicoruQueue = ArrayDeque<CompletableDeferred<Result<Pair<String, Int>>>>()
        override suspend fun likeVideo(videoId: String, expectedSession: SessionRequestGuard?) = likeQueue.removeFirst().await()
        override suspend fun unlikeVideo(videoId: String, expectedSession: SessionRequestGuard?) = Result.success(Unit)
        override suspend fun followUser(userId: Long, expectedSession: SessionRequestGuard?) = followQueue.removeFirst().await()
        override suspend fun unfollowUser(userId: Long, expectedSession: SessionRequestGuard?) = Result.success(Unit)
        override suspend fun isUserFollowed(userId: Long, expectedSession: SessionRequestGuard?) = Result.success(false)
        override suspend fun postComment(videoId: String, threadId: Long, serverUrl: String, body: String, commands: List<String>, vposMs: Long, expectedSession: SessionRequestGuard?) = postCommentQueue.removeFirst().await()
        override suspend fun deleteComment(videoId: String, threadId: Long, serverUrl: String, commentId: String, commentNo: Long, expectedSession: SessionRequestGuard?) = deleteCommentQueue.removeFirst().await()
        override suspend fun postNicoru(videoId: String, threadId: Long, serverUrl: String, commentNo: Long, commentBody: String, fork: String, expectedSession: SessionRequestGuard?) = postNicoruQueue.removeFirst().await()
        override suspend fun deleteNicoru(nicoruId: String, expectedSession: SessionRequestGuard?) = Result.success(Unit)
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
        fun detail(id: String, ownerId: Long) = VideoDetail(
            id = id, title = id, description = "", durationSeconds = 60L, thumbnailUrl = "",
            viewCount = 1L, commentCount = 0L, mylistCount = 0L, likeCount = 0L, ownerId = ownerId,
            ownerName = "投稿者", defaultThreadId = 1L, nvCommentServer = "https://public.nvcomment.nicovideo.jp",
        )
        fun summary(id: String) = VideoSummary(id, id, 0, 0, 0, 0, 30, "", "", contentType = "short")
        fun comment(id: String, vposMs: Long, body: String) = CommentItem(id = id, no = vposMs / 1000L, vposMs = vposMs, body = body, isMyComment = true)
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
