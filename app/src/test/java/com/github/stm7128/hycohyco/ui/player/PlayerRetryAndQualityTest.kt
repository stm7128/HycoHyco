package com.github.stm7128.hycohyco.ui.player

import com.github.stm7128.hycohyco.data.local.NgPreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.domain.model.ContentTreeRelatives
import com.github.stm7128.hycohyco.domain.model.LocalPlaylist
import com.github.stm7128.hycohyco.domain.model.QualityPreference
import com.github.stm7128.hycohyco.domain.model.VideoDetail
import com.github.stm7128.hycohyco.domain.model.VideoQualityOption
import com.github.stm7128.hycohyco.domain.model.VideoStreamSession
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.model.VideoTag
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import com.github.stm7128.hycohyco.domain.repository.VideoRepository
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import com.github.stm7128.hycohyco.player.PlaybackEngine
import com.github.stm7128.hycohyco.player.model.PlaybackState
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerRetryAndQualityTest {

    @Test
    fun `初回詳細失敗後の再試行で同一動画と引数とキューを維持し閉鎖後は無視する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val repo = FakeRetryVideoRepo()
        val engine = RecordingPlaybackEngine()
        val vm = createPlayerViewModel(scope, repo, engine)

        vm.setPlaybackQueue(listOf("sm1", "sm2"), origin = PlaybackQueueOrigin.PLAYLIST)
        repo.detailQueue += CompletableDeferred(Result.failure(IllegalStateException("一時オフライン")))
        vm.playVideo("sm1", initialPositionMs = 45_000L, queueMode = PlaybackStartQueueMode.KEEP_EXISTING)
        assertNull(vm.uiState.value.videoDetail)
        assertEquals("一時オフライン", vm.uiState.value.errorMessage)

        repo.detailQueue += CompletableDeferred(Result.success(detail("sm1")))
        repo.streamQueue += CompletableDeferred(Result.success(stream("sm1", "720p")))
        vm.retryCurrentVideo()
        assertEquals("sm1", vm.uiState.value.videoDetail?.id)
        assertEquals(listOf("sm1", "sm2"), vm.uiState.value.playbackQueue)
        assertEquals(45_000L, engine.preparedCalls.single().initialPositionMs)

        vm.closePlayer()
        val countBefore = repo.detailCalls.size
        vm.retryCurrentVideo()
        assertEquals(countBefore, repo.detailCalls.size)
    }

    @Test
    fun `動画AからBへの切替と画質逆転時に遅延応答を破棄し失敗時は既存再生を維持する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val repo = FakeRetryVideoRepo()
        val engine = RecordingPlaybackEngine()
        val vm = createPlayerViewModel(scope, repo, engine)

        // A の詳細待ち中に B を開始すると、遅れて返った A の詳細は無視される
        val detailA = CompletableDeferred<Result<VideoDetail>>()
        val detailB = CompletableDeferred(Result.success(detail("smB")))
        val streamB = CompletableDeferred(Result.success(stream("smB", "720p")))
        repo.detailQueue += listOf(detailA, detailB)
        repo.streamQueue += streamB
        vm.playVideo("smA")
        vm.playVideo("smB")
        detailA.complete(Result.success(detail("smA")))
        assertEquals("smB", vm.uiState.value.videoDetail?.id)
        assertEquals("smB", engine.preparedCalls.last().videoId)

        // 360p -> 1080p 逆転、さらに通信中にシークと一時停止を行った最新状態を維持（フォールバック画質 720p 反映）
        val q360 = CompletableDeferred<Result<VideoStreamSession>>()
        val q1080 = CompletableDeferred<Result<VideoStreamSession>>()
        repo.streamQueue += listOf(q360, q1080)
        vm.changeQuality("360p")
        vm.changeQuality("1080p")
        engine.livePositionMs = 420_000L
        engine.pause()

        q360.complete(Result.success(stream("smB", "360p")))
        assertEquals(1, engine.preparedCalls.size)

        q1080.complete(Result.success(stream("smB", "720p")))
        val applied = engine.preparedCalls.last()
        assertEquals("720p", applied.qualityId)
        assertEquals(420_000L, applied.initialPositionMs)
        assertFalse(applied.playWhenReady)
        assertEquals("720p", vm.uiState.value.selectedQualityId)

        // 画質切替失敗時は既存再生と selectedQualityId を保ち userFeedbackMessage で通知する
        repo.streamQueue += CompletableDeferred(Result.failure(IllegalStateException("タイムアウト")))
        vm.changeQuality("1080p")
        assertNull(vm.uiState.value.errorMessage)
        assertEquals("720p", vm.uiState.value.selectedQualityId)
        assertTrue(vm.uiState.value.userFeedbackMessage?.contains("画質切替に失敗") == true)

        // 次動画へ切り替えると selectedQualityId は初期化される
        repo.detailQueue += CompletableDeferred(Result.success(detail("smC")))
        repo.streamQueue += CompletableDeferred(Result.success(stream("smC", "1080p")))
        vm.playVideo("smC")
        assertNull(vm.uiState.value.selectedQualityId)
    }

    @Test
    fun `初回ソース準備前の画質変更は成功時に準備済み扱いへ昇格し未準備失敗時は再試行可能エラーになる`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val repo = FakeRetryVideoRepo()
        val engine = RecordingPlaybackEngine()
        val vm = createPlayerViewModel(scope, repo, engine)

        // 初回詳細取得は成功し、初回HLS取得待ち中に 1080p へ変更して成功
        val initialStream = CompletableDeferred<Result<VideoStreamSession>>()
        val q1080 = CompletableDeferred<Result<VideoStreamSession>>()
        repo.detailQueue += CompletableDeferred(Result.success(detail("smQ1")))
        repo.streamQueue += listOf(initialStream, q1080)
        vm.playVideo("smQ1", initialPositionMs = 30_000L)

        vm.changeQuality("1080p")
        initialStream.complete(Result.success(stream("smQ1", "720p")))
        q1080.complete(Result.success(stream("smQ1", "1080p")))
        assertEquals(1, engine.preparedCalls.size)
        assertEquals("1080p", vm.uiState.value.selectedQualityId)
        assertTrue(vm.requestCoordinator.hasPreparedCurrentVideo)

        // 一時停止後の次画質変更は playWhenReady=false を引き継ぐ
        engine.pause()
        repo.streamQueue += CompletableDeferred(Result.success(stream("smQ1", "720p")))
        vm.changeQuality("720p")
        assertFalse(engine.preparedCalls.last().playWhenReady)

        // 未準備状態で初回画質変更が通信失敗した場合は errorMessage へ遷移し retryCurrentVideo で復帰できる
        val failInitial = CompletableDeferred<Result<VideoStreamSession>>()
        val failQuality = CompletableDeferred(Result.failure<VideoStreamSession>(IllegalStateException("画質失敗")))
        repo.detailQueue += CompletableDeferred(Result.success(detail("smQ2")))
        repo.streamQueue += listOf(failInitial, failQuality)
        vm.playVideo("smQ2")
        vm.changeQuality("1080p")
        assertTrue(vm.uiState.value.errorMessage?.contains("画質切替に失敗") == true)

        repo.detailQueue += CompletableDeferred(Result.success(detail("smQ2")))
        repo.streamQueue += CompletableDeferred(Result.success(stream("smQ2", "720p")))
        vm.retryCurrentVideo()
        assertNull(vm.uiState.value.errorMessage)
        assertEquals("smQ2", engine.preparedCalls.last().videoId)
    }

    private fun createPlayerViewModel(scope: CoroutineScope, repo: FakeRetryVideoRepo, engine: RecordingPlaybackEngine): PlayerViewModel {
        val localRepo = object : LibraryRepository by unusedProxy() {
            override fun getPlaylists(): Flow<List<LocalPlaylist>> = emptyFlow()
            override suspend fun getLastPosition(videoId: String) = 0L
            override suspend fun saveWatchProgress(videoId: String, title: String, thumbnailUrl: String, durationMs: Long, positionMs: Long, ownerName: String) = Unit
        }
        return PlayerViewModel(repo, engine, NgPreferencesDataSource(emptyFlow<Unit>().let { errorStore() }), localRepo, requestScope = scope)
    }

    private fun errorStore(): androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences> =
        object : androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences> {
            private val state = MutableStateFlow(androidx.datastore.preferences.core.emptyPreferences())
            override val data = state
            override suspend fun updateData(transform: suspend (androidx.datastore.preferences.core.Preferences) -> androidx.datastore.preferences.core.Preferences) = state.value
        }

    private data class PreparedCall(val videoId: String, val qualityId: String, val initialPositionMs: Long, val playWhenReady: Boolean)

    private class RecordingPlaybackEngine : PlaybackEngine {
        var livePositionMs = 0L
        override val playbackState = MutableStateFlow<PlaybackState>(PlaybackState.Ready(true, 0L, 600_000L, 0L))
        override val isRepeatOne = false
        override val currentPlaybackSpeed = 1.0f
        override val currentPositionMs: Long get() = livePositionMs
        override var shouldPlayWhenReady: Boolean = true
        val preparedCalls = mutableListOf<PreparedCall>()

        override fun ensurePlaybackServiceStarted() = true
        override fun setAudioCoexistence(enabled: Boolean) = Unit
        override fun prepareAndPlay(session: VideoStreamSession, title: String, artist: String, thumbnailUrl: String?, artworkData: ByteArray?, initialPositionMs: Long, playWhenReady: Boolean, transitionToken: Long?): Boolean {
            shouldPlayWhenReady = playWhenReady
            livePositionMs = initialPositionMs
            playbackState.value = PlaybackState.Ready(playWhenReady, initialPositionMs, 600_000L, initialPositionMs)
            preparedCalls += PreparedCall(session.videoId, session.selectedVideoQualityId, initialPositionMs, playWhenReady)
            return true
        }
        override fun prepareAndPlayLocal(videoFilePath: String?, audioFilePath: String?, title: String, artist: String, masterPlaylistPath: String?, durationMs: Long, videoId: String, transitionToken: Long?) = true
        override fun play() {
            shouldPlayWhenReady = true
            playbackState.value = PlaybackState.Ready(true, livePositionMs, 600_000L, livePositionMs)
        }
        override fun pause() {
            shouldPlayWhenReady = false
            playbackState.value = PlaybackState.Ready(false, livePositionMs, 600_000L, livePositionMs)
        }
        override fun togglePlayPause() = Unit
        override fun seekTo(positionMs: Long) { livePositionMs = positionMs }
        override fun seekBy(deltaMs: Long) = Unit
        override fun setPlaybackSpeed(speed: Float) = Unit
        override fun setRepeatOne(enabled: Boolean) = Unit
        override fun stop() = Unit
    }

    private class FakeRetryVideoRepo : VideoRepository by unusedProxy() {
        val detailCalls = mutableListOf<String>()
        val detailQueue = ArrayDeque<CompletableDeferred<Result<VideoDetail>>>()
        val streamQueue = ArrayDeque<CompletableDeferred<Result<VideoStreamSession>>>()
        override suspend fun getVideoDetail(videoId: String, expectedSession: SessionRequestGuard?): Result<VideoDetail> {
            detailCalls += videoId
            return detailQueue.removeFirst().await()
        }
        override suspend fun getStreamSession(videoId: String, preferredQualityId: String?, qualityPreference: QualityPreference, expectedSession: SessionRequestGuard?) =
            streamQueue.removeFirst().await()
        override suspend fun getVideoComments(videoId: String, whenTimestampSec: Long?, expectedSession: SessionRequestGuard?) = Result.success(emptyList<CommentItem>())
        override suspend fun getRecommendVideos(videoId: String, expectedSession: SessionRequestGuard?) = Result.success(emptyList<VideoSummary>())
        override suspend fun getContentTreeRelatives(videoId: String, limit: Int) = Result.success(ContentTreeRelatives())
        override suspend fun enrichTagsWithNicodic(tags: List<VideoTag>) = tags
    }

    private companion object {
        fun detail(id: String) = VideoDetail(
            id = id, title = id, description = "", durationSeconds = 600L, thumbnailUrl = "",
            viewCount = 1L, commentCount = 0L, mylistCount = 0L, likeCount = 0L, ownerName = "投稿者",
            availableQualities = listOf(
                VideoQualityOption("360p", "360p", 500_000L, 640, 360, true),
                VideoQualityOption("720p", "720p", 1_500_000L, 1280, 720, true),
                VideoQualityOption("1080p", "1080p", 3_000_000L, 1920, 1080, true),
            ),
        )
        fun stream(id: String, quality: String) = VideoStreamSession(id, "https://example.com/$quality.m3u8", "bid", quality, "a1")
        inline fun <reified T> unusedProxy(): T {
            val type = T::class.java
            return type.cast(Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, _ ->
                error("想定外呼び出し: ${method.name}")
            })!!
        }
    }
}
