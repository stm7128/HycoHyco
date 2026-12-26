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
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M74-F1a（R01）：ショート再生中の異なる可否通知、キュー編集、開始順序逆転、
 * 反復切替、外部停止における [PlaybackQueueBridge] の決定的回帰テスト。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayerQueueBridgeRaceTest {

    @Test
    fun `ショート再生中に通常キューを編集して異なる可否が発生してもBridgeは復活しない`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val scope = CoroutineScope(backgroundScope.coroutineContext + dispatcher)
        val bridge = PlaybackQueueBridge()
        val repo = RaceQueueVideoRepo()
        val libRepo = RaceLibraryRepo()
        val authFlow = MutableStateFlow(UserSession(userId = 1L, userSessionCookie = "s1"))
        val tracker = AccountSessionTracker(authRepository = RaceAuthRepo(authFlow), scope = scope)
        val playerVm = createPlayerVm(scope, bridge, TestPlaybackEngine(), repo, libRepo, tracker, dispatcher)
        val shortsVm = createShortsVm(scope, bridge, repo, libRepo, tracker)

        playerVm.playQueueWithPlan(threeItemPlan("sm2"))
        advanceUntilIdle()
        assertEquals(ACTIVE_BOTH, bridge.availability.value)

        // ショート開始で Bridge が無効化され、以後の通常キュー編集で distinctUntilChanged を通過しても復活しない
        shortsVm.openShortById("ss1", context = null)
        advanceUntilIdle()
        assertEquals(QueueSkipAvailability(), bridge.availability.value)

        // sm2 を先頭へ移動 (canSkipPrevious=false, canSkipNext=true へ変化)
        playerVm.moveQueueItem(1, 0)
        advanceUntilIdle()
        assertEquals(QueueSkipAvailability(), bridge.availability.value)

        // 末尾削除や別キュー設定でも復活しない
        playerVm.removeQueueItem(2)
        advanceUntilIdle()
        assertEquals(QueueSkipAvailability(), bridge.availability.value)

        playerVm.setPlaybackQueue(listOf("sm10", "sm11", "sm12"))
        advanceUntilIdle()
        assertEquals(QueueSkipAvailability(), bridge.availability.value)
        assertFalse(bridge.requestSkipNext())
        assertFalse(bridge.requestSkipPrevious())

        // 明示的な通常再生開始で新しいキュー構成が有効化される
        playerVm.playQueueWithPlan(threeItemPlan("sm2"))
        advanceUntilIdle()
        assertEquals(ACTIVE_BOTH, bridge.availability.value)
    }

    @Test
    fun `通常playVideoの非同期開始より先にショート開始が走ると遅延playJobで再有効化されない`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(backgroundScope.coroutineContext + dispatcher)
        val bridge = PlaybackQueueBridge()
        val repo = RaceQueueVideoRepo()
        val libRepo = RaceLibraryRepo()
        val authFlow = MutableStateFlow(UserSession(userId = 1L, userSessionCookie = "s1"))
        val tracker = AccountSessionTracker(authRepository = RaceAuthRepo(authFlow), scope = scope)
        val playerVm = createPlayerVm(scope, bridge, TestPlaybackEngine(), repo, libRepo, tracker, dispatcher)
        val shortsVm = createShortsVm(scope, bridge, repo, libRepo, tracker)
        advanceUntilIdle()

        // まず通常再生要求を発行（StandardTestDispatcher 上なので playJob は未実行のまま保留される）
        playerVm.playQueueWithPlan(threeItemPlan("sm2"))
        assertEquals(null, playerVm.uiState.value.activeVideoId)
        // playJob 実行前にショート開始が割り込む
        shortsVm.openShortById("ss1", context = null)
        assertEquals(QueueSkipAvailability(), bridge.availability.value)

        // 保留されていた通常 playJob を進めても、旧 epoch のため Bridge は復活しない
        runCurrent()
        assertEquals("sm2", playerVm.uiState.value.activeVideoId)
        assertEquals(ACTIVE_BOTH, playerVm.computeQueueSkipAvailability())
        assertEquals(QueueSkipAvailability(), bridge.availability.value)
        assertFalse(bridge.requestSkipNext())
        assertFalse(bridge.requestSkipPrevious())
    }

    @Test
    fun `通常とショートの反復遷移で同一キュー復帰と前後スキップ先が一貫する`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val scope = CoroutineScope(backgroundScope.coroutineContext + dispatcher)
        val bridge = PlaybackQueueBridge()
        val repo = RaceQueueVideoRepo()
        val libRepo = RaceLibraryRepo()
        val authFlow = MutableStateFlow(UserSession(userId = 1L, userSessionCookie = "s1"))
        val tracker = AccountSessionTracker(authRepository = RaceAuthRepo(authFlow), scope = scope)
        val playerVm = createPlayerVm(scope, bridge, TestPlaybackEngine(), repo, libRepo, tracker, dispatcher)
        val shortsVm = createShortsVm(scope, bridge, repo, libRepo, tracker)
        val plan = threeItemPlan("sm2")

        // 1回目: 通常 → ショート
        playerVm.playQueueWithPlan(plan)
        advanceUntilIdle()
        assertEquals(ACTIVE_BOTH, bridge.availability.value)

        shortsVm.openShortById("ss1", context = null)
        advanceUntilIdle()
        assertEquals(QueueSkipAvailability(), bridge.availability.value)
        playerVm.moveQueueItem(1, 0)
        advanceUntilIdle()
        assertEquals(QueueSkipAvailability(), bridge.availability.value)

        // 2回目: 同一キュー構成で通常復帰 → スキップ検証 → ショート
        playerVm.playQueueWithPlan(plan)
        advanceUntilIdle()
        assertEquals(ACTIVE_BOTH, bridge.availability.value)
        assertTrue(bridge.requestSkipNext())
        advanceUntilIdle()
        assertEquals("sm3", playerVm.uiState.value.resolvedCurrentVideoId)
        assertEquals(ACTIVE_PREV_ONLY, bridge.availability.value)
        assertTrue(bridge.requestSkipPrevious())
        advanceUntilIdle()
        assertEquals("sm2", playerVm.uiState.value.resolvedCurrentVideoId)
        assertEquals(ACTIVE_BOTH, bridge.availability.value)

        shortsVm.openShortById("ss2", context = null)
        advanceUntilIdle()
        assertEquals(QueueSkipAvailability(), bridge.availability.value)
        assertFalse(bridge.requestSkipNext())
        assertFalse(bridge.requestSkipPrevious())
    }

    @Test
    fun `外部停止で通常キューとBridge可否がクリアされる`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val scope = CoroutineScope(backgroundScope.coroutineContext + dispatcher)
        val bridge = PlaybackQueueBridge()
        val engine = TestPlaybackEngine()
        val repo = RaceQueueVideoRepo()
        val libRepo = RaceLibraryRepo()
        val authFlow = MutableStateFlow(UserSession(userId = 1L, userSessionCookie = "s1"))
        val tracker = AccountSessionTracker(authRepository = RaceAuthRepo(authFlow), scope = scope)
        val playerVm = createPlayerVm(scope, bridge, engine, repo, libRepo, tracker, dispatcher)

        playerVm.playQueueWithPlan(threeItemPlan("sm2"))
        advanceUntilIdle()
        assertEquals(ACTIVE_BOTH, bridge.availability.value)

        engine.stopFromSession()
        advanceUntilIdle()

        assertEquals(PlayerDisplayMode.HIDDEN, playerVm.uiState.value.displayMode)
        assertTrue(playerVm.uiState.value.playbackQueue.isEmpty())
        assertEquals(QueueSkipAvailability(), bridge.availability.value)
        assertFalse(bridge.requestSkipNext())
        assertFalse(bridge.requestSkipPrevious())
    }

    private fun threeItemPlan(startId: String): PlaybackQueueLaunchPlan {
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
        engine: TestPlaybackEngine,
        repo: VideoRepository,
        libRepo: LibraryRepository,
        tracker: AccountSessionTracker,
        danmakuDispatcher: CoroutineDispatcher,
    ) = PlayerViewModel(
        videoRepository = repo,
        playbackManager = engine,
        ngPreferencesDataSource = NgPreferencesDataSource(InMemoryStore()),
        libraryRepository = libRepo,
        playerPreferencesDataSource = PlayerPreferencesDataSource(InMemoryStore()),
        accountSessionTracker = tracker,
        requestScope = scope,
        playbackQueueBridge = bridge,
        danmakuDispatcher = danmakuDispatcher,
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

    internal class InMemoryStore : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = state
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            transform(state.value).also { state.value = it }
    }

    internal class RaceAuthRepo(override val userSession: MutableStateFlow<UserSession>) :
        AuthRepository by unusedProxy()

    internal class RaceLibraryRepo : LibraryRepository by unusedProxy() {
        override fun getPlaylists(): Flow<List<LocalPlaylist>> = emptyFlow()
        override suspend fun getLastPosition(videoId: String): Long = 0L
        override suspend fun saveWatchProgress(videoId: String, title: String, thumbnailUrl: String, durationMs: Long, positionMs: Long, ownerName: String) = Unit
    }

    internal class RaceQueueVideoRepo : VideoRepository by unusedProxy() {
        override suspend fun getVideoDetail(videoId: String, expectedSession: SessionRequestGuard?) =
            Result.success(VideoDetail(videoId, videoId, "", 60L, "", 1L, 0L, 0L, 0L, ownerName = "u"))
        override suspend fun getStreamSession(videoId: String, preferredQualityId: String?, qualityPreference: QualityPreference, expectedSession: SessionRequestGuard?) =
            Result.success(VideoStreamSession(videoId, "https://example.com/$videoId.m3u8", "b", "720p", "a"))
        override suspend fun getVideoComments(videoId: String, whenTimestampSec: Long?, expectedSession: SessionRequestGuard?) =
            Result.success(emptyList<CommentItem>())
        override suspend fun getRecommendVideos(videoId: String, expectedSession: SessionRequestGuard?) = Result.success(emptyList<VideoSummary>())
        override suspend fun getContentTreeRelatives(videoId: String, limit: Int) = Result.success(ContentTreeRelatives())
        override suspend fun getShortsPlaylist(seedVideoId: String, expectedSession: SessionRequestGuard?) = Result.success(emptyList<VideoSummary>())
        override suspend fun getRecommendedShorts(limit: Int, expectedSession: SessionRequestGuard?) = Result.success(emptyList<VideoSummary>())
        override suspend fun enrichTagsWithNicodic(tags: List<VideoTag>) = tags
    }

    internal companion object {
        val ACTIVE_BOTH = QueueSkipAvailability(isQueueActive = true, canSkipPrevious = true, canSkipNext = true)
        val ACTIVE_PREV_ONLY = QueueSkipAvailability(isQueueActive = true, canSkipPrevious = true, canSkipNext = false)
        inline fun <reified T> unusedProxy(): T = T::class.java.let { t ->
            t.cast(Proxy.newProxyInstance(t.classLoader, arrayOf(t)) { _, m, _ -> error("想定外: ${m.name}") })!!
        }
    }
}
