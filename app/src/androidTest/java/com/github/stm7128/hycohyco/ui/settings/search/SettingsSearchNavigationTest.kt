package com.github.stm7128.hycohyco.ui.settings.search

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
import com.github.stm7128.hycohyco.ui.common.AppUpdateUiState
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoOverlayHost
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoScaffold
import com.github.stm7128.hycohyco.ui.designsystem.components.rememberHasOtherActiveOverlay
import com.github.stm7128.hycohyco.ui.settings.DiagnosticInfo
import com.github.stm7128.hycohyco.ui.settings.SettingsAppInfoAndSupportContent
import com.github.stm7128.hycohyco.ui.settings.SettingsBackupSectionContent
import com.github.stm7128.hycohyco.ui.settings.SettingsSectionsColumn
import com.github.stm7128.hycohyco.ui.settings.SettingsStorageSectionContent
import com.github.stm7128.hycohyco.ui.settings.SettingsWatchHistorySyncSectionContent
import com.github.stm7128.hycohyco.ui.settings.SettingsWatchHistorySyncUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * 本番の [SettingsSectionsColumn] を通した12種副作用非発生・全48項目到達・外部オーバーレイ競合・通知検証。
 */
class SettingsSearchNavigationTest {

    @get:Rule
    val composeRule = createComposeRule()

    private class SideEffectSpy {
        var logout = 0
        var theme = 0
        var playbackOrQuality = 0
        var ng = 0
        var backupExport = 0
        var backupImport = 0
        var syncNow = 0
        var clearImported = 0
        var clearCache = 0
        var updateCheckOrInstall = 0
        var externalLink = 0
        var copyDiagnostics = 0

        fun total(): Int = logout + theme + playbackOrQuality + ng + backupExport + backupImport +
            syncNow + clearImported + clearCache + updateCheckOrInstall + externalLink + copyDiagnostics
    }

    @Test
    fun hyperOsLoggedInCoversAll48ItemsAndTriggersNoSideEffects() {
        verifyFullCatalogNavigation(AppThemeMode.HYPER_OS, isLoggedIn = true, query = "Shizuku", expectedTarget = SettingId.UPDATE_INSTALL_METHOD)
    }

    @Test
    fun hyperOsGuestCoversAll48ItemsAndTriggersNoSideEffects() {
        verifyFullCatalogNavigation(AppThemeMode.HYPER_OS, isLoggedIn = false, query = "不具合", expectedTarget = SettingId.SUPPORT_BUG_REPORT)
    }

    @Test
    fun materialYouLoggedInCoversAll48ItemsAndTriggersNoSideEffects() {
        verifyFullCatalogNavigation(AppThemeMode.MATERIAL_YOU, isLoggedIn = true, query = "キャッシュを削除", expectedTarget = SettingId.STORAGE_CLEAR_CACHE)
    }

    @Test
    fun materialYouGuestCoversAll48ItemsAndTriggersNoSideEffects() {
        verifyFullCatalogNavigation(AppThemeMode.MATERIAL_YOU, isLoggedIn = false, query = "復元", expectedTarget = SettingId.BACKUP_IMPORT)
    }

    private fun verifyFullCatalogNavigation(
        themeMode: AppThemeMode,
        isLoggedIn: Boolean,
        query: String,
        expectedTarget: SettingId,
    ) {
        val themeSettings = ThemeSettings(themeMode = themeMode, darkThemeConfig = DarkThemeConfig.DARK)
        val availability = SettingsAvailabilityContext(
            themeMode = themeMode,
            darkThemeConfig = DarkThemeConfig.DARK,
            sdkInt = 34,
            isLoggedIn = isLoggedIn,
            isWatchHistorySyncReady = isLoggedIn,
            isAutoUpdateCheckEnabled = true,
        )
        val userSession = if (isLoggedIn) {
            UserSession(userId = 42L, nickname = "テスト利用者", userSessionCookie = "dummy_cookie")
        } else {
            UserSession()
        }
        val spy = SideEffectSpy()
        val externalOverlay = mutableStateOf(false)
        lateinit var anchorRegistry: SettingsAnchorRegistry
        lateinit var holder: SettingsSearchStateHolder

        composeRule.setContent {
            val scrollState = rememberScrollState()
            anchorRegistry = remember { SettingsAnchorRegistry() }
            holder = remember { SettingsSearchStateHolder(initialContext = availability) }
            val uiState by holder.uiState.collectAsState()
            val searchOverlayTag = remember { Any() }

            HycoTheme(themeSettings) {
                HycoOverlayHost {
                    val hasOtherOverlay = rememberHasOtherActiveOverlay(excludingTag = searchOverlayTag)
                    SettingsSearchNavigationEffect(
                        stateHolder = holder,
                        uiState = uiState,
                        scrollState = scrollState,
                        anchorRegistry = anchorRegistry,
                        availabilityContext = availability,
                        hasCompetingOverlay = externalOverlay.value || hasOtherOverlay,
                    )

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
                                SettingsSectionsColumn(
                                    anchorRegistry = anchorRegistry,
                                    userSession = userSession,
                                    themeSettings = themeSettings,
                                    onThemeModeChanged = { spy.theme++ },
                                    onDarkThemeConfigChanged = { spy.theme++ },
                                    onDynamicColorChanged = { spy.theme++ },
                                    onAmoledBlackChanged = { spy.theme++ },
                                    onBlurEnabledChanged = { spy.theme++ },
                                    onDefaultHomeModeChanged = { spy.playbackOrQuality++ },
                                    showShortsBottomTab = true,
                                    onShowShortsBottomTabChanged = { spy.playbackOrQuality++ },
                                    gestureMode = PlayerGestureMode.FULLSCREEN_ONLY,
                                    onGestureModeChanged = { spy.playbackOrQuality++ },
                                    doubleTapSeekSeconds = 10,
                                    onDoubleTapSeekSecondsChanged = { spy.playbackOrQuality++ },
                                    isAutoplayEnabled = true,
                                    onAutoplayEnabledChanged = { spy.playbackOrQuality++ },
                                    isResumePlaybackEnabled = true,
                                    onResumePlaybackEnabledChanged = { spy.playbackOrQuality++ },
                                    isAutoEnterPip = true,
                                    onAutoEnterPipChanged = { spy.playbackOrQuality++ },
                                    isCoexistAudio = false,
                                    onCoexistAudioChanged = { spy.playbackOrQuality++ },
                                    defaultQualityWifi = QualityPreference.AUTO,
                                    defaultQualityCellular = QualityPreference.P360,
                                    onOpenQualitySheet = { spy.playbackOrQuality++ },
                                    danmakuSettings = DanmakuDisplaySettings(),
                                    onUpdateDanmakuSettings = { spy.playbackOrQuality++ },
                                    ngConfig = CommentNgConfig(ngWords = listOf("word1")),
                                    onUpdateNgConfig = { spy.ng++ },
                                    useNicovideoGay = false,
                                    onUseNicovideoGayChanged = { spy.playbackOrQuality++ },
                                    onLoginClick = { },
                                    onLogoutClick = { spy.logout++ },
                                    onProfileClick = { },
                                    leadingContent = { SettingsSearchEntryRow(onClick = holder::openSheet) },
                                    watchHistorySyncSlot = {
                                        SettingsWatchHistorySyncSectionContent(
                                            userSession = userSession,
                                            uiState = SettingsWatchHistorySyncUiState(
                                                isLoggedIn = isLoggedIn,
                                                accountId = userSession.userId,
                                                isSyncStateLoaded = isLoggedIn,
                                            ),
                                            onSyncNow = { spy.syncNow++ },
                                            onSelectAutoSyncInterval = { spy.syncNow++ },
                                            onToggleWifiOnly = { spy.syncNow++ },
                                            onRequestClearImported = { spy.clearImported++ },
                                        )
                                    },
                                    backupSlot = {
                                        SettingsBackupSectionContent(
                                            isProcessing = false,
                                            onExportClick = { spy.backupExport++ },
                                            onImportClick = { spy.backupImport++ },
                                        )
                                    },
                                    storageSlot = {
                                        SettingsStorageSectionContent(
                                            usage = null,
                                            isProcessing = false,
                                            onClearCacheClick = { spy.clearCache++ },
                                        )
                                    },
                                    appInfoSlot = {
                                        SettingsAppInfoAndSupportContent(
                                            themeSettings = themeSettings,
                                            updateState = AppUpdateUiState(currentVersion = "1.9.0", autoCheckEnabled = true),
                                            diagnosticInfo = DiagnosticInfo("1.9.0", "Android 16 (API 36)", "Test", "HyperOS"),
                                            isDebuggable = false,
                                            onSetAutoCheckEnabled = { spy.updateCheckOrInstall++ },
                                            onSetCheckInterval = { spy.updateCheckOrInstall++ },
                                            onSetInstallMethod = { spy.updateCheckOrInstall++ },
                                            onCheckManually = { spy.updateCheckOrInstall++ },
                                            onShowDebugSample = { spy.updateCheckOrInstall++ },
                                            onOpenExternalUrl = { spy.externalLink++ },
                                            onCopyDiagnostics = { spy.copyDiagnostics++ },
                                        )
                                    },
                                )
                            }
                        }

                        SettingsSearchSheet(
                            uiState = uiState,
                            onQueryChange = holder::updateQuery,
                            onClearQuery = holder::clearQuery,
                            onSelectTarget = holder::selectTarget,
                            onDismissRequest = holder::dismissSheet,
                            onDismissFinished = holder::onSheetDismissFinished,
                            overlayTag = searchOverlayTag,
                        )
                    }
                }
            }
        }

        composeRule.waitForIdle()

        // 全48項目について実在アンカーまたは仕様上の代替移動先が登録済みであること
        for (entry in SettingsCatalog.entries) {
            val resolved = resolveSettingsAvailability(entry, availability)
            assertTrue("未登録アンカー: ${entry.id} -> ${resolved.target}", anchorRegistry.hasAnchor(resolved.target))
        }
        // 全14カテゴリ見出しが登録済みであること
        for (category in SettingsCategoryId.entries) {
            assertTrue("未登録カテゴリ: $category", anchorRegistry.hasAnchor(SettingsSearchTarget.Category(category)))
        }

        // 検索→選択→閉鎖→自動スクロール→強調・Polite通知（自己競合で消えないこと）
        composeRule.onNodeWithTag("settings_search_entry").performClick()
        composeRule.onNodeWithTag("settings_search_input").performTextInput(query)
        composeRule.onNodeWithTag("settings_search_result_item:${expectedTarget.name}").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            !holder.uiState.value.isSheetVisible &&
                holder.uiState.value.activeScrollRequest == null &&
                holder.uiState.value.highlightedTarget?.target == SettingsSearchTarget.Item(expectedTarget)
        }
        composeRule.onNodeWithTag(settingsAnchorTestTag(SettingsSearchTarget.Item(expectedTarget))).assertIsDisplayed()
        composeRule.onNodeWithTag("settings_search_announcement")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        assertEquals(0, spy.total())

        // 外部オーバーレイ表示で強調・通知が取消され、閉じた後も復活しない
        composeRule.runOnIdle { externalOverlay.value = true }
        composeRule.waitForIdle()
        assertNull(holder.uiState.value.highlightedTarget)
        assertNull(holder.uiState.value.announcement)
        composeRule.runOnIdle { externalOverlay.value = false }
        composeRule.waitForIdle()
        assertNull(holder.uiState.value.activeScrollRequest)
        assertNull(holder.uiState.value.highlightedTarget)

        // 陽性対照：直接元の設定行を操作したときだけ副作用が発生する
        composeRule.onNodeWithTag(settingsAnchorTestTag(SettingsSearchTarget.Item(SettingId.BACKUP_EXPORT)))
            .performScrollTo()
            .performClick()
        assertEquals(1, spy.backupExport)
    }
}
