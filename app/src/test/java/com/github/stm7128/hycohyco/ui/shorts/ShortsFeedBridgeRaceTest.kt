package com.github.stm7128.hycohyco.ui.shorts

import com.github.stm7128.hycohyco.data.local.NgPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.PlayerPreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.repository.VideoRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import com.github.stm7128.hycohyco.player.PlaybackQueueBridge
import com.github.stm7128.hycohyco.player.QueueSkipAvailability
import com.github.stm7128.hycohyco.ui.player.PlayerQueueBridgeRaceTest as Fixtures
import com.github.stm7128.hycohyco.ui.player.TestPlaybackEngine
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ShortsFeedBridgeRaceTest {
    private val bridge = PlaybackQueueBridge()
    private val requests = mutableListOf<CompletableDeferred<Result<List<VideoSummary>>>>()
    private var stops = 0
    private var responses = 0

    private fun TestScope.createVm(): ShortsViewModel {
        val auth = Fixtures.RaceAuthRepo(MutableStateFlow(UserSession(userId = 1L, userSessionCookie = "s1")))
        val repo = object : VideoRepository by Fixtures.RaceQueueVideoRepo() {
            override suspend fun getRecommendedShorts(limit: Int, expectedSession: SessionRequestGuard?): Result<List<VideoSummary>> {
                val request = CompletableDeferred<Result<List<VideoSummary>>>()
                requests.add(request)
                // 取消後にも応答が返る通信を再現する。
                return withContext(NonCancellable) { request.await() }.also { responses++ }
            }
        }
        return ShortsViewModel(
            videoRepository = repo,
            playbackManager = object : TestPlaybackEngine() {
                override fun stop() { stops++ }
            },
            ngPreferencesDataSource = NgPreferencesDataSource(Fixtures.InMemoryStore()),
            playerPreferencesDataSource = PlayerPreferencesDataSource(Fixtures.InMemoryStore()),
            libraryRepository = Fixtures.RaceLibraryRepo(),
            interactionRepository = Fixtures.unusedProxy(),
            accountSessionTracker = AccountSessionTracker(authRepository = auth, scope = backgroundScope),
            requestScope = backgroundScope,
            playbackQueueBridge = bridge,
        )
    }

    private fun startNormal() {
        bridge.attachNavigator(this, { true }, { true })
        bridge.updateAvailability(this, QueueSkipAvailability(true, true, true))
        assertTrue(bridge.requestSkipNext())
    }

    @Test
    fun `離脱後に旧フィードが成功しても通常再生を停止しない`() = runTest {
        val vm = createVm()
        vm.ensureTabFeedLoaded(null)
        runCurrent()
        assertTrue(vm.uiState.value.isLoadingFeed)
        vm.stopShortsPlayback()
        assertFalse(vm.uiState.value.isLoadingFeed)
        startNormal()
        requests.single().complete(Result.success(listOf(createPlaceholderSummary("ss1"))))
        runCurrent()
        assertEquals(1, responses)
        assertTrue(vm.uiState.value.items.isEmpty())
        assertTrue(bridge.requestSkipNext())
        assertEquals(0, stops)
    }

    @Test
    fun `再入後に旧要求が失敗しても新しい読込は継続する`() = runTest {
        val vm = createVm()
        vm.ensureTabFeedLoaded(null)
        runCurrent()
        vm.stopShortsPlayback()
        vm.ensureTabFeedLoaded(null)
        runCurrent()
        requests.first().complete(Result.failure(IllegalStateException("旧要求")))
        runCurrent()
        assertEquals(1, responses)
        assertTrue(vm.uiState.value.isLoadingFeed)
        assertNull(vm.uiState.value.errorMessage)
        requests.last().complete(Result.failure(IllegalStateException("新要求")))
        runCurrent()
        assertEquals(2, responses)
        assertFalse(vm.uiState.value.isLoadingFeed)
        assertEquals("新要求", vm.uiState.value.errorMessage)
    }

    @Test
    fun `アカウント切替時の再取得では新しいページを開始できる`() = runTest {
        val vm = createVm()
        runCurrent()
        vm.updateUiState { it.copy(items = listOf(createPlaceholderSummary("ss1"))) }
        vm.isShortsSessionActive = true
        vm.resetSessionBoundState(vm.currentSessionGuard().generation)
        runCurrent()
        assertTrue(vm.uiState.value.items.isEmpty())
        requests.single().complete(Result.success(listOf(createPlaceholderSummary("ss2"))))
        runCurrent()
        assertTrue(vm.isShortsSessionActive)
        assertEquals("ss2", vm.lastRequestedVideoId)
    }

    @Test
    fun `範囲外と離脱後のページ通知では通常キューを消さない`() = runTest {
        val vm = createVm()
        startNormal()
        vm.onPageSettled(-1, null)
        assertTrue(bridge.requestSkipNext())
        vm.updateUiState { it.copy(items = listOf(createPlaceholderSummary("ss1"))) }
        vm.stopShortsPlayback()
        vm.onPageSettled(0, null)
        runCurrent()
        assertTrue(bridge.requestSkipNext())
        assertEquals(0, stops)
    }
}
