package com.github.stm7128.hycohyco.ui.settings.search

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.CommentNgConfig
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig
import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode
import com.github.stm7128.hycohyco.domain.model.QualityPreference
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.player.danmaku.DanmakuDisplaySettings
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoOverlayHost
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoScaffold
import com.github.stm7128.hycohyco.ui.settings.QualitySheetTarget
import com.github.stm7128.hycohyco.ui.settings.SettingsAccountSection
import com.github.stm7128.hycohyco.ui.settings.SettingsDanmakuSection
import com.github.stm7128.hycohyco.ui.settings.SettingsHomeSection
import com.github.stm7128.hycohyco.ui.settings.SettingsNgFilterSection
import com.github.stm7128.hycohyco.ui.settings.SettingsPlayerSection
import com.github.stm7128.hycohyco.ui.settings.SettingsQualitySection
import com.github.stm7128.hycohyco.ui.settings.SettingsShareSection
import com.github.stm7128.hycohyco.ui.settings.SettingsThemeSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * 検索結果タップから実際の設定行への自動スクロール・アンカー登録・副作用抑止テスト。
 */
class SettingsSearchNavigationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun hyperOsSearchNavigatesToAutoPipWithoutTriggeringActions() {
        verifyNavigationAndAnchors(AppThemeMode.HYPER_OS, isLoggedIn = false)
    }

    @Test
    fun materialYouSearchNavigatesToShareSettingWithoutTriggeringActions() {
        verifyNavigationAndAnchors(AppThemeMode.MATERIAL_YOU, isLoggedIn = true)
    }

    private fun verifyNavigationAndAnchors(themeMode: AppThemeMode, isLoggedIn: Boolean) {
        val themeSettings = ThemeSettings(themeMode = themeMode, darkThemeConfig = DarkThemeConfig.DARK)
        val availability = SettingsAvailabilityContext(
            themeMode = themeMode,
            darkThemeConfig = DarkThemeConfig.DARK,
            sdkInt = 34,
            isLoggedIn = isLoggedIn,
            isWatchHistorySyncReady = isLoggedIn,
            isAutoUpdateCheckEnabled = true,
        )
        var actionCallbacks = 0
        lateinit var anchorRegistry: SettingsAnchorRegistry
        lateinit var holder: SettingsSearchStateHolder

        composeRule.setContent {
            val scrollState = rememberScrollState()
            anchorRegistry = remember { SettingsAnchorRegistry() }
            holder = remember { SettingsSearchStateHolder(initialContext = availability) }
            val uiState by holder.uiState.collectAsState()

            SettingsSearchNavigationEffect(
                stateHolder = holder,
                uiState = uiState,
                scrollState = scrollState,
                anchorRegistry = anchorRegistry,
                availabilityContext = availability,
                hasCompetingOverlay = false,
            )

            HycoTheme(themeSettings) {
                HycoOverlayHost {
                    HycoScaffold { innerPadding ->
                        CompositionLocalProvider(
                            LocalSettingsAnchorRegistry provides anchorRegistry,
                            LocalSettingsHighlightTarget provides uiState.highlightedTarget?.target,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(scrollState)
                                    .padding(innerPadding)
                                    .padding(16.dp),
                            ) {
                                Column(modifier = Modifier.settingsSearchContainer(anchorRegistry)) {
                                    SettingsSearchEntryRow(onClick = holder::openSheet)
                                    Spacer(Modifier.height(16.dp))
                                    SettingsAccountSection(
                                        userSession = if (isLoggedIn) {
                                            UserSession(userId = 1L, nickname = "テストユーザー", userSessionCookie = "dummy_cookie")
                                        } else {
                                            UserSession()
                                        },
                                        onLoginClick = { actionCallbacks++ },
                                        onLogoutClick = { actionCallbacks++ },
                                        onProfileClick = { actionCallbacks++ },
                                    )
                                    Spacer(Modifier.height(16.dp))
                                    SettingsThemeSection(
                                        themeSettings = themeSettings,
                                        onThemeModeChanged = { actionCallbacks++ },
                                        onDarkThemeConfigChanged = { actionCallbacks++ },
                                        onDynamicColorChanged = { actionCallbacks++ },
                                        onAmoledBlackChanged = { actionCallbacks++ },
                                        onBlurEnabledChanged = { actionCallbacks++ },
                                    )
                                    Spacer(Modifier.height(16.dp))
                                    SettingsHomeSection(
                                        defaultHomeMode = themeSettings.defaultHomeMode,
                                        onDefaultHomeModeChanged = { actionCallbacks++ },
                                        showShortsBottomTab = true,
                                        onShowShortsBottomTabChanged = { actionCallbacks++ },
                                    )
                                    Spacer(Modifier.height(16.dp))
                                    SettingsPlayerSection(
                                        gestureMode = PlayerGestureMode.FULLSCREEN_ONLY,
                                        onGestureModeChanged = { actionCallbacks++ },
                                        doubleTapSeekSeconds = 10,
                                        onDoubleTapSeekSecondsChanged = { actionCallbacks++ },
                                        isAutoplayEnabled = true,
                                        onAutoplayEnabledChanged = { actionCallbacks++ },
                                        isResumePlaybackEnabled = true,
                                        onResumePlaybackEnabledChanged = { actionCallbacks++ },
                                        isAutoEnterPip = true,
                                        onAutoEnterPipChanged = { actionCallbacks++ },
                                        isCoexistAudio = false,
                                        onCoexistAudioChanged = { actionCallbacks++ },
                                    )
                                    Spacer(Modifier.height(16.dp))
                                    SettingsQualitySection(
                                        defaultQualityWifi = QualityPreference.AUTO,
                                        defaultQualityCellular = QualityPreference.P360,
                                        onOpenQualitySheet = { _: QualitySheetTarget -> actionCallbacks++ },
                                    )
                                    Spacer(Modifier.height(16.dp))
                                    SettingsDanmakuSection(
                                        danmakuSettings = DanmakuDisplaySettings(),
                                        onUpdateDanmakuSettings = { actionCallbacks++ },
                                    )
                                    Spacer(Modifier.height(16.dp))
                                    SettingsNgFilterSection(
                                        ngConfig = CommentNgConfig(ngWords = listOf("test1", "test2")),
                                        onUpdateNgConfig = { actionCallbacks++ },
                                    )
                                    Spacer(Modifier.height(16.dp))
                                    SettingsShareSection(
                                        useNicovideoGay = false,
                                        onUseNicovideoGayChanged = { actionCallbacks++ },
                                    )
                                }
                            }
                        }

                        SettingsSearchSheet(
                            uiState = uiState,
                            onQueryChange = holder::updateQuery,
                            onClearQuery = holder::clearQuery,
                            onSelectTarget = holder::selectTarget,
                            onDismissRequest = holder::dismissSheet,
                            onDismissFinished = holder::onSheetDismissFinished,
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()
        // 画面上の主要アンカーが登録されていることを確認
        assertTrue(anchorRegistry.hasAnchor(SettingsSearchTarget.Item(SettingId.AUTO_ENTER_PIP)))
        assertTrue(anchorRegistry.hasAnchor(SettingsSearchTarget.Item(SettingId.USE_NICOVIDEO_GAY)))
        assertTrue(anchorRegistry.hasAnchor(SettingsSearchTarget.Item(SettingId.NG_WORDS)))
        if (themeMode == AppThemeMode.MATERIAL_YOU) {
            assertTrue(anchorRegistry.hasAnchor(SettingsSearchTarget.Item(SettingId.DYNAMIC_COLOR)))
        } else {
            assertTrue(anchorRegistry.hasAnchor(SettingsSearchTarget.Item(SettingId.CHROME_BLUR)))
        }

        // 検索入口からキーワード入力し結果を選択する
        val query = if (themeMode == AppThemeMode.HYPER_OS) "小窓" else "Discord"
        val targetId = if (themeMode == AppThemeMode.HYPER_OS) SettingId.AUTO_ENTER_PIP else SettingId.USE_NICOVIDEO_GAY
        composeRule.onNodeWithTag("settings_search_entry").performClick()
        composeRule.onNodeWithTag("settings_search_input").performTextInput(query)
        composeRule.onNodeWithTag("settings_search_result_item:${targetId.name}").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            !holder.uiState.value.isSheetVisible &&
                holder.uiState.value.activeScrollRequest == null &&
                holder.uiState.value.highlightedTarget?.target == SettingsSearchTarget.Item(targetId)
        }
        composeRule.onNodeWithTag(settingsAnchorTestTag(SettingsSearchTarget.Item(targetId))).assertIsDisplayed()
        assertEquals(0, actionCallbacks)
    }
}
