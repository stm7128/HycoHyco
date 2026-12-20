package com.github.stm7128.hycohyco.ui.session

import com.github.stm7128.hycohyco.data.local.NgPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.PlayerPreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.CloudHistoryPage
import com.github.stm7128.hycohyco.domain.model.CloudMylist
import com.github.stm7128.hycohyco.domain.model.CloudWatchHistoryItem
import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.domain.model.HomeTabLayout
import com.github.stm7128.hycohyco.domain.model.LikeResult
import com.github.stm7128.hycohyco.domain.model.TagBatchMutationResult
import com.github.stm7128.hycohyco.domain.model.TagMutationOperation
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.session.SessionMismatchException
import com.github.stm7128.hycohyco.domain.model.RankingGenre
import com.github.stm7128.hycohyco.domain.model.RankingTerm
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.domain.repository.ThemeRepository
import com.github.stm7128.hycohyco.ui.home.HomeViewModel
import com.github.stm7128.hycohyco.ui.library.HistorySubTab
import com.github.stm7128.hycohyco.ui.library.LibrarySubTab
import com.github.stm7128.hycohyco.ui.library.LibraryViewModel
import com.github.stm7128.hycohyco.ui.library.MylistSubTab
import com.github.stm7128.hycohyco.ui.library.loadCloudWatchHistory
import com.github.stm7128.hycohyco.ui.library.openCloudMylist
import com.github.stm7128.hycohyco.ui.library.selectHistorySubTab
import com.github.stm7128.hycohyco.ui.library.selectMylistSubTab
import com.github.stm7128.hycohyco.ui.player.PlayerViewModel
import com.github.stm7128.hycohyco.ui.player.executeTagBatch
import com.github.stm7128.hycohyco.ui.player.loadUserMylists
import com.github.stm7128.hycohyco.ui.player.toggleLike
import com.github.stm7128.hycohyco.ui.shorts.ShortsViewModel
import com.github.stm7128.hycohyco.ui.shorts.toggleLike as shortsToggleLike
import com.github.stm7128.hycohyco.ui.shorts.togglePlaylistSheet
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AccountSessionViewModelIsolationTest {

    @Test
    fun `LibraryViewModelはログアウトやアカウント切替時にクラウド状態と遅延応答を破棄しローカル履歴を保持する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val authRepo = MutableAuthRepo(sessionTestUser(1L, "cookieA"))
        val tracker = AccountSessionTracker(authRepo, scope)
        val cloudRepo = SessionCloudStub()
        val libraryRepo = LocalLibraryStub()

        val vm = LibraryViewModel(
            libraryRepository = libraryRepo,
            authRepository = authRepo,
            cloudLibraryRepository = cloudRepo,
            accountSessionTracker = tracker,
            requestScope = scope,
        )

        vm.selectSubTab(LibrarySubTab.MYLIST)
        vm.selectMylistSubTab(MylistSubTab.CLOUD_MYLIST)
        vm.openCloudMylist(CloudMylist(11L, "Aのマイリスト"))
        assertEquals(1, vm.uiState.value.cloudMylists.size)
        assertEquals(11L, vm.uiState.value.activeCloudMylist?.id)
        assertEquals(1, vm.uiState.value.activeCloudMylistVideos.size)

        // 遅延するAのクラウド視聴履歴取得を開始した状態でBへ切替＆B側は失敗させる
        val delayedHistoryA = CompletableDeferred<Result<CloudHistoryPage<CloudWatchHistoryItem>>>()
        cloudRepo.pendingWatchHistory = delayedHistoryA
        vm.selectSubTab(LibrarySubTab.HISTORY)
        vm.selectHistorySubTab(HistorySubTab.CLOUD_WATCH)
        vm.loadCloudWatchHistory(reset = true)

        cloudRepo.pendingWatchHistory = CompletableDeferred<Result<CloudHistoryPage<CloudWatchHistoryItem>>>().apply {
            complete(Result.failure(IllegalStateException("B取得失敗")))
        }
        cloudRepo.mylistsByCookie["user_session=cookieB"] = Result.failure(IllegalStateException("Bマイリスト失敗"))
        authRepo.session.value = sessionTestUser(2L, "cookieB")

        // A の遅延応答が遅れて届いても B の画面へ混入しない
        delayedHistoryA.complete(
            Result.success(CloudHistoryPage(listOf(CloudWatchHistoryItem("h1", "2026-12-13", 10L, sessionTestSummary("smA_hist")))))
        )

        assertTrue(vm.uiState.value.cloudMylists.isEmpty())
        assertNull(vm.uiState.value.activeCloudMylist)
        assertTrue(vm.uiState.value.activeCloudMylistVideos.isEmpty())
        assertTrue(vm.uiState.value.cloudWatchItems.isEmpty())
        assertFalse(vm.uiState.value.cloudWatchHasLoaded)
        assertEquals(1, vm.uiState.value.historyItems.size)
        assertEquals(1, vm.uiState.value.playlists.size)
    }

    @Test
    fun `HomeViewModelはアカウント切替後にBのおすすめ取得が失敗してもAのおすすめ動画やタグとショートを残さない`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val authRepo = MutableAuthRepo(sessionTestUser(1L, "cookieA"))
        val tracker = AccountSessionTracker(authRepo, scope)
        val videoRepo = SessionVideoStub()
        val cloudRepo = SessionCloudStub()

        val vm = HomeViewModel(
            videoRepository = videoRepo,
            authRepository = authRepo,
            cloudLibraryRepository = cloudRepo,
            accountSessionTracker = tracker,
            requestScope = scope,
        )

        vm.selectHomeMode(HomeMode.RECOMMEND)
        assertEquals(listOf("smRecA"), vm.recommendFeed.value.videos.map { it.video.contentId })
        assertEquals(listOf("A専用タグ"), vm.recommendFeed.value.recommendedTags)
        vm.selectHomeMode(HomeMode.SHORTS)
        assertEquals(listOf("ssShortA"), vm.shortsFeed.value.map { it.contentId })
        vm.selectHomeMode(HomeMode.RECOMMEND)

        // B のおすすめ取得が失敗する場合でも A のおすすめ・タグ・ショートを即座に空へ戻す
        videoRepo.recommendShouldFail = true
        authRepo.session.value = sessionTestUser(2L, "cookieB")

        assertTrue(vm.recommendFeed.value.videos.isEmpty())
        assertTrue(vm.recommendFeed.value.recommendedTags.isEmpty())
        assertTrue(vm.shortsFeed.value.isEmpty())
        assertTrue(vm.recommendError.value != null)
    }

    @Test
    fun `PlayerViewModelはアカウント切替時にマイリストやリアクション状態とタグバッチを即時遮断し世代を進める`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val authRepo = MutableAuthRepo(sessionTestUser(1L, "cookieA"))
        val tracker = AccountSessionTracker(authRepo, scope)
        val store = InMemorySessionPreferencesStore()
        val videoRepo = SessionVideoStub()
        val interactionRepo = SessionInteractionStub()
        val cloudRepo = SessionCloudStub()

        val vm = PlayerViewModel(
            videoRepository = videoRepo,
            playbackManager = FakeSessionPlaybackEngine(),
            ngPreferencesDataSource = NgPreferencesDataSource(store),
            libraryRepository = LocalLibraryStub(),
            playerPreferencesDataSource = PlayerPreferencesDataSource(store),
            interactionRepository = interactionRepo,
            authRepository = authRepo,
            cloudLibraryRepository = cloudRepo,
            accountSessionTracker = tracker,
            requestScope = scope,
        )

        vm.playVideo("sm100")
        vm.loadUserMylists()
        val genA = vm.uiState.value.sessionGeneration
        assertTrue(vm.uiState.value.isLiked)
        assertEquals(1, vm.uiState.value.userMylists.size)

        val delayedLikeA = CompletableDeferred<Result<LikeResult>>()
        val delayedTagA = CompletableDeferred<Result<TagBatchMutationResult>>()
        interactionRepo.pendingLike = delayedLikeA
        videoRepo.pendingBatchTag = delayedTagA

        vm.toggleLike()
        vm.executeTagBatch(listOf(TagMutationOperation.Add("新タグ")), "変更")

        videoRepo.detailLikedForNext = false
        authRepo.session.value = sessionTestUser(2L, "cookieB")

        delayedLikeA.complete(Result.success(LikeResult(true, "ありがとう")))
        delayedTagA.completeExceptionally(SessionMismatchException())

        assertNotEquals(genA, vm.uiState.value.sessionGeneration)
        assertTrue(vm.uiState.value.userMylists.isEmpty())
        assertFalse(vm.uiState.value.isLiked)
        assertFalse(vm.uiState.value.isLikeSubmitting)
        assertFalse(vm.uiState.value.tagEditState.isSubmitting)
        assertNull(vm.uiState.value.likeThanksMessage)
    }

    @Test
    fun `ShortsViewModelはアカウント切替後にAのマイリストやキャッシュを再利用せずBの情報を再取得する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val authRepo = MutableAuthRepo(sessionTestUser(1L, "cookieA"))
        val tracker = AccountSessionTracker(authRepo, scope)
        val store = InMemorySessionPreferencesStore()
        val videoRepo = SessionVideoStub()
        val interactionRepo = SessionInteractionStub()
        val cloudRepo = SessionCloudStub()

        val vm = ShortsViewModel(
            videoRepository = videoRepo,
            playbackManager = FakeSessionPlaybackEngine(),
            ngPreferencesDataSource = NgPreferencesDataSource(store),
            playerPreferencesDataSource = PlayerPreferencesDataSource(store),
            libraryRepository = LocalLibraryStub(),
            interactionRepository = interactionRepo,
            cloudLibraryRepository = cloudRepo,
            authRepository = authRepo,
            accountSessionTracker = tracker,
            requestScope = scope,
        )

        vm.openShortById("ss1", context = null)
        vm.togglePlaylistSheet(true)
        assertEquals(1, cloudRepo.getMylistsCallCount)
        assertEquals("Aのマイリスト", vm.uiState.value.userMylists.single().name)
        val genA = vm.uiState.value.sessionGeneration

        val delayedLikeA = CompletableDeferred<Result<LikeResult>>()
        interactionRepo.pendingLike = delayedLikeA
        vm.shortsToggleLike()

        authRepo.session.value = sessionTestUser(2L, "cookieB")
        delayedLikeA.complete(Result.success(LikeResult(true, "Aお礼")))

        assertNotEquals(genA, vm.uiState.value.sessionGeneration)
        assertTrue(vm.uiState.value.userMylists.isEmpty())
        assertNull(vm.uiState.value.likeThanksMessage)

        // B で再度プレイリストシートを開くと A の一覧を再利用せず B 用に再取得する
        vm.togglePlaylistSheet(true)
        assertEquals(2, cloudRepo.getMylistsCallCount)
        assertEquals("Bのマイリスト", vm.uiState.value.userMylists.single().name)
    }

    @Test
    fun `HomeViewModelはカスタムタブ配置でのセッション切替時に非表示分を含め旧データを破棄しランキング条件を保つ`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val authRepo = MutableAuthRepo(sessionTestUser(1L, "cookieA"))
        val tracker = AccountSessionTracker(authRepo, scope)
        val videoRepo = SessionVideoStub()
        val cloudRepo = SessionCloudStub()
        val themeFlow = kotlinx.coroutines.flow.MutableStateFlow(
            ThemeSettings(
                defaultHomeMode = HomeMode.SHORTS,
                homeTabOrder = listOf(HomeMode.SHORTS, HomeMode.RANKING, HomeMode.RECOMMEND, HomeMode.FOLLOW),
                hiddenHomeTabs = emptySet(),
            )
        )
        val themeRepo = object : ThemeRepository {
            override val themeSettings = themeFlow
            override val themeSettingsStrict = themeFlow
            override val homeTabLayout = themeFlow.map { it.homeTabLayout }
            override suspend fun setThemeMode(mode: com.github.stm7128.hycohyco.domain.model.AppThemeMode) = Unit
            override suspend fun setDarkThemeConfig(config: com.github.stm7128.hycohyco.domain.model.DarkThemeConfig) = Unit
            override suspend fun setDynamicColor(enabled: Boolean) = Unit
            override suspend fun setAmoledBlack(enabled: Boolean) = Unit
            override suspend fun setBlurEnabled(enabled: Boolean) = Unit
            override suspend fun completeFirstLaunch(themeMode: com.github.stm7128.hycohyco.domain.model.AppThemeMode) = Result.success(Unit)
            override suspend fun setDefaultHomeMode(mode: HomeMode) = Unit
            override suspend fun loadHomeTabLayout() = Result.success(themeFlow.value.homeTabLayout)
            override suspend fun saveHomeTabLayout(layout: HomeTabLayout, expectedBaseLayout: HomeTabLayout?) = Result.success(layout)
        }

        val vm = HomeViewModel(
            videoRepository = videoRepo,
            authRepository = authRepo,
            cloudLibraryRepository = cloudRepo,
            themeRepository = themeRepo,
            accountSessionTracker = tracker,
            requestScope = scope,
        )

        vm.selectHomeMode(HomeMode.RECOMMEND)
        assertEquals(listOf("smRecA"), vm.recommendFeed.value.videos.map { it.video.contentId })
        vm.selectHomeMode(HomeMode.RANKING)
        vm.selectGenre(RankingGenre.GAME)
        vm.selectTerm(RankingTerm.MONTHLY)

        // RECOMMEND を非表示にしてからアカウント B へ切替 → 非表示分の旧データも破棄されランキング条件は維持される
        themeFlow.value = ThemeSettings(
            defaultHomeMode = HomeMode.RANKING,
            homeTabOrder = listOf(HomeMode.SHORTS, HomeMode.RANKING, HomeMode.RECOMMEND, HomeMode.FOLLOW),
            hiddenHomeTabs = setOf(HomeMode.RECOMMEND),
        )
        authRepo.session.value = sessionTestUser(2L, "cookieB")

        assertTrue(vm.recommendFeed.value.videos.isEmpty())
        assertTrue(vm.shortsFeed.value.isEmpty())
        assertEquals(RankingGenre.GAME, vm.selectedGenre.value)
        assertEquals(RankingTerm.MONTHLY, vm.selectedTerm.value)
        assertEquals(HomeMode.RANKING, vm.tabsUiState.value.selectedMode)
    }
}
