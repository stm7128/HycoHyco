package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.AppInstallMethod
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.AppUpdateCheckInterval
import com.github.stm7128.hycohyco.domain.model.CommentNgConfig
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig
import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode
import com.github.stm7128.hycohyco.domain.model.QualityPreference
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.player.danmaku.DanmakuDisplaySettings
import com.github.stm7128.hycohyco.ui.common.AppUpdateUiState
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoScaffold
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTopBar
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons
import com.github.stm7128.hycohyco.ui.settings.search.SettingsAnchorRegistry
import com.github.stm7128.hycohyco.ui.settings.search.settingsSearchContainer

/**
 * 設定画面の 6 グループそれぞれのサブ画面コンテンツと戻る付きヘッダーを描画するホスト。
 */
@Composable
internal fun SettingsSubPageHost(
    group: SettingsGroupId,
    scrollState: ScrollState,
    contentPadding: PaddingValues,
    anchorRegistry: SettingsAnchorRegistry,
    userSession: UserSession,
    themeSettings: ThemeSettings,
    onBack: () -> Unit,
    onSelectGroup: (SettingsGroupId) -> Unit,
    onThemeModeChanged: (AppThemeMode) -> Unit,
    onDarkThemeConfigChanged: (DarkThemeConfig) -> Unit,
    onDynamicColorChanged: (Boolean) -> Unit,
    onAmoledBlackChanged: (Boolean) -> Unit,
    onBlurEnabledChanged: (Boolean) -> Unit,
    onDefaultHomeModeChanged: (HomeMode) -> Unit,
    showShortsBottomTab: Boolean,
    onShowShortsBottomTabChanged: (Boolean) -> Unit,
    gestureMode: PlayerGestureMode,
    onGestureModeChanged: (PlayerGestureMode) -> Unit,
    doubleTapSeekSeconds: Int,
    onDoubleTapSeekSecondsChanged: (Int) -> Unit,
    isAutoplayEnabled: Boolean,
    onAutoplayEnabledChanged: (Boolean) -> Unit,
    isResumePlaybackEnabled: Boolean,
    onResumePlaybackEnabledChanged: (Boolean) -> Unit,
    isAutoEnterPip: Boolean,
    onAutoEnterPipChanged: (Boolean) -> Unit,
    isCoexistAudio: Boolean,
    onCoexistAudioChanged: (Boolean) -> Unit,
    defaultQualityWifi: QualityPreference,
    defaultQualityCellular: QualityPreference,
    onOpenQualitySheet: (QualitySheetTarget) -> Unit,
    danmakuSettings: DanmakuDisplaySettings,
    onUpdateDanmakuSettings: (DanmakuDisplaySettings) -> Unit,
    ngConfig: CommentNgConfig,
    onUpdateNgConfig: (CommentNgConfig) -> Unit,
    useNicovideoGay: Boolean,
    onUseNicovideoGayChanged: (Boolean) -> Unit,
    syncViewModel: SettingsWatchHistorySyncViewModel,
    syncUiState: SettingsWatchHistorySyncUiState,
    updateState: AppUpdateUiState,
    diagnosticInfo: DiagnosticInfo,
    isDebuggable: Boolean,
    crashDiagnosticsSummary: String,
    onOpenHomeTabEditor: () -> Unit,
    onSetAutoCheckEnabled: (Boolean) -> Unit,
    onSetCheckInterval: (AppUpdateCheckInterval) -> Unit,
    onSetInstallMethod: (AppInstallMethod) -> Unit,
    onCheckUpdatesManually: () -> Unit,
    onOpenChangelog: () -> Unit,
    onShowDebugSample: () -> Unit,
    onOpenCrashDiagnostics: () -> Unit,
    onOpenOperationGuide: () -> Unit,
    onOpenExternalUrl: (String) -> Unit,
    onCopyDiagnostics: (String) -> Unit,
) {
    if (group == SettingsGroupId.ABOUT) {
        SettingsAboutPage(
            themeSettings = themeSettings,
            diagnosticInfo = diagnosticInfo,
            crashDiagnosticsSummary = crashDiagnosticsSummary,
            scrollState = scrollState,
            contentPadding = contentPadding,
            anchorRegistry = anchorRegistry,
            onBack = onBack,
            onOpenUpdatesCheck = {
                onSelectGroup(SettingsGroupId.UPDATES)
                onCheckUpdatesManually()
            },
            onOpenCrashDiagnostics = onOpenCrashDiagnostics,
            onOpenOperationGuide = onOpenOperationGuide,
            onOpenExternalUrl = onOpenExternalUrl,
            onCopyDiagnostics = onCopyDiagnostics,
        )
        return
    }

    val layoutDirection = LocalLayoutDirection.current
    HycoScaffold(
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            HycoTopBar(
                title = group.title,
                navigationIcon = {
                    HycoIconButton(onClick = onBack) {
                        HycoIcon(
                            imageVector = HycoIcons.ArrowBack,
                            contentDescription = "戻る",
                            tint = HycoTheme.colors.onSurface,
                        )
                    }
                },
            )
        },
    ) { topBarPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(
                    start = contentPadding.calculateStartPadding(layoutDirection) + 16.dp,
                    end = contentPadding.calculateEndPadding(layoutDirection) + 16.dp,
                    top = topBarPadding.calculateTopPadding() + 16.dp,
                    bottom = contentPadding.calculateBottomPadding() + 20.dp,
                )
                .settingsSearchContainer(anchorRegistry),
        ) {
            when (group) {
                SettingsGroupId.APPEARANCE_HOME -> {
                    SettingsThemeSection(
                        themeSettings = themeSettings,
                        onThemeModeChanged = onThemeModeChanged,
                        onDarkThemeConfigChanged = onDarkThemeConfigChanged,
                        onDynamicColorChanged = onDynamicColorChanged,
                        onAmoledBlackChanged = onAmoledBlackChanged,
                        onBlurEnabledChanged = onBlurEnabledChanged,
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    SettingsHomeSection(
                        homeTabLayout = themeSettings.homeTabLayout,
                        onOpenHomeTabEditor = onOpenHomeTabEditor,
                        onDefaultHomeModeChanged = onDefaultHomeModeChanged,
                        showShortsBottomTab = showShortsBottomTab,
                        onShowShortsBottomTabChanged = onShowShortsBottomTabChanged,
                    )
                }

                SettingsGroupId.PLAYBACK_QUALITY -> {
                    SettingsPlayerSection(
                        gestureMode = gestureMode,
                        onGestureModeChanged = onGestureModeChanged,
                        doubleTapSeekSeconds = doubleTapSeekSeconds,
                        onDoubleTapSeekSecondsChanged = onDoubleTapSeekSecondsChanged,
                        isAutoplayEnabled = isAutoplayEnabled,
                        onAutoplayEnabledChanged = onAutoplayEnabledChanged,
                        isResumePlaybackEnabled = isResumePlaybackEnabled,
                        onResumePlaybackEnabledChanged = onResumePlaybackEnabledChanged,
                        isAutoEnterPip = isAutoEnterPip,
                        onAutoEnterPipChanged = onAutoEnterPipChanged,
                        isCoexistAudio = isCoexistAudio,
                        onCoexistAudioChanged = onCoexistAudioChanged,
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    SettingsQualitySection(
                        defaultQualityWifi = defaultQualityWifi,
                        defaultQualityCellular = defaultQualityCellular,
                        onOpenQualitySheet = onOpenQualitySheet,
                    )
                }

                SettingsGroupId.COMMENTS_DANMAKU -> {
                    SettingsDanmakuSection(
                        danmakuSettings = danmakuSettings,
                        onUpdateDanmakuSettings = onUpdateDanmakuSettings,
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    SettingsNgFilterSection(
                        ngConfig = ngConfig,
                        onUpdateNgConfig = onUpdateNgConfig,
                    )
                }

                SettingsGroupId.DATA_SYNC_SHARE -> {
                    SettingsWatchHistorySyncSection(
                        userSession = userSession,
                        viewModel = syncViewModel,
                        externalUiState = syncUiState,
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    SettingsBackupSection()
                    Spacer(modifier = Modifier.height(16.dp))
                    SettingsStorageSection()
                    Spacer(modifier = Modifier.height(16.dp))
                    SettingsShareSection(
                        useNicovideoGay = useNicovideoGay,
                        onUseNicovideoGayChanged = onUseNicovideoGayChanged,
                    )
                }

                SettingsGroupId.UPDATES -> {
                    SettingsUpdateSectionContent(
                        updateState = updateState,
                        appVersion = diagnosticInfo.appVersion,
                        isDebuggable = isDebuggable,
                        onSetAutoCheckEnabled = onSetAutoCheckEnabled,
                        onSetCheckInterval = onSetCheckInterval,
                        onSetInstallMethod = onSetInstallMethod,
                        onCheckManually = onCheckUpdatesManually,
                        onOpenChangelog = onOpenChangelog,
                        onShowDebugSample = onShowDebugSample,
                    )
                }

                SettingsGroupId.ABOUT -> Unit
            }
        }
    }
}
