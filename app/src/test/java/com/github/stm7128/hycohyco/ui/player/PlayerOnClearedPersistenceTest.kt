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
import com.github.stm7128.hycohyco.player.PlaybackEngine
import com.github.stm7128.hycohyco.player.model.PlaybackState
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerOnClearedPersistenceTest {

    @Test
    fun `viewModelScope停止後のonCleared保存がアプリ寿命スコープで完遂し失敗時もクラッシュしない`() = runTest {
        val vmScope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler))
        val appIoScope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler))
        val savedIds = mutableListOf<Pair<String, Long>>()
        var shouldFail = false
        var savedSignal = CompletableDeferred<Unit>()

        val libraryRepo = object : LibraryRepository by unusedProxy() {
            override fun getPlaylists(): Flow<List<LocalPlaylist>> = emptyFlow()
            override suspend fun getLastPosition(videoId: String) = 0L
            override suspend fun saveWatchProgress(
                videoId: String,
                title: String,
                thumbnailUrl: String,
                durationMs: Long,
                positionMs: Long,
                ownerName: String,
            ) {
                if (shouldFail) throw IllegalStateException("disk full")
                savedIds.add(videoId to positionMs)
                if (!savedSignal.isCompleted) savedSignal.complete(Unit)
            }
        }

        val playbackEngine = StubPlaybackEngine()
        val vm = PlayerViewModel(
            videoRepository = FakeVideoRepo(),
            playbackManager = playbackEngine,
            ngPreferencesDataSource = NgPreferencesDataSource(inMemoryStore()),
            libraryRepository = libraryRepo,
            requestScope = vmScope,
            onClearedSaveScope = appIoScope,
        )
        vm.playVideo("sm77")
        awaitState(vm.uiState) { it.videoDetail?.id == "sm77" && !it.isLoading }
        playbackEngine.playbackState.value = PlaybackState.Ready(true, 25_000L, 120_000L, 25_000L)
        awaitState(vm.uiState) { it.playbackState is PlaybackState.Ready }

        savedIds.clear()
        savedSignal = CompletableDeferred()
        vmScope.cancel()
        vm.persistOnClearedProgress()
        savedSignal.await()
        assertEquals(listOf("sm77" to 25_000L), savedIds)

        shouldFail = true
        vm.persistOnClearedProgress()
        assertTrue(true)
        appIoScope.cancel()
    }

    private class FakeVideoRepo : VideoRepository by unusedProxy() {
        override suspend fun getVideoDetail(videoId: String, expectedSession: SessionRequestGuard?) =
            Result.success(VideoDetail(videoId, videoId, "", 120L, "", 1L, 0L, 0L, 0L, ownerName = "u"))
        override suspend fun getStreamSession(videoId: String, preferredQualityId: String?, qualityPreference: QualityPreference, expectedSession: SessionRequestGuard?) =
            Result.success(VideoStreamSession(videoId, "https://example.com/$videoId.m3u8", "b", "720p", "a"))
        override suspend fun getVideoComments(videoId: String, whenTimestampSec: Long?, expectedSession: SessionRequestGuard?) =
            Result.success(emptyList<CommentItem>())
        override suspend fun getRecommendVideos(videoId: String, expectedSession: SessionRequestGuard?) = Result.success(emptyList<VideoSummary>())
        override suspend fun getContentTreeRelatives(videoId: String, limit: Int) = Result.success(ContentTreeRelatives())
        override suspend fun enrichTagsWithNicodic(tags: List<VideoTag>) = tags
    }

    private class StubPlaybackEngine : PlaybackEngine by unusedProxy() {
        override val playbackState = MutableStateFlow<PlaybackState>(PlaybackState.Idle)
        override val currentPositionMs = 25_000L
        override var shouldPlayWhenReady = true
        override fun setAudioCoexistence(enabled: Boolean) = Unit
        override fun prepareAndPlay(session: VideoStreamSession, title: String, artist: String, thumbnailUrl: String?, artworkData: ByteArray?, initialPositionMs: Long, playWhenReady: Boolean) = Unit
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
                if (System.nanoTime() > deadline) error("タイムアウト")
                withContext(Dispatchers.IO) { Thread.sleep(5) }
            }
        }
        inline fun <reified T> unusedProxy(): T = T::class.java.let { t ->
            t.cast(Proxy.newProxyInstance(t.classLoader, arrayOf(t)) { _, m, _ -> error("想定外: ${m.name}") })!!
        }
    }
}
