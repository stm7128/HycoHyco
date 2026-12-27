package com.github.stm7128.hycohyco.ui.home

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig
import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.domain.model.HomeRecommendFeed
import com.github.stm7128.hycohyco.domain.model.HomeTabLayout
import com.github.stm7128.hycohyco.domain.model.RankingGenre
import com.github.stm7128.hycohyco.domain.model.RankingTerm
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.domain.repository.ThemeRepository
import com.github.stm7128.hycohyco.domain.repository.VideoRepository
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoOverlayHost
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoScaffold
import com.github.stm7128.hycohyco.ui.settings.SettingsHomeSection
import java.lang.reflect.Proxy
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * [HomeScreen] と [SettingsHomeSection] の両テーマ表示テスト。
 *
 * 複数タブ時の順序・クリックと本文一致・非表示除外、1件時のタブ列省略、
 * 起動先候補の連動、および下部ショート表示設定との独立性を検証する（AndroidTest、端末未実行）。
 */
class HomeTabsDisplayTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun hyperOsHomeTabsReflectOrderSingleTabHidesBarAndIndependence() {
        verifyHomeAndSettings(AppThemeMode.HYPER_OS)
    }

    @Test
    fun materialYouHomeTabsReflectOrderSingleTabHidesBarAndIndependence() {
        verifyHomeAndSettings(AppThemeMode.MATERIAL_YOU)
    }

    private fun verifyHomeAndSettings(themeMode: AppThemeMode) {
        val initialLayout = HomeTabLayout.resolve(
            orderedModes = listOf(HomeMode.SHORTS, HomeMode.RECOMMEND, HomeMode.FOLLOW, HomeMode.RANKING, HomeMode.TAG_WATCH),
            hiddenModes = setOf(HomeMode.RANKING, HomeMode.TAG_WATCH),
            defaultHomeMode = HomeMode.SHORTS,
        )
        val settingsFlow = MutableStateFlow(
            ThemeSettings(
                themeMode = themeMode,
                darkThemeConfig = DarkThemeConfig.DARK,
                defaultHomeMode = initialLayout.defaultHomeMode,
                homeTabOrder = initialLayout.orderedModes,
                hiddenHomeTabs = initialLayout.hiddenModes,
            )
        )
        val themeRepo = TestDisplayThemeRepository(settingsFlow)
        val vm = HomeViewModel(
            videoRepository = TestDisplayVideoRepository(),
            authRepository = TestDisplayAuthRepository(),
            themeRepository = themeRepo,
        )

        composeRule.setContent {
            val settings by settingsFlow.collectAsState()
            var showShortsBottom by remember { mutableStateOf(true) }
            HycoTheme(settings) {
                HycoOverlayHost {
                    HycoScaffold {
                        Column {
                            SettingsHomeSection(
                                homeTabLayout = settings.homeTabLayout,
                                onOpenHomeTabEditor = {},
                                onDefaultHomeModeChanged = { settingsFlow.value = settings.copy(defaultHomeMode = it) },
                                showShortsBottomTab = showShortsBottom,
                                onShowShortsBottomTabChanged = { showShortsBottom = it },
                            )
                            HomeScreen(
                                onPlayVideo = {},
                                viewModel = vm,
                            )
                        }
                    }
                }
            }
        }

        composeRule.waitForIdle()
        // 複数件時はタブ列が表示され、初期起動先 SHORTS の本文が表示される
        composeRule.onNodeWithTag(HomeScreenTags.TAB_BAR).assertIsDisplayed()
        composeRule.onNodeWithText("おすすめのニコニコショート").assertIsDisplayed()
        assertEquals(listOf(HomeMode.SHORTS, HomeMode.RECOMMEND, HomeMode.FOLLOW), vm.tabsUiState.value.visibleModes)

        // 「おすすめ」タップで本文がおすすめに一致
        composeRule.onNodeWithText("おすすめ").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("おすすめ動画").assertIsDisplayed()

        // 下部ショート表示設定をオフにしても上部タブの「ショート」は維持される（独立性）
        composeRule.onNodeWithText("ボトムバーに「ショート」タブを表示").performClick()
        composeRule.waitForIdle()
        assertTrue(HomeMode.SHORTS in vm.tabsUiState.value.visibleModes)

        // 起動先選択候補には表示中タブだけが出るため、非表示の「ランキング」はドロップダウン候補にも出ない
        composeRule.onNodeWithText("起動時の表示タブ").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("ランキング").assertDoesNotExist()
        // 候補から「おすすめ」を選んで閉じる（タブ行とドロップダウンの両方に「おすすめ」があるため末尾要素を選択）
        composeRule.onAllNodesWithText("おすすめ").onLast().performClick()
        composeRule.waitForIdle()

        // 表示タブを FOLLOW のみ1件にするとタブ列が省略されフォロー画面本文が直接表示される
        settingsFlow.value = settingsFlow.value.copy(
            hiddenHomeTabs = setOf(HomeMode.SHORTS, HomeMode.RECOMMEND, HomeMode.RANKING, HomeMode.TAG_WATCH),
            defaultHomeMode = HomeMode.FOLLOW,
        )
        composeRule.waitForIdle()
        assertFalse(vm.tabsUiState.value.showTabBar)
        composeRule.onNodeWithTag(HomeScreenTags.TAB_BAR).assertDoesNotExist()
        composeRule.onNodeWithText("ログインすると、フォロー中の投稿者の新着動画タイムラインが表示されます").assertIsDisplayed()
    }

    private class TestDisplayThemeRepository(
        private val flow: MutableStateFlow<ThemeSettings>,
    ) : ThemeRepository {
        override val themeSettings: Flow<ThemeSettings> = flow
        override val themeSettingsStrict: Flow<ThemeSettings> = flow
        override val homeTabLayout: Flow<HomeTabLayout> = flow.map { it.homeTabLayout }
        override suspend fun setThemeMode(mode: AppThemeMode) = Unit
        override suspend fun setDarkThemeConfig(config: DarkThemeConfig) = Unit
        override suspend fun setDynamicColor(enabled: Boolean) = Unit
        override suspend fun setAmoledBlack(enabled: Boolean) = Unit
        override suspend fun setBlurEnabled(enabled: Boolean) = Unit
        override suspend fun completeFirstLaunch(themeMode: AppThemeMode): Result<Unit> = Result.success(Unit)
        override suspend fun setDefaultHomeMode(mode: HomeMode) = Unit
        override suspend fun loadHomeTabLayout() = Result.success(flow.value.homeTabLayout)
        override suspend fun saveHomeTabLayout(layout: HomeTabLayout, expectedBaseLayout: HomeTabLayout?) =
            Result.success(layout)
    }

    private class TestDisplayAuthRepository : AuthRepository {
        override val userSession: Flow<UserSession> = MutableStateFlow(UserSession())
        override suspend fun importSessionCookie(cookieValue: String) = Result.success(UserSession())
        override suspend fun refreshProfile() = Result.success(UserSession())
        override suspend fun logout() = Unit
    }

    private class TestDisplayVideoRepository : VideoRepository by displayUnusedProxy() {
        override suspend fun getGenreRanking(genre: RankingGenre, term: RankingTerm, limit: Int) =
            Result.success(emptyList<VideoSummary>())

        override suspend fun getHomeRecommendFeed(limit: Int, expectedSession: SessionRequestGuard?) =
            Result.success(HomeRecommendFeed())

        override suspend fun getRecommendedShorts(limit: Int, expectedSession: SessionRequestGuard?) =
            Result.success(emptyList<VideoSummary>())
    }
}

private inline fun <reified T> displayUnusedProxy(): T {
    val type = T::class.java
    return type.cast(Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, _, _ ->
        error("unused")
    })!!
}
