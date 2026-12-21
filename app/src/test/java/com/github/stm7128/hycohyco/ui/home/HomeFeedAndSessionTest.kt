package com.github.stm7128.hycohyco.ui.home

import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.domain.model.HomeRecommendFeed
import com.github.stm7128.hycohyco.domain.model.HomeRecommendVideo
import com.github.stm7128.hycohyco.domain.model.HomeTabLayout
import com.github.stm7128.hycohyco.domain.model.RankingGenre
import com.github.stm7128.hycohyco.domain.model.RankingTerm
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryMutationEvent
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryRepository
import com.github.stm7128.hycohyco.domain.repository.VideoRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import java.io.IOException
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ホーム画面の各フィード取得・更新・失敗復旧・アカウント切替・補完キャッシュ隔離の回帰テスト。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeFeedAndSessionTest {

    private fun createEnv(
        scope: CoroutineScope,
        initialUser: UserSession = testHomeUser(1L, "cookieA"),
        themeRepo: FakeHomeThemeRepository = FakeHomeThemeRepository(),
    ): Triple<HomeViewModel, FakeHomeAuthRepository, Pair<ControllableHomeVideoRepo, ControllableHomeCloudRepo>> {
        val authRepo = FakeHomeAuthRepository(initialUser)
        val videoRepo = ControllableHomeVideoRepo()
        val cloudRepo = ControllableHomeCloudRepo()
        val vm = HomeViewModel(
            videoRepository = videoRepo,
            authRepository = authRepo,
            cloudLibraryRepository = cloudRepo,
            themeRepository = themeRepo,
            accountSessionTracker = AccountSessionTracker(authRepo, scope),
            requestScope = scope,
        )
        return Triple(vm, authRepo, videoRepo to cloudRepo)
    }

    @Test
    fun `アカウント切替後の遅延応答はおすすめとショートとフォローを上書きしない`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val themeRepo = FakeHomeThemeRepository()
        val (vm, authRepo, repos) = createEnv(scope, themeRepo = themeRepo)
        val (videoRepo, cloudRepo) = repos
        themeRepo.emitLayout(HomeTabLayout.resolve(defaultHomeMode = HomeMode.RECOMMEND))

        val recA = CompletableDeferred<Result<HomeRecommendFeed>>()
        val shortsA = CompletableDeferred<Result<List<VideoSummary>>>()
        val followA = CompletableDeferred<Result<List<VideoSummary>>>()
        videoRepo.nextRecommend = { recA.await() }
        videoRepo.nextShorts = { shortsA.await() }
        cloudRepo.nextFollow = { followA.await() }
        vm.loadRecommendFeed()
        vm.loadShortsFeed()
        vm.loadFollowFeed()

        videoRepo.nextRecommend = { Result.success(recommendOf("smRecB")) }
        videoRepo.nextShorts = { Result.success(listOf(testHomeSummary("ssShortB"))) }
        cloudRepo.nextFollow = { Result.success(listOf(testHomeSummary("smFollowB"))) }
        authRepo.session.value = testHomeUser(2L, "cookieB")
        runCurrent()
        assertEquals(listOf("smRecB"), vm.recommendFeed.value.videos.map { it.video.contentId })

        recA.complete(Result.success(recommendOf("smRecA")))
        shortsA.complete(Result.failure(IOException("旧ショート失敗")))
        followA.complete(Result.success(listOf(testHomeSummary("smFollowA"))))
        runCurrent()

        assertEquals(listOf("smRecB"), vm.recommendFeed.value.videos.map { it.video.contentId })
        assertTrue(vm.shortsFeed.value.isEmpty())
        assertNull(vm.shortsError.value)
        assertTrue(vm.followFeed.value.isEmpty())
        assertNull(vm.followError.value)
    }

    @Test
    fun `ログアウト時は個人化フィードと補完キャッシュを初期化しフォロー取得を行わない`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val themeRepo = FakeHomeThemeRepository()
        val (vm, authRepo, repos) = createEnv(scope, themeRepo = themeRepo)
        val (videoRepo, cloudRepo) = repos
        themeRepo.emitLayout(HomeTabLayout.resolve(defaultHomeMode = HomeMode.FOLLOW))
        assertEquals(1, cloudRepo.followCalls)
        assertEquals(1, videoRepo.summaryCalls)

        vm.selectHomeMode(HomeMode.RECOMMEND)
        assertEquals(1, vm.recommendFeed.value.videos.size)
        vm.selectHomeMode(HomeMode.FOLLOW)

        authRepo.session.value = UserSession()
        runCurrent()
        assertFalse(vm.isUserLoggedIn.value)
        assertTrue(vm.recommendFeed.value.videos.isEmpty())
        assertTrue(vm.followFeed.value.isEmpty())
        assertTrue(vm.shortsFeed.value.isEmpty())
        assertFalse(vm.videoSummaryCache.containsKey("smFollowRaw"))
        assertEquals(1, cloudRepo.followCalls)

        vm.loadFollowFeed()
        assertEquals(1, cloudRepo.followCalls)
    }

    @Test
    fun `フォロー新着の遅延補完はアカウント切替後にキャッシュと一覧を汚染しない`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val themeRepo = FakeHomeThemeRepository()
        val (vm, authRepo, repos) = createEnv(scope, themeRepo = themeRepo)
        val videoRepo = repos.first
        val pendingSummaryA = CompletableDeferred<Result<List<VideoSummary>>>()
        videoRepo.nextSummaries = { pendingSummaryA.await() }
        themeRepo.emitLayout(HomeTabLayout.resolve(defaultHomeMode = HomeMode.FOLLOW))
        assertEquals(1, videoRepo.summaryCalls)

        videoRepo.nextSummaries = {
            Result.success(listOf(testHomeSummary("smFollowRaw").copy(viewCounter = 999, ownerName = "投稿者B")))
        }
        authRepo.session.value = testHomeUser(2L, "cookieB")
        runCurrent()
        assertEquals(2, videoRepo.summaryCalls)
        assertEquals(999, vm.followFeed.value.single().viewCounter)
        assertEquals("投稿者B", vm.followFeed.value.single().ownerName)

        pendingSummaryA.complete(
            Result.success(listOf(testHomeSummary("smFollowRaw").copy(viewCounter = 111, ownerName = "投稿者A")))
        )
        runCurrent()
        assertEquals(999, vm.followFeed.value.single().viewCounter)
        assertEquals("投稿者B", vm.videoSummaryCache["smFollowRaw"]?.ownerName)
    }

    @Test
    fun `更新失敗時は既存のおすすめとフォローとショートを維持しランキング失敗から復旧する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val themeRepo = FakeHomeThemeRepository()
        val (vm, _, repos) = createEnv(scope, themeRepo = themeRepo)
        val (videoRepo, cloudRepo) = repos
        themeRepo.emitLayout(HomeTabLayout.resolve(defaultHomeMode = HomeMode.RECOMMEND))
        assertEquals(listOf("smRecDefault"), vm.recommendFeed.value.videos.map { it.video.contentId })

        videoRepo.nextRecommend = { Result.failure(IOException("おすすめ一時失敗")) }
        vm.refresh()
        assertEquals(listOf("smRecDefault"), vm.recommendFeed.value.videos.map { it.video.contentId })
        assertEquals("おすすめ一時失敗", vm.recommendError.value)
        assertFalse(vm.isRecommendLoading.value)
        videoRepo.nextRecommend = { Result.success(recommendOf("smRec2")) }
        vm.refresh()
        assertNull(vm.recommendError.value)
        assertEquals(listOf("smRec2"), vm.recommendFeed.value.videos.map { it.video.contentId })

        vm.selectHomeMode(HomeMode.SHORTS)
        videoRepo.nextShorts = { Result.failure(IOException("ショート一時失敗")) }
        vm.refresh()
        assertEquals(listOf("ssDefault"), vm.shortsFeed.value.map { it.contentId })
        assertEquals("ショート一時失敗", vm.shortsError.value)

        vm.selectHomeMode(HomeMode.FOLLOW)
        cloudRepo.nextFollow = { Result.failure(IOException("フォロー一時失敗")) }
        vm.refresh()
        assertEquals(listOf("smFollowRaw"), vm.followFeed.value.map { it.contentId })
        assertEquals("フォロー一時失敗", vm.followError.value)

        vm.selectHomeMode(HomeMode.RANKING)
        assertTrue(vm.uiState.value is HomeRankingUiState.Success)
        val pendingRank = CompletableDeferred<Result<List<VideoSummary>>>()
        videoRepo.nextRanking = { pendingRank.await() }
        vm.refresh()
        assertTrue(vm.isRankingRefreshing.value)
        assertTrue(vm.uiState.value is HomeRankingUiState.Success)
        pendingRank.complete(Result.failure(IOException("ランキング失敗")))
        assertFalse(vm.isRankingRefreshing.value)
        assertTrue(vm.uiState.value is HomeRankingUiState.Error)

        val callsBefore = videoRepo.rankingCalls
        videoRepo.nextRanking = { Result.success(listOf(testHomeSummary("smRankRecovered"))) }
        vm.selectGenre(RankingGenre.ALL)
        assertEquals(callsBefore + 1, videoRepo.rankingCalls)
        assertTrue(vm.uiState.value is HomeRankingUiState.Success)
        vm.selectGenre(RankingGenre.ALL)
        vm.selectTerm(RankingTerm.WEEKLY)
        assertEquals(callsBefore + 1, videoRepo.rankingCalls)
    }

    @Test
    fun `タブ設定エラー中と再試行中に手動選択したタブは復旧後も表示中なら維持される`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + StandardTestDispatcher(testScheduler))
        val themeRepo = FakeHomeThemeRepository().apply { failNextObservation = true }
        val (vm, _, repos) = createEnv(scope, initialUser = UserSession(), themeRepo = themeRepo)
        val videoRepo = repos.first
        runCurrent()
        assertNotNull(vm.tabsUiState.value.layoutError)

        vm.retryTabLayoutObservation()
        runCurrent()
        assertTrue(vm.tabsUiState.value.isLayoutRetrying)
        vm.selectHomeMode(HomeMode.SHORTS)
        runCurrent()
        assertEquals(HomeMode.SHORTS, vm.tabsUiState.value.selectedMode)

        themeRepo.emitLayout(
            HomeTabLayout.resolve(
                orderedModes = listOf(HomeMode.RECOMMEND, HomeMode.SHORTS, HomeMode.FOLLOW, HomeMode.RANKING),
                hiddenModes = setOf(HomeMode.RANKING),
                defaultHomeMode = HomeMode.RECOMMEND,
            )
        )
        runCurrent()
        assertNull(vm.tabsUiState.value.layoutError)
        assertFalse(vm.tabsUiState.value.isLayoutRetrying)
        assertEquals(HomeMode.SHORTS, vm.tabsUiState.value.selectedMode)
        assertEquals(1, videoRepo.shortsCalls)

        scope.cancel()
        assertTrue(vm.layoutObserveJob?.isActive != true)
    }

    private fun recommendOf(id: String) = HomeRecommendFeed(videos = listOf(HomeRecommendVideo(testHomeSummary(id))))

    private class ControllableHomeVideoRepo : VideoRepository by unusedRepoProxy() {
        var rankingCalls = 0
        var recommendCalls = 0
        var shortsCalls = 0
        var summaryCalls = 0
        var nextRanking: suspend () -> Result<List<VideoSummary>> = { Result.success(listOf(testHomeSummary("smRankDefault"))) }
        var nextRecommend: suspend () -> Result<HomeRecommendFeed> = {
            Result.success(HomeRecommendFeed(videos = listOf(HomeRecommendVideo(testHomeSummary("smRecDefault")))))
        }
        var nextShorts: suspend () -> Result<List<VideoSummary>> = { Result.success(listOf(testHomeSummary("ssDefault"))) }
        var nextSummaries: suspend () -> Result<List<VideoSummary>> = {
            Result.success(listOf(testHomeSummary("smFollowRaw").copy(viewCounter = 123, ownerName = "投稿者A")))
        }

        override suspend fun getGenreRanking(genre: RankingGenre, term: RankingTerm, limit: Int): Result<List<VideoSummary>> {
            rankingCalls++; return nextRanking()
        }
        override suspend fun getHomeRecommendFeed(limit: Int, expectedSession: SessionRequestGuard?): Result<HomeRecommendFeed> {
            recommendCalls++; return nextRecommend()
        }
        override suspend fun getRecommendedShorts(limit: Int, expectedSession: SessionRequestGuard?): Result<List<VideoSummary>> {
            shortsCalls++; return nextShorts()
        }
        override suspend fun getVideoSummaries(videoIds: List<String>): Result<List<VideoSummary>> {
            summaryCalls++; return nextSummaries()
        }
    }

    private class ControllableHomeCloudRepo : CloudLibraryRepository by unusedRepoProxy() {
        override val cloudMutations: Flow<CloudLibraryMutationEvent> = emptyFlow()
        var followCalls = 0
        var nextFollow: suspend () -> Result<List<VideoSummary>> = {
            Result.success(listOf(testHomeSummary("smFollowRaw").copy(viewCounter = 0)))
        }
        override suspend fun getFollowFeed(expectedSession: SessionRequestGuard?): Result<List<VideoSummary>> {
            followCalls++; return nextFollow()
        }
    }
}

private inline fun <reified T> unusedRepoProxy(): T = T::class.java.let { type ->
    type.cast(Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, _ ->
        error("想定外のメソッド呼び出し: ${method.name}")
    })!!
}
