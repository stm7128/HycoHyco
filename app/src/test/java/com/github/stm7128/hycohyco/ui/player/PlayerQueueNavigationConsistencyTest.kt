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
import com.github.stm7128.hycohyco.player.PlaybackQueueBridge
import com.github.stm7128.hycohyco.player.QueueSkipAvailability
import com.github.stm7128.hycohyco.ui.shorts.ShortsViewModel
import java.lang.reflect.Proxy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M68-2a のキュー現在動画 ID 一貫性（P02）と非 Activity 画質解決（P14）の検証。
 */
class PlayerQueueNavigationConsistencyTest {

    private class InMemoryPreferencesDataStore : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = state
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            val updated = transform(state.value)
            state.value = updated
            return updated
        }
    }

    @Test
    fun `P02_activeVideoId設定中かつ詳細未読込でもキュー前後と削除保護が一致する`() {
        val state = PlayerUiState(
            activeVideoId = "sm2",
            videoDetail = null,
            playbackQueue = listOf("sm1", "sm2", "sm3"),
        )

        assertEquals("sm2", state.resolvedCurrentVideoId)

        val nav = resolveQueueNavigation(state.playbackQueue, state.resolvedCurrentVideoId)
        assertEquals(1, nav.currentIndex)
        assertEquals("sm1", nav.previousVideoId)
        assertEquals("sm3", nav.nextVideoId)

        val afterRemoveCurrent = removePlaybackQueueItem(
            queue = state.playbackQueue,
            index = 1,
            currentVideoId = state.resolvedCurrentVideoId,
        )
        assertEquals(listOf("sm1", "sm2", "sm3"), afterRemoveCurrent)

        val closed = state.copy(activeVideoId = null, videoDetail = null, playbackQueue = emptyList())
        assertNull(closed.resolvedCurrentVideoId)
    }

    @Test
    fun `P14_contextがnullでも注入された回線判定でWiFiとモバイル画質を解決する`() = runBlocking {
        val prefs = PlayerPreferencesDataSource(InMemoryPreferencesDataStore())
        prefs.setDefaultQualityWifi(QualityPreference.P1080)
        prefs.setDefaultQualityCellular(QualityPreference.P360)

        val wifiQuality = PlayerQualityResolver.resolveQualityPreference(
            context = null,
            preferencesDataSource = prefs,
            isWifiConnected = { true },
        )
        val cellularQuality = PlayerQualityResolver.resolveQualityPreference(
            context = null,
            preferencesDataSource = prefs,
            isWifiConnected = { false },
        )

        assertEquals(QualityPreference.P1080, wifiQuality)
        assertEquals(QualityPreference.P360, cellularQuality)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `P02_P15_PlayerViewModelキュー更新がBridgeへ反映されショート再生開始で通常キューがクリアされる`() = runTest {
        // backgroundScope 上の通知購読を同じテストスケジューラーで実行し、各操作後に現在分だけ処理する。
        val scope = CoroutineScope(backgroundScope.coroutineContext + StandardTestDispatcher(testScheduler))
        val bridge = PlaybackQueueBridge()
        val videoRepo = FakeNavVideoRepo()
        val libRepo = FakeNavLibraryRepo()
        val tracker = AccountSessionTracker().apply {
            bindSessionFlow(MutableStateFlow(UserSession(userId = 1L, userSessionCookie = "s1")), scope)
        }
        val playerVm = PlayerViewModel(
            videoRepository = videoRepo,
            playbackManager = TestPlaybackEngine(),
            ngPreferencesDataSource = NgPreferencesDataSource(InMemoryPreferencesDataStore()),
            libraryRepository = libRepo,
            playerPreferencesDataSource = PlayerPreferencesDataSource(InMemoryPreferencesDataStore()),
            accountSessionTracker = tracker,
            requestScope = scope,
            playbackQueueBridge = bridge,
        )

        val plan = buildPlaybackQueuePlan(
            videos = listOf(
                VideoSummary("sm1", "動画1", 0, 0, 0, 0, 60, "", ""),
                VideoSummary("sm2", "動画2", 0, 0, 0, 0, 60, "", ""),
                VideoSummary("sm3", "動画3", 0, 0, 0, 0, 60, "", ""),
            ),
            selectedVideo = VideoSummary("sm2", "動画2", 0, 0, 0, 0, 60, "", ""),
            origin = PlaybackQueueOrigin.PLAYLIST,
        )!!
        playerVm.playQueueWithPlan(plan)
        runCurrent()
        assertEquals(QueueSkipAvailability(isQueueActive = true, canSkipPrevious = true, canSkipNext = true), bridge.availability.value)

        // キュー先頭へ移動すると canSkipPrevious=false へ即時再計算
        playerVm.moveQueueItem(1, 0)
        runCurrent()
        assertEquals(QueueSkipAvailability(isQueueActive = true, canSkipPrevious = false, canSkipNext = true), bridge.availability.value)

        // ショート画面の再生開始で残留していた通常キュー操作を無効化する (P15)
        val shortsVm = ShortsViewModel(
            videoRepository = videoRepo,
            playbackManager = TestPlaybackEngine(),
            ngPreferencesDataSource = NgPreferencesDataSource(InMemoryPreferencesDataStore()),
            playerPreferencesDataSource = PlayerPreferencesDataSource(InMemoryPreferencesDataStore()),
            libraryRepository = libRepo,
            interactionRepository = navUnusedProxy(),
            accountSessionTracker = tracker,
            requestScope = scope,
            playbackQueueBridge = bridge,
        )
        shortsVm.openShortById("ss1", context = null)
        runCurrent()
        assertEquals(QueueSkipAvailability(), bridge.availability.value)

        // 再び通常プレイヤーでキュー再生→終了すると Bridge が無効化される
        playerVm.playQueueWithPlan(plan)
        runCurrent()
        assertTrue(bridge.availability.value.isQueueActive)
        playerVm.closePlayer()
        runCurrent()
        assertEquals(QueueSkipAvailability(), bridge.availability.value)
    }

    private class FakeNavLibraryRepo : LibraryRepository by navUnusedProxy() {
        override fun getPlaylists(): Flow<List<LocalPlaylist>> = emptyFlow()
        override suspend fun getLastPosition(videoId: String): Long = 0L
        override suspend fun saveWatchProgress(videoId: String, title: String, thumbnailUrl: String, durationMs: Long, positionMs: Long, ownerName: String) = Unit
    }

    private class FakeNavVideoRepo : VideoRepository by navUnusedProxy() {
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
}

private inline fun <reified T> navUnusedProxy(): T = T::class.java.let { t ->
    t.cast(Proxy.newProxyInstance(t.classLoader, arrayOf(t)) { _, m, _ -> error("想定外: ${m.name}") })!!
}
