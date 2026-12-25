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
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import com.github.stm7128.hycohyco.domain.repository.VideoRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import com.github.stm7128.hycohyco.player.PlaybackQueueBridge
import com.github.stm7128.hycohyco.player.QueueSkipAvailability
import com.github.stm7128.hycohyco.ui.shorts.ShortsViewModel
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.time.Duration.Companion.seconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 再生キューと [PlaybackQueueBridge] の状態遷移・遅延通知・所有者交代・セッション切替・取消の決定的回帰テスト。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayerQueueBridgeLifecycleTest {

    @Test
    fun `通常再生からショート遷移後の遅延通知では再有効化されず通常復帰とスキップ先が一致する`() = runTest(timeout = 5.seconds) {
        val scope = CoroutineScope(backgroundScope.coroutineContext + StandardTestDispatcher(testScheduler))
        val bridge = PlaybackQueueBridge()
        val repo = DelayedQueueVideoRepo()
        val libRepo = FakeLifecycleLibraryRepo()
        val authFlow = MutableStateFlow(UserSession(userId = 1L, userSessionCookie = "s1"))
        val tracker = AccountSessionTracker(authRepository = FakeLifecycleAuthRepo(authFlow), scope = scope)
        val playerVm = createPlayerVm(scope, bridge, repo, libRepo, tracker)
        val shortsVm = createShortsVm(scope, bridge, repo, libRepo, tracker)

        val sm2Detail = CompletableDeferred<Result<VideoDetail>>()
        val sm2Comments = CompletableDeferred<Result<List<CommentItem>>>()
        repo.detailDeferreds["sm2"] = sm2Detail
        repo.commentDeferreds["sm2"] = sm2Comments

        val plan = threeItemPlan()
        playerVm.playQueueWithPlan(plan)
        runCurrent()
        assertEquals(QueueSkipAvailability(isQueueActive = true, canSkipPrevious = true, canSkipNext = true), bridge.availability.value)

        // ショート開始で Bridge がクリアされる
        shortsVm.openShortById("ss1", context = null)
        runCurrent()
        assertEquals(QueueSkipAvailability(), bridge.availability.value)

        // ショート開始後に通常再生の遅延詳細・コメントが到着しても可否が復活しない
        sm2Detail.complete(Result.success(sampleDetail("sm2")))
        sm2Comments.complete(Result.success(emptyList()))
        runCurrent()
        // コメント処理は Dispatchers.Default も使うため、仮想時間の期限を設けず runTest の実時間制限で待つ。
        playerVm.uiState.first { it.videoDetail?.id == "sm2" && !it.isCommentLoading }
        runCurrent()
        assertEquals(QueueSkipAvailability(), bridge.availability.value)

        // 通常再生へ復帰すると再有効化され、前後スキップが正しい動画へ遷移する
        playerVm.playQueueWithPlan(plan)
        runCurrent()
        assertEquals(QueueSkipAvailability(isQueueActive = true, canSkipPrevious = true, canSkipNext = true), bridge.availability.value)
        assertTrue(bridge.requestSkipNext())
        runCurrent()
        assertEquals("sm3", playerVm.uiState.value.resolvedCurrentVideoId)
        assertEquals(QueueSkipAvailability(isQueueActive = true, canSkipPrevious = true, canSkipNext = false), bridge.availability.value)

        assertTrue(bridge.requestSkipPrevious())
        runCurrent()
        assertEquals("sm2", playerVm.uiState.value.resolvedCurrentVideoId)

        // 終了で無効化される
        playerVm.closePlayer()
        runCurrent()
        assertEquals(QueueSkipAvailability(), bridge.availability.value)
    }

    @Test
    fun `旧ViewModelの更新とonClearedは新ViewModelのキュー状態へ干渉しない`() = runTest {
        val scopeA = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler))
        val scopeB = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val bridge = PlaybackQueueBridge()
        val repo = DelayedQueueVideoRepo()
        val libRepo = FakeLifecycleLibraryRepo()
        val authFlow = MutableStateFlow(UserSession(userId = 1L, userSessionCookie = "s1"))
        val trackerA = AccountSessionTracker(authRepository = FakeLifecycleAuthRepo(authFlow), scope = scopeA)
        val trackerB = AccountSessionTracker(authRepository = FakeLifecycleAuthRepo(authFlow), scope = scopeB)

        val vmA = createPlayerVm(scopeA, bridge, repo, libRepo, trackerA)
        vmA.playQueueWithPlan(threeItemPlan())
        advanceUntilIdle()
        assertTrue(bridge.availability.value.isQueueActive)

        val vmB = createPlayerVm(scopeB, bridge, repo, libRepo, trackerB)
        assertEquals(QueueSkipAvailability(), bridge.availability.value)

        vmB.playQueueWithPlan(threeItemPlan(startId = "sm1"))
        advanceUntilIdle()
        assertEquals(QueueSkipAvailability(isQueueActive = true, canSkipPrevious = false, canSkipNext = true), bridge.availability.value)

        // 旧 ViewModel のキュー移動や破棄は新 ViewModel に干渉しない
        vmA.moveQueueItem(1, 2)
        vmA.closePlayer()
        vmA.javaClass.getDeclaredMethod("onCleared").apply { isAccessible = true }.invoke(vmA)
        scopeA.cancel()
        advanceUntilIdle()

        assertEquals(QueueSkipAvailability(isQueueActive = true, canSkipPrevious = false, canSkipNext = true), bridge.availability.value)
        assertTrue(bridge.requestSkipNext())
        advanceUntilIdle()
        assertEquals("sm2", vmB.uiState.value.resolvedCurrentVideoId)
    }

    @Test
    fun `アカウント切替とスコープ取消後もBridge状態と所有者解除が整合する`() = runTest {
        val vmScope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler))
        val bridge = PlaybackQueueBridge()
        val repo = DelayedQueueVideoRepo()
        val libRepo = FakeLifecycleLibraryRepo()
        val authFlow = MutableStateFlow(UserSession(userId = 1L, userSessionCookie = "s1"))
        val tracker = AccountSessionTracker(authRepository = FakeLifecycleAuthRepo(authFlow), scope = vmScope)
        val vm = createPlayerVm(vmScope, bridge, repo, libRepo, tracker)

        val pendingDetail = CompletableDeferred<Result<VideoDetail>>()
        repo.detailDeferreds["sm2"] = pendingDetail

        vm.playQueueWithPlan(threeItemPlan())
        advanceUntilIdle()
        assertTrue(bridge.availability.value.isQueueActive)

        // アカウント切替後もキュー自体は維持しつつ、旧要求は無効化され再取得後に整合する
        authFlow.value = UserSession(userId = 2L, userSessionCookie = "s2")
        pendingDetail.complete(Result.success(sampleDetail("sm2")))
        advanceUntilIdle()
        assertEquals(QueueSkipAvailability(isQueueActive = true, canSkipPrevious = true, canSkipNext = true), bridge.availability.value)

        // スコープ取消と onCleared でハンドラ解除・無効化される
        vmScope.cancel()
        vm.javaClass.getDeclaredMethod("onCleared").apply { isAccessible = true }.invoke(vm)
        assertEquals(QueueSkipAvailability(), bridge.availability.value)
        assertFalse(bridge.requestSkipNext())
    }

    private fun threeItemPlan(startId: String = "sm2"): PlaybackQueueLaunchPlan {
        val videos = listOf(
            VideoSummary("sm1", "動画1", 0, 0, 0, 0, 60, "", ""),
            VideoSummary("sm2", "動画2", 0, 0, 0, 0, 60, "", ""),
            VideoSummary("sm3", "動画3", 0, 0, 0, 0, 60, "", ""),
        )
        return buildPlaybackQueuePlan(
            videos = videos,
            selectedVideo = videos.first { it.contentId == startId },
            origin = PlaybackQueueOrigin.PLAYLIST,
        )!!
    }

    private fun createPlayerVm(
        scope: CoroutineScope,
        bridge: PlaybackQueueBridge,
        repo: VideoRepository,
        libRepo: LibraryRepository,
        tracker: AccountSessionTracker,
    ) = PlayerViewModel(
        videoRepository = repo,
        playbackManager = TestPlaybackEngine(),
        ngPreferencesDataSource = NgPreferencesDataSource(InMemoryStore()),
        libraryRepository = libRepo,
        playerPreferencesDataSource = PlayerPreferencesDataSource(InMemoryStore()),
        accountSessionTracker = tracker,
        requestScope = scope,
        playbackQueueBridge = bridge,
    )

    private fun createShortsVm(
        scope: CoroutineScope,
        bridge: PlaybackQueueBridge,
        repo: VideoRepository,
        libRepo: LibraryRepository,
        tracker: AccountSessionTracker,
    ) = ShortsViewModel(
        videoRepository = repo,
        playbackManager = TestPlaybackEngine(),
        ngPreferencesDataSource = NgPreferencesDataSource(InMemoryStore()),
        playerPreferencesDataSource = PlayerPreferencesDataSource(InMemoryStore()),
        libraryRepository = libRepo,
        interactionRepository = unusedProxy(),
        accountSessionTracker = tracker,
        requestScope = scope,
        playbackQueueBridge = bridge,
    )

    private class InMemoryStore : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = state
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            transform(state.value).also { state.value = it }
    }

    private class FakeLifecycleAuthRepo(override val userSession: MutableStateFlow<UserSession>) :
        AuthRepository by unusedProxy()

    private class FakeLifecycleLibraryRepo : LibraryRepository by unusedProxy() {
        override fun getPlaylists(): Flow<List<LocalPlaylist>> = emptyFlow()
        override suspend fun getLastPosition(videoId: String): Long = 0L
        override suspend fun saveWatchProgress(videoId: String, title: String, thumbnailUrl: String, durationMs: Long, positionMs: Long, ownerName: String) = Unit
    }

    private class DelayedQueueVideoRepo : VideoRepository by unusedProxy() {
        val detailDeferreds = mutableMapOf<String, CompletableDeferred<Result<VideoDetail>>>()
        val commentDeferreds = mutableMapOf<String, CompletableDeferred<Result<List<CommentItem>>>>()
        override suspend fun getVideoDetail(videoId: String, expectedSession: SessionRequestGuard?) =
            detailDeferreds.remove(videoId)?.await() ?: Result.success(sampleDetail(videoId))
        override suspend fun getStreamSession(videoId: String, preferredQualityId: String?, qualityPreference: QualityPreference, expectedSession: SessionRequestGuard?) =
            Result.success(VideoStreamSession(videoId, "https://example.com/$videoId.m3u8", "b", "720p", "a"))
        override suspend fun getVideoComments(videoId: String, whenTimestampSec: Long?, expectedSession: SessionRequestGuard?) =
            commentDeferreds.remove(videoId)?.await() ?: Result.success(emptyList())
        override suspend fun getRecommendVideos(videoId: String, expectedSession: SessionRequestGuard?) = Result.success(emptyList<VideoSummary>())
        override suspend fun getContentTreeRelatives(videoId: String, limit: Int) = Result.success(ContentTreeRelatives())
        override suspend fun getShortsPlaylist(seedVideoId: String, expectedSession: SessionRequestGuard?) = Result.success(emptyList<VideoSummary>())
        override suspend fun getRecommendedShorts(limit: Int, expectedSession: SessionRequestGuard?) = Result.success(emptyList<VideoSummary>())
        override suspend fun enrichTagsWithNicodic(tags: List<VideoTag>) = tags
    }

    private companion object {
        fun sampleDetail(id: String) = VideoDetail(id, id, "", 60L, "", 1L, 0L, 0L, 0L, ownerName = "u")
        inline fun <reified T> unusedProxy(): T = T::class.java.let { t ->
            t.cast(Proxy.newProxyInstance(t.classLoader, arrayOf(t)) { _, m, _ -> error("想定外: ${m.name}") })!!
        }
    }
}
