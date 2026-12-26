package com.github.stm7128.hycohyco.ui.shorts

import com.github.stm7128.hycohyco.data.local.NgPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.PlayerPreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.CommentFork
import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.domain.model.QualityPreference
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.VideoDetail
import com.github.stm7128.hycohyco.domain.model.VideoStreamSession
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import com.github.stm7128.hycohyco.domain.repository.VideoRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import com.github.stm7128.hycohyco.ui.player.PlayerQueueBridgeRaceTest as Fixtures
import com.github.stm7128.hycohyco.ui.player.TestPlaybackEngine
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ショート連続ページ遷移の遅延応答・先読みキャッシュ・履歴保存失敗・アカウント切替隔離の回帰テスト。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ShortsPageRaceAndCacheTest {

    private class Harness(
        val vm: ShortsViewModel,
        val repo: RaceShortRepo,
        val engine: TestPlaybackEngine,
        val authFlow: MutableStateFlow<UserSession>,
        val savedHistoryIds: MutableList<String>,
        val vmScope: kotlinx.coroutines.CoroutineScope,
    ) {
        fun close() = vmScope.cancel()
    }

    private fun createHarness(testScheduler: kotlinx.coroutines.test.TestCoroutineScheduler, failHistory: Boolean = false): Harness {
        val vmScope = kotlinx.coroutines.CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler))
        val authFlow = MutableStateFlow(UserSession(userId = 1L, userSessionCookie = "s1"))
        val savedIds = java.util.concurrent.CopyOnWriteArrayList<String>()
        val repo = RaceShortRepo()
        val engine = TestPlaybackEngine()
        val lib = object : LibraryRepository by Fixtures.RaceLibraryRepo() {
            override suspend fun saveWatchProgress(
                videoId: String,
                title: String,
                thumbnailUrl: String,
                durationMs: Long,
                positionMs: Long,
                ownerName: String,
            ) {
                savedIds.add(videoId)
                if (failHistory) throw IOException("履歴書込失敗")
            }
        }
        val vm = ShortsViewModel(
            videoRepository = repo,
            playbackManager = engine,
            ngPreferencesDataSource = NgPreferencesDataSource(Fixtures.InMemoryStore()),
            playerPreferencesDataSource = PlayerPreferencesDataSource(Fixtures.InMemoryStore()),
            libraryRepository = lib,
            interactionRepository = Fixtures.unusedProxy(),
            accountSessionTracker = AccountSessionTracker(Fixtures.RaceAuthRepo(authFlow), vmScope),
            requestScope = vmScope,
        )
        return Harness(vm, repo, engine, authFlow, savedIds, vmScope)
    }

    private suspend fun awaitWallTime(condition: suspend () -> Boolean) {
        withContext(Dispatchers.Default) {
            withTimeout(WAIT_TIMEOUT_MS) {
                while (!condition()) kotlinx.coroutines.yield()
            }
        }
    }

    @Test
    fun `連続遷移A_B_Cで遅延詳細やコメント失敗が遅れてもCの状態と再生を維持する`() = runTest {
        val h = createHarness(testScheduler)
        try {
            val detailA = CompletableDeferred<Result<VideoDetail>>()
            val commentB = CompletableDeferred<Result<List<CommentItem>>>()
            h.repo.detailGates["ssA"] = detailA
            h.repo.commentGates["ssB"] = commentB
            val queue = listOf(shortSummary("ssA"), shortSummary("ssB"), shortSummary("ssC"))

            h.vm.openShortById("ssA", context = null, initialQueue = queue)
            h.vm.onPageSettled(1, context = null)
            h.vm.onPageSettled(2, context = null)
            awaitWallTime {
                h.vm.uiState.value.activeDetail?.id == "ssC" &&
                    !h.vm.uiState.value.isLoadingCurrentVideo &&
                    h.engine.lastPreparedVideoId == "ssC" &&
                    h.savedHistoryIds.isNotEmpty()
            }
            runCurrent()

            assertEquals("ssC", h.vm.uiState.value.activeDetail?.id)
            assertEquals("ssC", h.engine.lastPreparedVideoId)
            assertEquals(1, h.engine.prepareInvocationCount)
            assertEquals(listOf("ssC"), h.savedHistoryIds)

            val detailCallsBefore = h.repo.detailCalls
            h.vm.onPageSettled(2, context = null)
            runCurrent()
            assertEquals(detailCallsBefore, h.repo.detailCalls)
            assertEquals(1, h.engine.prepareInvocationCount)

            detailA.complete(Result.success(sampleDetail("ssA", "旧A")))
            commentB.complete(Result.failure(IOException("旧コメント失敗")))
            runCurrent()

            assertEquals("ssC", h.vm.uiState.value.activeDetail?.id)
            assertEquals("ssC", h.engine.lastPreparedVideoId)
            assertEquals(1, h.engine.prepareInvocationCount)
            assertNull(h.vm.uiState.value.errorMessage)
        } finally {
            h.close()
        }
    }

    @Test
    fun `先読みは重複取得を抑止しキャッシュ再利用と離脱後やアカウント切替後の汚染を防ぐ`() = runTest {
        val h = createHarness(testScheduler)
        val stalePrefetch = CompletableDeferred<Result<VideoDetail>>()
        val reloadGateSs2 = CompletableDeferred<Result<VideoDetail>>()
        try {
            val prefetchGate = CompletableDeferred<Result<VideoDetail>>()
            h.repo.detailGates["ss2"] = prefetchGate
            val queue = listOf(shortSummary("ss1"), shortSummary("ss2"), shortSummary("ss3"))
            h.vm.updateUiState { it.copy(items = queue) }

            h.vm.prefetchNextShort(1, context = null)
            h.vm.prefetchNextShort(1, context = null)
            runCurrent()
            assertEquals(1, h.repo.detailCallsById("ss2"))

            prefetchGate.complete(Result.success(sampleDetail("ss2", "先読み済み2")))
            awaitWallTime { h.vm.getPageCache("ss2") != null }
            assertNotNull(h.vm.getPageCache("ss2"))
            // ss2 の再生で自動的に始まる ss3 の先読みを、開始前から保留する。
            h.repo.detailGates["ss3"] = stalePrefetch
            h.repo.useNonCancellable = true
            h.vm.onPageSettled(1, context = null)
            awaitWallTime {
                h.vm.uiState.value.activeDetail?.id == "ss2" &&
                    !h.vm.uiState.value.isLoadingCurrentVideo &&
                    h.repo.prefetchEntered.isCompleted &&
                    h.vm.prefetchJobs["ss3"] != null
            }
            assertEquals("ss2", h.vm.uiState.value.activeDetail?.id)
            assertEquals(1, h.repo.detailCallsById("ss2"))

            runCurrent()
            assertTrue(h.repo.prefetchEntered.isCompleted)
            val oldJob = checkNotNull(h.vm.prefetchJobs["ss3"])
            assertEquals(1, h.repo.detailCallsById("ss3"))

            h.repo.detailGates["ss2"] = reloadGateSs2
            h.authFlow.value = UserSession(userId = 2L, userSessionCookie = "s2")
            runCurrent()
            assertNull(h.vm.getPageCache("ss2"))

            stalePrefetch.complete(Result.success(sampleDetail("ss3", "旧アカウント先読み")))
            runCurrent()
            withTimeout(WAIT_TIMEOUT_MS) { oldJob.join() }
            assertTrue(h.repo.prefetchReturned.isCompleted)
            assertNull(h.vm.getPageCache("ss3"))
        } finally {
            reloadGateSs2.cancel()
            stalePrefetch.cancel()
            h.close()
        }
    }

    @Test
    fun `履歴保存が失敗してもショート再生は継続しアカウント切替でコメント所有情報を消去する`() = runTest {
        val h = createHarness(testScheduler, failHistory = true)
        val reloadGateSs1 = CompletableDeferred<Result<VideoDetail>>()
        try {
            h.repo.commentsById["ss1"] = listOf(
                CommentItem(
                    id = "c1", no = 1L, vposMs = 100L, body = "自コメ",
                    fork = CommentFork.MAIN, isMyComment = true, nicoruId = "nic_1",
                )
            )
            h.vm.openShortById("ss1", context = null, initialQueue = listOf(shortSummary("ss1")))
            awaitWallTime { h.vm.uiState.value.activeDetail?.id == "ss1" && !h.vm.uiState.value.isLoadingCurrentVideo && h.savedHistoryIds.isNotEmpty() }

            assertEquals(listOf("ss1"), h.savedHistoryIds)
            assertEquals("ss1", h.engine.lastPreparedVideoId)
            assertEquals("ss1", h.vm.uiState.value.activeDetail?.id)
            assertNull(h.vm.uiState.value.errorMessage)
            assertTrue(h.vm.uiState.value.comments.single().isMyComment)

            val detailCallsBeforeSwitch = h.repo.detailCalls
            h.repo.detailGates["ss1"] = reloadGateSs1
            h.authFlow.value = UserSession(userId = 2L, userSessionCookie = "s2")
            runCurrent()
            assertTrue(h.vm.uiState.value.comments.none { it.isMyComment || it.nicoruId != null })
            assertNull(h.vm.getPageCache("ss1"))
            assertTrue(h.repo.detailCalls > detailCallsBeforeSwitch)
        } finally {
            reloadGateSs1.cancel()
            h.close()
        }
    }

    private class RaceShortRepo : VideoRepository by Fixtures.RaceQueueVideoRepo() {
        val detailGates = mutableMapOf<String, CompletableDeferred<Result<VideoDetail>>>()
        val commentGates = mutableMapOf<String, CompletableDeferred<Result<List<CommentItem>>>>()
        val commentsById = mutableMapOf<String, List<CommentItem>>()
        private val detailCounts = java.util.concurrent.ConcurrentHashMap<String, Int>()
        @Volatile var detailCalls = 0
        var useNonCancellable = false
        val prefetchEntered = CompletableDeferred<Unit>()
        val prefetchReturned = CompletableDeferred<Unit>()

        fun detailCallsById(id: String): Int = detailCounts[id] ?: 0

        override suspend fun getVideoDetail(videoId: String, expectedSession: SessionRequestGuard?): Result<VideoDetail> {
            detailCalls++
            detailCounts[videoId] = (detailCounts[videoId] ?: 0) + 1
            val gate = detailGates.remove(videoId)
            if (gate != null) {
                if (!useNonCancellable) return gate.await()
                prefetchEntered.complete(Unit)
                return withContext(NonCancellable) { gate.await() }.also { prefetchReturned.complete(Unit) }
            }
            return Result.success(sampleDetail(videoId, videoId))
        }

        override suspend fun getStreamSession(
            videoId: String, preferredQualityId: String?, qualityPreference: QualityPreference, expectedSession: SessionRequestGuard?,
        ): Result<VideoStreamSession> =
            Result.success(VideoStreamSession(videoId, "https://example.com/$videoId.m3u8", "b", "720p", "a"))

        override suspend fun getVideoComments(
            videoId: String, whenTimestampSec: Long?, expectedSession: SessionRequestGuard?,
        ): Result<List<CommentItem>> {
            val gate = commentGates.remove(videoId)
            if (gate != null) return gate.await()
            return Result.success(commentsById[videoId].orEmpty())
        }
    }

    private companion object {
        const val WAIT_TIMEOUT_MS = 5_000L
        fun shortSummary(id: String) = VideoSummary(id, id, 0, 0, 0, 0, 30, "", "", contentType = "short")
        fun sampleDetail(id: String, title: String) = VideoDetail(id, title, "", 30L, "", 1L, 0L, 0L, 0L, ownerName = "u")
    }
}
