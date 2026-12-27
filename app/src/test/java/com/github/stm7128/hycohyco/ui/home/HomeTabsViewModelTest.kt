package com.github.stm7128.hycohyco.ui.home

import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.domain.model.HomeRecommendFeed
import com.github.stm7128.hycohyco.domain.model.HomeRecommendVideo
import com.github.stm7128.hycohyco.domain.model.HomeTabLayout
import com.github.stm7128.hycohyco.domain.model.RankingGenre
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeTabsViewModelTest {

    @Test
    fun `初期設定到着前はランキング通信を行わず設定確定後に起動タブだけを取得する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val themeRepo = FakeHomeThemeRepository()
        val videoRepo = FakeHomeVideoRepository()
        val cloudRepo = FakeHomeCloudLibraryRepository()
        val authRepo = FakeHomeAuthRepository()

        val vm = HomeViewModel(
            videoRepository = videoRepo,
            authRepository = authRepo,
            cloudLibraryRepository = cloudRepo,
            themeRepository = themeRepo,
            accountSessionTracker = AccountSessionTracker(authRepo, scope),
            requestScope = scope,
        )

        // 設定未到着の間は準備未完了で、通信も 0 回
        assertFalse(vm.tabsUiState.value.isLayoutReady)
        assertEquals(0, videoRepo.rankingCalls)
        assertEquals(0, videoRepo.recommendCalls)
        assertEquals(0, videoRepo.shortsCalls)
        // 設定未到着時の手動タブ選択は無視される
        vm.selectHomeMode(HomeMode.RANKING)
        assertEquals(0, videoRepo.rankingCalls)

        // 起動タブを SHORTS として設定到着すると SHORTS だけ 1 回取得する
        themeRepo.emitLayout(
            HomeTabLayout.resolve(
                orderedModes = listOf(HomeMode.SHORTS, HomeMode.RECOMMEND, HomeMode.RANKING, HomeMode.FOLLOW),
                defaultHomeMode = HomeMode.SHORTS,
            )
        )
        assertTrue(vm.tabsUiState.value.isLayoutReady)
        assertEquals(HomeMode.SHORTS, vm.tabsUiState.value.selectedMode)
        assertEquals(0, videoRepo.rankingCalls)
        assertEquals(1, videoRepo.shortsCalls)
    }

    @Test
    fun `起動先がフォロー新着のとき設定とログインの到着順序に関わらず1回だけ取得する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))

        // ケース1: 未ログインで設定先着 → 後からログイン
        val theme1 = FakeHomeThemeRepository()
        val auth1 = FakeHomeAuthRepository(UserSession())
        val cloud1 = FakeHomeCloudLibraryRepository()
        val vm1 = HomeViewModel(
            videoRepository = FakeHomeVideoRepository(),
            authRepository = auth1,
            cloudLibraryRepository = cloud1,
            themeRepository = theme1,
            accountSessionTracker = AccountSessionTracker(auth1, scope),
            requestScope = scope,
        )
        theme1.emitLayout(HomeTabLayout.resolve(defaultHomeMode = HomeMode.FOLLOW))
        assertEquals(HomeMode.FOLLOW, vm1.tabsUiState.value.selectedMode)
        assertEquals(0, cloud1.followCalls)

        auth1.session.value = testHomeUser(1L, "cookieA")
        assertEquals(1, cloud1.followCalls)

        // ケース2: ログイン先着 → 後から設定到着
        val theme2 = FakeHomeThemeRepository()
        val auth2 = FakeHomeAuthRepository(testHomeUser(2L, "cookieB"))
        val cloud2 = FakeHomeCloudLibraryRepository()
        val vm2 = HomeViewModel(
            videoRepository = FakeHomeVideoRepository(),
            authRepository = auth2,
            cloudLibraryRepository = cloud2,
            themeRepository = theme2,
            accountSessionTracker = AccountSessionTracker(auth2, scope),
            requestScope = scope,
        )
        assertEquals(0, cloud2.followCalls)
        theme2.emitLayout(HomeTabLayout.resolve(defaultHomeMode = HomeMode.FOLLOW))
        assertEquals(1, cloud2.followCalls)
    }

    @Test
    fun `並べ替えや再表示や起動先変更では閲覧中タブを維持し消滅時のみ有効な起動先へ移る`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val themeRepo = FakeHomeThemeRepository()
        val videoRepo = FakeHomeVideoRepository()
        val authRepo = FakeHomeAuthRepository()
        val vm = HomeViewModel(
            videoRepository = videoRepo,
            authRepository = authRepo,
            cloudLibraryRepository = FakeHomeCloudLibraryRepository(),
            themeRepository = themeRepo,
            accountSessionTracker = AccountSessionTracker(authRepo, scope),
            requestScope = scope,
        )

        themeRepo.emitLayout(HomeTabLayout.resolve(defaultHomeMode = HomeMode.RANKING))
        assertEquals(1, videoRepo.rankingCalls)

        vm.selectHomeMode(HomeMode.RECOMMEND)
        assertEquals(HomeMode.RECOMMEND, vm.tabsUiState.value.selectedMode)
        assertEquals(1, videoRepo.recommendCalls)

        // 並べ替え・起動先変更・他タブ非表示でも RECOMMEND が残っていれば維持し再取得しない
        themeRepo.emitLayout(
            HomeTabLayout.resolve(
                orderedModes = listOf(HomeMode.SHORTS, HomeMode.RECOMMEND, HomeMode.FOLLOW, HomeMode.RANKING),
                hiddenModes = setOf(HomeMode.RANKING),
                defaultHomeMode = HomeMode.SHORTS,
            )
        )
        assertEquals(HomeMode.RECOMMEND, vm.tabsUiState.value.selectedMode)
        assertEquals(1, videoRepo.recommendCalls)
        assertEquals(0, videoRepo.shortsCalls)

        // RECOMMEND が非表示になると有効な起動先 SHORTS へ移り未取得なので 1 回取得する
        themeRepo.emitLayout(
            HomeTabLayout.resolve(
                orderedModes = listOf(HomeMode.SHORTS, HomeMode.RECOMMEND, HomeMode.FOLLOW, HomeMode.RANKING),
                hiddenModes = setOf(HomeMode.RANKING, HomeMode.RECOMMEND),
                defaultHomeMode = HomeMode.SHORTS,
            )
        )
        assertEquals(HomeMode.SHORTS, vm.tabsUiState.value.selectedMode)
        assertEquals(1, videoRepo.shortsCalls)

        // 再表示して再度 SHORTS を消しても、既にキャッシュ有効な RECOMMEND へ移る際は再取得しない
        themeRepo.emitLayout(
            HomeTabLayout.resolve(
                orderedModes = listOf(HomeMode.RECOMMEND, HomeMode.SHORTS, HomeMode.FOLLOW, HomeMode.RANKING),
                hiddenModes = setOf(HomeMode.SHORTS),
                defaultHomeMode = HomeMode.RECOMMEND,
            )
        )
        assertEquals(HomeMode.RECOMMEND, vm.tabsUiState.value.selectedMode)
        assertEquals(1, videoRepo.recommendCalls)
    }

    @Test
    fun `取得中の重複要求と非表示タブ操作を拒否し遅延応答で選択を変えない`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val themeRepo = FakeHomeThemeRepository()
        val videoRepo = FakeHomeVideoRepository()
        val authRepo = FakeHomeAuthRepository()
        val vm = HomeViewModel(
            videoRepository = videoRepo,
            authRepository = authRepo,
            cloudLibraryRepository = FakeHomeCloudLibraryRepository(),
            themeRepository = themeRepo,
            accountSessionTracker = AccountSessionTracker(authRepo, scope),
            requestScope = scope,
        )

        themeRepo.emitLayout(
            HomeTabLayout.resolve(
                hiddenModes = setOf(HomeMode.FOLLOW),
                defaultHomeMode = HomeMode.RANKING,
            )
        )

        // 非表示の FOLLOW タブ選択は拒否される
        vm.selectHomeMode(HomeMode.FOLLOW)
        assertEquals(HomeMode.RANKING, vm.tabsUiState.value.selectedMode)

        // RECOMMEND 取得中に再度選択しても重複リクエストを発行しない
        val pendingRec = CompletableDeferred<Result<HomeRecommendFeed>>()
        videoRepo.pendingRecommend = pendingRec
        vm.selectHomeMode(HomeMode.RECOMMEND)
        vm.selectHomeMode(HomeMode.RECOMMEND)
        assertEquals(1, videoRepo.recommendCalls)

        // 取得完了前に RECOMMEND が隠れて SHORTS へ移った後に遅延応答が返っても選択を変えない
        themeRepo.emitLayout(
            HomeTabLayout.resolve(
                hiddenModes = setOf(HomeMode.RECOMMEND),
                defaultHomeMode = HomeMode.SHORTS,
            )
        )
        assertEquals(HomeMode.SHORTS, vm.tabsUiState.value.selectedMode)
        pendingRec.complete(Result.success(HomeRecommendFeed(videos = listOf(HomeRecommendVideo(testHomeSummary("smLate"))))))
        assertEquals(HomeMode.SHORTS, vm.tabsUiState.value.selectedMode)

        // ランキングが非表示中のジャンル変更は無視される
        themeRepo.emitLayout(
            HomeTabLayout.resolve(
                hiddenModes = setOf(HomeMode.RANKING, HomeMode.RECOMMEND, HomeMode.FOLLOW, HomeMode.TAG_WATCH),
                defaultHomeMode = HomeMode.SHORTS,
            )
        )
        assertFalse(vm.tabsUiState.value.showTabBar)
        val rankingCallsBefore = videoRepo.rankingCalls
        vm.selectGenre(RankingGenre.GAME)
        assertEquals(rankingCallsBefore, videoRepo.rankingCalls)
    }

    @Test
    fun `設定監視失敗時はフォールバック表示で再試行でき設定なし構成は既定値で開始する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val themeRepo = FakeHomeThemeRepository().apply { failNextObservation = true }
        val videoRepo = FakeHomeVideoRepository()
        val authRepo = FakeHomeAuthRepository()

        val vm = HomeViewModel(
            videoRepository = videoRepo,
            authRepository = authRepo,
            cloudLibraryRepository = FakeHomeCloudLibraryRepository(),
            themeRepository = themeRepo,
            accountSessionTracker = AccountSessionTracker(authRepo, scope),
            requestScope = scope,
        )

        assertTrue(vm.tabsUiState.value.isLayoutReady)
        assertNotNull(vm.tabsUiState.value.layoutError)
        assertEquals(HomeMode.RANKING, vm.tabsUiState.value.selectedMode)
        assertEquals(1, videoRepo.rankingCalls)

        // 再試行でカスタム配置へ復帰しエラーバナーが消える
        vm.retryTabLayoutObservation()
        themeRepo.emitLayout(
            HomeTabLayout.resolve(
                orderedModes = listOf(HomeMode.SHORTS, HomeMode.RECOMMEND, HomeMode.FOLLOW, HomeMode.RANKING),
                hiddenModes = setOf(HomeMode.RANKING),
                defaultHomeMode = HomeMode.SHORTS,
            )
        )
        assertNull(vm.tabsUiState.value.layoutError)
        assertEquals(HomeMode.SHORTS, vm.tabsUiState.value.selectedMode)

        // themeRepository = null のテスト構成は既定値で即座に開始する
        val legacyVm = HomeViewModel(videoRepository = FakeHomeVideoRepository(), requestScope = scope)
        assertTrue(legacyVm.tabsUiState.value.isLayoutReady)
        assertEquals(HomeTabLayout.DEFAULT_ORDER, legacyVm.tabsUiState.value.visibleModes)
        assertEquals(HomeMode.RANKING, legacyVm.tabsUiState.value.selectedMode)
    }
}
