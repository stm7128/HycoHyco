package com.github.stm7128.hycohyco.ui.settings.search

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.AutoBackupSettings
import com.github.stm7128.hycohyco.domain.model.CommentNgConfig
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsAnalyticsBuilder
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsEntrySummary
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
import com.github.stm7128.hycohyco.ui.settings.SettingsAutoBackupBlockContent
import com.github.stm7128.hycohyco.ui.settings.SettingsBackupSectionContent
import com.github.stm7128.hycohyco.ui.settings.SettingsPlaybackStatsEntryContent
import com.github.stm7128.hycohyco.ui.settings.SettingsSectionsColumn
import com.github.stm7128.hycohyco.ui.settings.SettingsStorageSectionContent
import com.github.stm7128.hycohyco.ui.settings.SettingsWatchHistorySyncSectionContent
import com.github.stm7128.hycohyco.ui.settings.SettingsWatchHistorySyncUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue

/**
 * 設定画面の12種類の副作用コールバックを監視するスパイ。
 */
internal class SettingsSearchSideEffectSpy {
    var login = 0; var profile = 0; var logout = 0; var theme = 0; var playbackOrQuality = 0
    var ng = 0; var backupExport = 0; var backupImport = 0; var syncNow = 0; var clearImported = 0
    var clearCache = 0; var updateCheckOrInstall = 0; var externalLink = 0; var copyDiagnostics = 0
    var homeTabEditor = 0; var operationGuide = 0; var crashDiagnostics = 0; var playbackStats = 0

    fun total(): Int = login + profile + logout + theme + playbackOrQuality + ng +
        backupExport + backupImport + syncNow + clearImported + clearCache +
        updateCheckOrInstall + externalLink + copyDiagnostics + homeTabEditor + operationGuide +
        crashDiagnostics + playbackStats
}

/**
 * 本番 [SettingsSectionsColumn] を用いた設定検索 AndroidTest 共通ハーネス。
 */
internal class SettingsSearchNavigationHarness(
    val composeRule: ComposeContentTestRule,
    val availability: SettingsAvailabilityContext,
    val spy: SettingsSearchSideEffectSpy,
    val externalOverlay: MutableState<Boolean>,
    val anchorRegistry: SettingsAnchorRegistry,
    val holder: SettingsSearchStateHolder,
    val scrollState: ScrollState,
) {
    fun assertAllCatalogAnchorsRegistered() {
        for (entry in SettingsCatalog.entries) {
            val resolved = resolveSettingsAvailability(entry, availability)
            assertTrue("未登録アンカー: ${entry.id} -> ${resolved.target}", anchorRegistry.hasAnchor(resolved.target))
        }
        for (category in SettingsCategoryId.entries) {
            assertTrue("未登録カテゴリ: $category", anchorRegistry.hasAnchor(SettingsSearchTarget.Category(category)))
        }
    }

    fun searchSelectAndAwaitArrival(
        query: String,
        resultKey: String,
        expectedTarget: SettingsSearchTarget,
    ) {
        composeRule.onNodeWithTag("settings_search_entry").performClick()
        composeRule.onNodeWithTag("settings_search_input").performTextInput(query)
        composeRule.onNodeWithTag("settings_search_result_$resultKey").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000L) {
            !holder.uiState.value.isSheetVisible &&
                holder.uiState.value.activeScrollRequest == null &&
                holder.uiState.value.highlightedTarget?.target == expectedTarget
        }
        composeRule.onNodeWithTag(settingsAnchorTestTag(expectedTarget)).assertIsDisplayed()
        composeRule.onNodeWithTag("settings_search_announcement")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
    }

    fun verifyExternalOverlayCancelsAndDoesNotResurrect() {
        composeRule.runOnIdle { externalOverlay.value = true }
        composeRule.waitForIdle()
        assertNull(holder.uiState.value.highlightedTarget)
        assertNull(holder.uiState.value.announcement)
        composeRule.runOnIdle { externalOverlay.value = false }
        composeRule.waitForIdle()
        assertNull(holder.uiState.value.activeScrollRequest)
        assertNull(holder.uiState.value.highlightedTarget)
    }

    fun verifyBackupExportPositiveControl() {
        composeRule.onNodeWithTag(settingsAnchorTestTag(SettingsSearchTarget.Item(SettingId.BACKUP_EXPORT)))
            .performScrollTo()
            .performClick()
        assertEquals(1, spy.backupExport)
    }
}

/**
 * 本番 [SettingsSectionsColumn] と常駐 [SettingsSearchSheet] を構築してハーネスを返す。
 */
internal fun setUpSettingsSearchNavigationHarness(
    composeRule: ComposeContentTestRule,
    themeMode: AppThemeMode,
    isLoggedIn: Boolean,
): SettingsSearchNavigationHarness {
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
    val spy = SettingsSearchSideEffectSpy()
    val externalOverlay = mutableStateOf(false)
    lateinit var anchorRegistry: SettingsAnchorRegistry
    lateinit var holder: SettingsSearchStateHolder
    lateinit var scrollState: ScrollState

    composeRule.setContent {
        scrollState = rememberScrollState()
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
                                onThemeModeChanged = { spy.theme++ }, onDarkThemeConfigChanged = { spy.theme++ },
                                onDynamicColorChanged = { spy.theme++ }, onAmoledBlackChanged = { spy.theme++ },
                                onBlurEnabledChanged = { spy.theme++ }, onDefaultHomeModeChanged = { spy.playbackOrQuality++ },
                                showShortsBottomTab = true, onShowShortsBottomTabChanged = { spy.playbackOrQuality++ },
                                gestureMode = PlayerGestureMode.FULLSCREEN_ONLY, onGestureModeChanged = { spy.playbackOrQuality++ },
                                doubleTapSeekSeconds = 10, onDoubleTapSeekSecondsChanged = { spy.playbackOrQuality++ },
                                isAutoplayEnabled = true, onAutoplayEnabledChanged = { spy.playbackOrQuality++ },
                                isResumePlaybackEnabled = true, onResumePlaybackEnabledChanged = { spy.playbackOrQuality++ },
                                isAutoEnterPip = true, onAutoEnterPipChanged = { spy.playbackOrQuality++ },
                                isCoexistAudio = false, onCoexistAudioChanged = { spy.playbackOrQuality++ },
                                defaultQualityWifi = QualityPreference.AUTO, defaultQualityCellular = QualityPreference.P360,
                                onOpenQualitySheet = { spy.playbackOrQuality++ },
                                danmakuSettings = DanmakuDisplaySettings(), onUpdateDanmakuSettings = { spy.playbackOrQuality++ },
                                ngConfig = CommentNgConfig(ngWords = listOf("word1")), onUpdateNgConfig = { spy.ng++ },
                                useNicovideoGay = false, onUseNicovideoGayChanged = { spy.playbackOrQuality++ },
                                onLoginClick = { spy.login++ }, onLogoutClick = { spy.logout++ }, onProfileClick = { spy.profile++ },
                                onOpenHomeTabEditor = { spy.homeTabEditor++ },
                                leadingContent = { SettingsSearchEntryRow(onClick = holder::openSheet) },
                                playbackStatsSlot = {
                                    SettingsPlaybackStatsEntryContent(
                                        summary = PlaybackStatsEntrySummary(0L, 0, List(PlaybackStatsAnalyticsBuilder.ENTRY_RECENT_DAYS) { 0L }, false),
                                        isLoading = false,
                                        onOpenStats = { spy.playbackStats++ },
                                        modifier = Modifier.settingsSearchAnchor(SettingsSearchTarget.Item(SettingId.PLAYBACK_STATS)),
                                    )
                                },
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
                                        onExportClick = { spy.backupExport++ }, onImportClick = { spy.backupImport++ },
                                        autoBackupSlot = {
                                            SettingsAutoBackupBlockContent(
                                                settings = AutoBackupSettings(), isBusy = false,
                                                onSelectFolderClick = { spy.backupExport++ }, onSelectInterval = { spy.backupExport++ },
                                                onSelectMaxGenerations = { spy.backupExport++ }, onRunNowClick = { spy.backupExport++ },
                                            )
                                        },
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
                                        onOpenOperationGuide = { spy.operationGuide++ },
                                        onOpenCrashDiagnostics = { spy.crashDiagnostics++ },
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
    return SettingsSearchNavigationHarness(
        composeRule = composeRule,
        availability = availability,
        spy = spy,
        externalOverlay = externalOverlay,
        anchorRegistry = anchorRegistry,
        holder = holder,
        scrollState = scrollState,
    )
}
