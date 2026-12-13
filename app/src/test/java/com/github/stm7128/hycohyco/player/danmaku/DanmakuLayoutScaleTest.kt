package com.github.stm7128.hycohyco.player.danmaku

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.github.stm7128.hycohyco.data.local.NgPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.PlayerPreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.domain.model.CommentNgConfig
import com.github.stm7128.hycohyco.domain.model.CommentPosition
import com.github.stm7128.hycohyco.domain.model.CommentSize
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
import com.github.stm7128.hycohyco.domain.usecase.OfflinePlaybackData
import com.github.stm7128.hycohyco.player.PlaybackEngine
import com.github.stm7128.hycohyco.player.model.PlaybackState
import com.github.stm7128.hycohyco.ui.player.PlayerOfflinePlaybackHelper
import com.github.stm7128.hycohyco.ui.player.PlayerViewModel
import com.github.stm7128.hycohyco.ui.player.loadPastComments
import com.github.stm7128.hycohyco.ui.player.setDanmakuScale
import com.github.stm7128.hycohyco.ui.player.submitComment
import com.github.stm7128.hycohyco.ui.player.updateDanmakuSettings
import com.github.stm7128.hycohyco.ui.player.updateNgConfig
import com.github.stm7128.hycohyco.ui.shorts.ShortsViewModel
import com.github.stm7128.hycohyco.ui.shorts.fetchShortPageData
import com.github.stm7128.hycohyco.ui.shorts.submitComment as shortsSubmitComment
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DanmakuLayoutScaleTest {

    @Test
    fun `文字倍率75_100_125で仮想寸法と固定94パーセント上限と非重複レーンが保たれる`() {
        val scales = listOf(0.75f, 1.0f, 1.25f)
        for (scale in scales) {
            val shortFixed = CommentItem(id = "f1", no = 1L, vposMs = 1000L, body = "短い", position = CommentPosition.UE)
            val longFixed = CommentItem(id = "f2", no = 2L, vposMs = 1500L, body = "あ".repeat(40), position = CommentPosition.SHITA)
            val denseNaka = (0 until 6).map { i ->
                CommentItem(id = "n$i", no = i + 10L, vposMs = 2000L, body = "弾幕$i", size = if (i % 3 == 0) CommentSize.BIG else CommentSize.MEDIUM)
            }
            val items = DanmakuLayoutEngine.buildRenderItems(
                comments = listOf(shortFixed, longFixed) + denseNaka,
                isPortraitMode = false,
                settings = DanmakuDisplaySettings(scale = scale),
            )
            assertEquals(DanmakuConfig.FONT_SIZE_MEDIUM * scale, items[0].fontSize, 0.01f)
            assertEquals(DanmakuConfig.LINE_HEIGHT_MEDIUM * scale, items[0].lineHeight, 0.01f)
            assertEquals(scale, items[0].appliedScale, 0.001f)
            assertTrue("固定幅94%上限 (scale=$scale)", items[1].textWidth <= DanmakuConfig.VIRTUAL_WIDTH * 0.94f + 0.05f)
            val naka = items.drop(2)
            for (a in naka.indices) {
                assertTrue(naka[a].virtualY >= 0f && naka[a].virtualY + naka[a].totalHeight <= DanmakuConfig.VIRTUAL_HEIGHT + 0.01f)
                for (b in a + 1 until naka.size) {
                    val overlap = naka[a].virtualY < naka[b].virtualY + naka[b].totalHeight - 0.1f && naka[b].virtualY < naka[a].virtualY + naka[a].totalHeight - 0.1f
                    assertFalse("scale=$scale でレーンが重複しないこと", overlap)
                }
            }
        }
    }

    @Test
    fun `速度倍率0_8と1_0と1_25でNAKA表示時間とcalculateVirtualXが一致し二重適用されない`() {
        val speeds = listOf(0.8f to 5000L, 1.0f to 4000L, 1.25f to 3200L)
        for ((speed, expectedDuration) in speeds) {
            val naka = CommentItem(id = "n", no = 1L, vposMs = 1000L, body = "ああああ", position = CommentPosition.NAKA)
            val fixed = CommentItem(id = "u", no = 2L, vposMs = 1000L, body = "上", position = CommentPosition.UE)
            val items = DanmakuLayoutEngine.buildRenderItems(listOf(naka, fixed), settings = DanmakuDisplaySettings(speedScale = speed))
            assertEquals(expectedDuration, items[0].endMs - items[0].startMs)
            assertEquals(DanmakuConfig.FIXED_DURATION_MS, items[1].endMs - items[1].startMs)
            val halfTime = 1000L + expectedDuration / 2L
            val defaultX = items[0].calculateVirtualX(halfTime)
            val explicitX = items[0].calculateVirtualX(halfTime, speed)
            assertEquals(defaultX, explicitX, 0.01f)
            assertEquals(DanmakuConfig.VIRTUAL_WIDTH - (DanmakuConfig.VIRTUAL_WIDTH + items[0].textWidth) * 0.5f, explicitX, 0.5f)
        }
    }

    @Test
    fun `全7生成経路が設定のscaleとspeedScaleを一貫して反映する`() = runTest {
        val scope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler))
        val targetSettings = DanmakuDisplaySettings(scale = 1.25f, speedScale = 0.8f)
        val playerStore = inMemoryStore()
        val ngStore = inMemoryStore()
        PlayerPreferencesDataSource(playerStore).setDanmakuSettings(targetSettings)

        val baseComment = CommentItem(id = "c1", no = 1L, vposMs = 1000L, body = "通常コメント")
        val pastComment = CommentItem(id = "p1", no = 2L, vposMs = 2000L, body = "過去ログコメント")
        val videoRepo = FakeDanmakuVideoRepo(mutableMapOf("sm1" to listOf(baseComment), "ss1" to listOf(baseComment)), listOf(pastComment))
        val interactionRepo = FakeDanmakuInteractionRepo()
        val playerVm = createPlayerVm(scope, videoRepo, interactionRepo, playerStore, ngStore)
        awaitState(playerVm.uiState) { it.danmakuSettings.scale == 1.25f }

        // 経路1: 通常再生
        playerVm.playVideo("sm1")
        awaitState(playerVm.uiState) { it.danmakuRenderItems.any { r -> r.comment.id == "c1" && r.appliedScale == 1.25f && r.appliedSpeedScale == 0.8f } }

        // 経路2: 通常コメント投稿
        interactionRepo.nextPost = CommentItem(id = "post1", no = 3L, vposMs = 1500L, body = "投稿", isMyComment = true)
        playerVm.submitComment("投稿", listOf("184"))
        awaitState(playerVm.uiState) { it.danmakuRenderItems.any { r -> r.comment.id == "post1" && r.appliedScale == 1.25f } }

        // 経路3: 過去ログ
        playerVm.loadPastComments(1_700_000_000L, "2023/11/15")
        awaitState(playerVm.uiState) { it.danmakuRenderItems.any { r -> r.comment.id == "p1" && r.appliedScale == 1.25f && r.endMs - r.startMs == 5000L } }

        // 経路4: オフライン
        val offlineItems = PlayerOfflinePlaybackHelper.buildOfflineDanmaku(
            OfflinePlaybackData("sm1", "t", 10_000L, "o", null, null, null, listOf(baseComment), false),
            CommentNgConfig(),
            targetSettings,
        )
        assertEquals(1.25f, offlineItems.single().appliedScale, 0.001f)
        assertEquals(0.8f, offlineItems.single().appliedSpeedScale, 0.001f)

        // 経路5〜7: ショート再生・先読み/再計算・ショート投稿
        val shortsVm = createShortsVm(scope, videoRepo, interactionRepo, playerStore, ngStore)
        awaitState(shortsVm.uiState) { it.danmakuSettings.scale == 1.25f }
        val prefetched = shortsVm.fetchShortPageData("ss1", null)!!
        assertEquals(1.25f, prefetched.danmakuItems.single().appliedScale, 0.001f)
        shortsVm.openShortById("ss1", null)
        shortsVm.onPageSettled(0, null)
        awaitState(shortsVm.uiState) { it.danmakuItems.any { r -> r.comment.id == "c1" && r.appliedScale == 1.25f } }
        interactionRepo.nextPost = CommentItem(id = "sp1", no = 4L, vposMs = 500L, body = "短投稿", isMyComment = true)
        shortsVm.shortsSubmitComment("短投稿", listOf("184"))
        awaitState(shortsVm.uiState) { it.danmakuItems.any { r -> r.comment.id == "sp1" && r.appliedScale == 1.25f } }
        scope.cancel()
    }

    @Test
    fun `高速倍率変更と動画切替およびNG変更競合で古いレイアウト結果が混入しない`() = runTest {
        val scope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler))
        val gateA = CompletableDeferred<Result<List<CommentItem>>>()
        val videoRepo = object : FakeDanmakuVideoRepo(
            mutableMapOf("smB" to listOf(CommentItem(id = "b1", no = 1L, vposMs = 100L, body = "動画B"))),
            emptyList(),
        ) {
            override suspend fun getVideoComments(videoId: String, whenTimestampSec: Long?, expectedSession: SessionRequestGuard?): Result<List<CommentItem>> =
                if (videoId == "smA" && whenTimestampSec == null) gateA.await() else super.getVideoComments(videoId, whenTimestampSec, expectedSession)
        }
        val ngStore = inMemoryStore()
        val playerVm = createPlayerVm(scope, videoRepo, FakeDanmakuInteractionRepo(), inMemoryStore(), ngStore)

        // 高速 75% -> 125% -> 100% 切替と動画 A -> B 切替
        playerVm.playVideo("smB")
        awaitState(playerVm.uiState) { it.danmakuRenderItems.any { r -> r.comment.id == "b1" } }
        playerVm.setDanmakuScale(0.75f)
        playerVm.setDanmakuScale(1.25f)
        playerVm.updateDanmakuSettings(DanmakuDisplaySettings(scale = 1.0f, speedScale = 1.25f))
        awaitState(playerVm.uiState) { it.danmakuRenderItems.singleOrNull()?.appliedScale == 1.0f && it.danmakuRenderItems.single().appliedSpeedScale == 1.25f }

        // A の遅延応答が後から完了しても B を上書きしない・世代/NG 照合が旧結果を弾く
        playerVm.playVideo("smA")
        playerVm.playVideo("smB")
        gateA.complete(Result.success(listOf(CommentItem(id = "a1", no = 9L, vposMs = 100L, body = "動画A"))))
        awaitState(playerVm.uiState) { it.videoDetail?.id == "smB" && it.danmakuRenderItems.singleOrNull()?.comment?.id == "b1" }
        playerVm.updateNgConfig(CommentNgConfig(ngWords = listOf("動画B")))
        awaitState(playerVm.uiState) { it.ngConfig.ngWords == listOf("動画B") && it.danmakuRenderItems.isEmpty() }

        assertFalse(
            DanmakuRenderPipeline.matchesRecomputeTarget(
                expectedGeneration = 1L, currentGeneration = 2L,
                expectedTarget = DanmakuRecomputeTarget("smB", CommentNgConfig(), DanmakuDisplaySettings(scale = 0.75f)),
                currentVideoId = "smB", currentNgConfig = CommentNgConfig(), currentSettings = DanmakuDisplaySettings(scale = 1.0f),
            )
        )
        scope.cancel()
    }

    private fun createPlayerVm(scope: CoroutineScope, videoRepo: VideoRepository, interactionRepo: InteractionRepository, playerStore: DataStore<Preferences>, ngStore: DataStore<Preferences>): PlayerViewModel {
        val tracker = AccountSessionTracker().apply {
            bindSessionFlow(MutableStateFlow(UserSession(userId = 10L, userSessionCookie = "user_session=a")), scope)
        }
        val libraryRepo = object : LibraryRepository by unusedProxy() {
            override fun getPlaylists(): Flow<List<LocalPlaylist>> = emptyFlow()
            override suspend fun getLastPosition(videoId: String) = 0L
            override suspend fun saveWatchProgress(videoId: String, title: String, thumbnailUrl: String, durationMs: Long, positionMs: Long, ownerName: String) = Unit
        }
        return PlayerViewModel(videoRepo, StubPlaybackEngine(), NgPreferencesDataSource(ngStore), libraryRepo, PlayerPreferencesDataSource(playerStore), interactionRepository = interactionRepo, accountSessionTracker = tracker, requestScope = scope)
    }

    private fun createShortsVm(scope: CoroutineScope, videoRepo: VideoRepository, interactionRepo: InteractionRepository, playerStore: DataStore<Preferences>, ngStore: DataStore<Preferences>): ShortsViewModel {
        val tracker = AccountSessionTracker().apply {
            bindSessionFlow(MutableStateFlow(UserSession(userId = 10L, userSessionCookie = "user_session=a")), scope)
        }
        val libraryRepo = object : LibraryRepository by unusedProxy() {
            override fun getPlaylists(): Flow<List<LocalPlaylist>> = emptyFlow()
            override suspend fun saveWatchProgress(videoId: String, title: String, thumbnailUrl: String, durationMs: Long, positionMs: Long, ownerName: String) = Unit
        }
        return ShortsViewModel(videoRepo, StubPlaybackEngine(), NgPreferencesDataSource(ngStore), PlayerPreferencesDataSource(playerStore), libraryRepo, interactionRepo, accountSessionTracker = tracker, requestScope = scope)
    }

    private open class FakeDanmakuVideoRepo(
        private val commentsByVideo: Map<String, List<CommentItem>>,
        private val pastComments: List<CommentItem>,
    ) : VideoRepository by unusedProxy() {
        override suspend fun getVideoDetail(videoId: String, expectedSession: SessionRequestGuard?) =
            Result.success(VideoDetail(videoId, videoId, "", 60L, "", 1L, 0L, 0L, 0L, ownerId = 1L, ownerName = "u", defaultThreadId = 1L, nvCommentServer = "https://public.nvcomment.nicovideo.jp"))
        override suspend fun getStreamSession(videoId: String, preferredQualityId: String?, qualityPreference: QualityPreference, expectedSession: SessionRequestGuard?) =
            Result.success(VideoStreamSession(videoId, "https://example.com/$videoId.m3u8", "b", "720p", "a"))
        override suspend fun getVideoComments(videoId: String, whenTimestampSec: Long?, expectedSession: SessionRequestGuard?) =
            Result.success(if (whenTimestampSec != null) pastComments else commentsByVideo[videoId].orEmpty())
        override suspend fun getRecommendVideos(videoId: String, expectedSession: SessionRequestGuard?) = Result.success(emptyList<VideoSummary>())
        override suspend fun getContentTreeRelatives(videoId: String, limit: Int) = Result.success(ContentTreeRelatives())
        override suspend fun getShortsPlaylist(seedVideoId: String, expectedSession: SessionRequestGuard?) = Result.success(emptyList<VideoSummary>())
        override suspend fun getRecommendedShorts(limit: Int, expectedSession: SessionRequestGuard?) = Result.success(emptyList<VideoSummary>())
        override suspend fun enrichTagsWithNicodic(tags: List<VideoTag>) = tags
    }

    private class FakeDanmakuInteractionRepo : InteractionRepository by unusedProxy() {
        var nextPost: CommentItem = CommentItem(id = "x", no = 1L, vposMs = 0L, body = "x")
        override suspend fun isUserFollowed(userId: Long, expectedSession: SessionRequestGuard?) = Result.success(false)
        override suspend fun postComment(videoId: String, threadId: Long, serverUrl: String, body: String, commands: List<String>, vposMs: Long, expectedSession: SessionRequestGuard?) =
            Result.success(nextPost)
    }

    private class StubPlaybackEngine : PlaybackEngine by unusedProxy() {
        override val playbackState = MutableStateFlow<PlaybackState>(PlaybackState.Ready(true, 1000L, 60_000L, 1000L))
        override val isRepeatOne = false
        override val currentPlaybackSpeed = 1.0f
        override val currentPositionMs = 1000L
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
