package com.github.stm7128.hycohyco.ui.settings

import android.content.pm.ApplicationInfo
import android.os.Build
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.stm7128.hycohyco.data.local.NgPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.PlayerPreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.CommentNgConfig
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig
import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode
import com.github.stm7128.hycohyco.domain.model.QualityPreference
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.repository.AppUpdateRepository
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.player.danmaku.DanmakuDisplaySettings
import com.github.stm7128.hycohyco.ui.common.AppUpdateController
import com.github.stm7128.hycohyco.ui.common.HycoShareUtils
import com.github.stm7128.hycohyco.ui.common.openExternalWebLink
import com.github.stm7128.hycohyco.ui.designsystem.components.rememberHasOtherActiveOverlay
import com.github.stm7128.hycohyco.ui.settings.search.LocalSettingsAnchorRegistry
import com.github.stm7128.hycohyco.ui.settings.search.LocalSettingsHighlightTarget
import com.github.stm7128.hycohyco.ui.settings.search.SettingsAnchorRegistry
import com.github.stm7128.hycohyco.ui.settings.search.SettingsAvailabilityContext
import com.github.stm7128.hycohyco.ui.settings.search.SettingsSearchNavigationEffect
import com.github.stm7128.hycohyco.ui.settings.search.SettingsSearchStateHolder
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/**
 * メイン設定画面（iOS / HyperOS 風 2 階層構成）。
 * トップ画面（検索・アカウント・視聴統計・6 グループ）とサブ画面を管理し、
 * 設定検索からの選択時は所属グループへ自動遷移してから既存アンカー移動・強調を実行する。
 */
@Composable
fun SettingsScreen(
    themeSettings: ThemeSettings,
    onThemeModeChanged: (AppThemeMode) -> Unit,
    onDarkThemeConfigChanged: (DarkThemeConfig) -> Unit,
    onDynamicColorChanged: (Boolean) -> Unit,
    onAmoledBlackChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onBlurEnabledChanged: (Boolean) -> Unit = {},
    onDefaultHomeModeChanged: (HomeMode) -> Unit = {},
    gestureMode: PlayerGestureMode = PlayerGestureMode.FULLSCREEN_ONLY,
    onGestureModeChanged: (PlayerGestureMode) -> Unit = {},
    onPlayVideo: (String) -> Unit = {},
    onOpenShort: (String, List<VideoSummary>) -> Unit = { id, _ -> onPlayVideo(id) },
    onOpenPlaybackStats: () -> Unit = {},
    isTabSelected: Boolean = true,
    onSubPageActiveChanged: (Boolean) -> Unit = {},
    externalOverlayActive: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    authRepository: AuthRepository = koinInject(),
    playerPreferencesDataSource: PlayerPreferencesDataSource = koinInject(),
    ngPreferencesDataSource: NgPreferencesDataSource = koinInject(),
    appUpdateController: AppUpdateController = koinInject(),
    appUpdateRepository: AppUpdateRepository = koinInject(),
    syncViewModel: SettingsWatchHistorySyncViewModel = koinViewModel(),
    homeTabEditorViewModel: HomeTabEditorViewModel = koinViewModel(),
    crashDiagnosticsViewModel: SettingsCrashDiagnosticsViewModel = koinViewModel(),
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val userSession by authRepository.userSession.collectAsStateWithLifecycle(initialValue = UserSession())
    val syncUiState by syncViewModel.uiState.collectAsStateWithLifecycle()
    val updateUiState by appUpdateController.uiState.collectAsStateWithLifecycle()
    val crashUiState by crashDiagnosticsViewModel.uiState.collectAsStateWithLifecycle()
    val editorUiState by homeTabEditorViewModel.uiState.collectAsStateWithLifecycle()

    val useNicovideoGay by playerPreferencesDataSource.useNicovideoGay.collectAsStateWithLifecycle(initialValue = false)
    val defaultQualityWifi by playerPreferencesDataSource.defaultQualityWifi.collectAsStateWithLifecycle(initialValue = QualityPreference.AUTO)
    val defaultQualityCellular by playerPreferencesDataSource.defaultQualityCellular.collectAsStateWithLifecycle(initialValue = QualityPreference.P360)
    val isAutoplayEnabled by playerPreferencesDataSource.autoplayEnabled.collectAsStateWithLifecycle(initialValue = true)
    val isResumePlaybackEnabled by playerPreferencesDataSource.isResumePlaybackEnabled.collectAsStateWithLifecycle(initialValue = true)
    val doubleTapSeekSeconds by playerPreferencesDataSource.doubleTapSeekSeconds.collectAsStateWithLifecycle(initialValue = 10)
    val isAutoEnterPip by playerPreferencesDataSource.autoEnterPip.collectAsStateWithLifecycle(initialValue = true)
    val isCoexistAudio by playerPreferencesDataSource.coexistAudio.collectAsStateWithLifecycle(initialValue = false)
    val showShortsBottomTab by playerPreferencesDataSource.showShortsBottomTab.collectAsStateWithLifecycle(initialValue = true)
    val danmakuSettings by playerPreferencesDataSource.danmakuSettings.collectAsStateWithLifecycle(initialValue = DanmakuDisplaySettings())
    val ngConfig by ngPreferencesDataSource.ngConfig.collectAsStateWithLifecycle(initialValue = CommentNgConfig())

    var activeGroup by rememberSaveable { mutableStateOf<SettingsGroupId?>(null) }
    var activeQualitySheet by remember { mutableStateOf<QualitySheetTarget?>(null) }
    var isLoginSheetVisible by remember { mutableStateOf(false) }; var isGuideVisible by remember { mutableStateOf(false) }
    var isGuideDismissing by remember { mutableStateOf(false) }; var isChangelogVisible by remember { mutableStateOf(false) }
    var profileUserId by remember { mutableStateOf<Long?>(null) }
    val updateActiveGroup: (SettingsGroupId?) -> Unit = { nextGroup ->
        activeGroup = nextGroup
        onSubPageActiveChanged(nextGroup != null)
    }

    val rootScrollState = rememberScrollState(); val subScrollState = rememberScrollState()
    val diagnosticInfo = remember(context, themeSettings.themeMode) {
        IssueFeedbackHelper.collectDiagnosticInfo(context, themeSettings.themeMode)
    }
    val isDebuggable = remember(context) { (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0 }

    LaunchedEffect(Unit) { appUpdateController.refreshInstallAvailability(context) }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) appUpdateController.refreshInstallAvailability(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(isTabSelected) { if (!isTabSelected && activeGroup != null) updateActiveGroup(null) }
    DisposableEffect(Unit) { onDispose { onSubPageActiveChanged(false) } }

    val isSyncReady = syncUiState.isLoggedIn && userSession.isLoggedIn &&
        syncUiState.isSyncStateLoaded && syncUiState.accountId == userSession.userId
    val availabilityContext = remember(
        themeSettings.themeMode, themeSettings.darkThemeConfig,
        userSession.isLoggedIn, isSyncReady, updateUiState.autoCheckEnabled,
    ) {
        SettingsAvailabilityContext(
            themeMode = themeSettings.themeMode, darkThemeConfig = themeSettings.darkThemeConfig,
            sdkInt = Build.VERSION.SDK_INT, isLoggedIn = userSession.isLoggedIn,
            isWatchHistorySyncReady = isSyncReady, isAutoUpdateCheckEnabled = updateUiState.autoCheckEnabled,
        )
    }

    val anchorRegistry = remember { SettingsAnchorRegistry() }
    val searchStateHolder = remember { SettingsSearchStateHolder(initialContext = availabilityContext) }
    val searchUiState by searchStateHolder.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(activeGroup) {
        onSubPageActiveChanged(activeGroup != null)
        if (activeGroup != null && searchUiState.activeScrollRequest == null) subScrollState.scrollTo(0)
    }
    LaunchedEffect(availabilityContext) { searchStateHolder.updateAvailabilityContext(availabilityContext) }
    LaunchedEffect(userSession.userId, syncUiState.sessionGeneration) {
        searchStateHolder.onAccountSessionChanged(userSession.userId, syncUiState.sessionGeneration)
    }
    LaunchedEffect(searchUiState.activeScrollRequest) {
        val req = searchUiState.activeScrollRequest ?: return@LaunchedEffect
        val targetGroup = resolveSettingsGroup(req.target)
        if (activeGroup != targetGroup) updateActiveGroup(targetGroup)
    }
    DisposableEffect(searchStateHolder) { onDispose { searchStateHolder.cancelNavigation() } }
    DisposableEffect(homeTabEditorViewModel) { onDispose { homeTabEditorViewModel.forceResetOnDispose() } }

    val searchOverlayTag = remember { Any() }; val guideOverlayTag = remember { Any() }
    val crashOverlayTag = remember { Any() }; val changelogOverlayTag = remember { Any() }
    val hasOtherOverlay = rememberHasOtherActiveOverlay(excludingTag = searchOverlayTag)
    val hasCompetingOverlay = externalOverlayActive || updateUiState.activeRelease != null ||
        isLoginSheetVisible || isGuideVisible || isGuideDismissing || isChangelogVisible ||
        profileUserId != null || activeQualitySheet != null || editorUiState.isVisible || hasOtherOverlay

    LaunchedEffect(externalOverlayActive, updateUiState.activeRelease) {
        if (externalOverlayActive || updateUiState.activeRelease != null) isGuideVisible = false
    }
    val predictiveBackState = rememberSettingsPredictiveBackState()
    SettingsPredictiveBackHandler(
        enabled = activeGroup != null && !hasCompetingOverlay && !searchUiState.isSheetVisible,
        state = predictiveBackState,
        onComplete = { updateActiveGroup(null) },
    )

    val density = LocalDensity.current
    val aboutHeaderInsetPx = WindowInsets.statusBars.getTop(density) + with(density) { ABOUT_HEADER_HEIGHT.toPx() }
    val activeScrollState = if (activeGroup == null) rootScrollState else subScrollState
    SettingsSearchNavigationEffect(
        stateHolder = searchStateHolder, uiState = searchUiState, scrollState = activeScrollState,
        anchorRegistry = anchorRegistry, availabilityContext = availabilityContext,
        hasCompetingOverlay = hasCompetingOverlay,
        topViewportInsetPx = if (activeGroup == SettingsGroupId.ABOUT) aboutHeaderInsetPx else 0f,
    )

    CompositionLocalProvider(
        LocalSettingsAnchorRegistry provides anchorRegistry,
        LocalSettingsHighlightTarget provides searchUiState.highlightedTarget?.target,
    ) {
        SettingsHierarchyContainer(
            activeGroup = activeGroup, predictiveBackState = predictiveBackState, modifier = modifier.fillMaxSize(),
            rootContent = {
                SettingsRootList(
                    scrollState = rootScrollState, contentPadding = contentPadding,
                    anchorRegistry = anchorRegistry, userSession = userSession,
                    hasUpdateAvailable = updateUiState.activeRelease != null,
                    registerSearchContainer = activeGroup == null,
                    onSearchClick = {
                        if (!editorUiState.isVisible && !isGuideVisible && !isGuideDismissing && !hasOtherOverlay) {
                            searchStateHolder.openSheet()
                        }
                    },
                    onLoginClick = { isLoginSheetVisible = true },
                    onLogoutClick = { scope.launch { authRepository.logout() } },
                    onProfileClick = { profileUserId = it },
                    onOpenPlaybackStats = onOpenPlaybackStats,
                    onSelectGroup = updateActiveGroup,
                )
            },
            subPageContent = { group ->
                SettingsSubPageHost(
                    group = group, scrollState = subScrollState, contentPadding = contentPadding,
                    anchorRegistry = anchorRegistry, userSession = userSession,
                    themeSettings = themeSettings, onBack = { updateActiveGroup(null) },
                    onSelectGroup = updateActiveGroup,
                    onThemeModeChanged = onThemeModeChanged, onDarkThemeConfigChanged = onDarkThemeConfigChanged,
                    onDynamicColorChanged = onDynamicColorChanged, onAmoledBlackChanged = onAmoledBlackChanged,
                    onBlurEnabledChanged = onBlurEnabledChanged, onDefaultHomeModeChanged = onDefaultHomeModeChanged,
                    showShortsBottomTab = showShortsBottomTab,
                    onShowShortsBottomTabChanged = { scope.launch { playerPreferencesDataSource.setShowShortsBottomTab(it) } },
                    gestureMode = gestureMode, onGestureModeChanged = onGestureModeChanged,
                    doubleTapSeekSeconds = doubleTapSeekSeconds,
                    onDoubleTapSeekSecondsChanged = { scope.launch { playerPreferencesDataSource.setDoubleTapSeekSeconds(it) } },
                    isAutoplayEnabled = isAutoplayEnabled,
                    onAutoplayEnabledChanged = { scope.launch { playerPreferencesDataSource.setAutoplayEnabled(it) } },
                    isResumePlaybackEnabled = isResumePlaybackEnabled,
                    onResumePlaybackEnabledChanged = { scope.launch { playerPreferencesDataSource.setResumePlaybackEnabled(it) } },
                    isAutoEnterPip = isAutoEnterPip,
                    onAutoEnterPipChanged = { scope.launch { playerPreferencesDataSource.setAutoEnterPip(it) } },
                    isCoexistAudio = isCoexistAudio,
                    onCoexistAudioChanged = { scope.launch { playerPreferencesDataSource.setCoexistAudio(it) } },
                    defaultQualityWifi = defaultQualityWifi, defaultQualityCellular = defaultQualityCellular,
                    onOpenQualitySheet = { activeQualitySheet = it },
                    danmakuSettings = danmakuSettings,
                    onUpdateDanmakuSettings = { scope.launch { playerPreferencesDataSource.setDanmakuSettings(it) } },
                    ngConfig = ngConfig, onUpdateNgConfig = { scope.launch { ngPreferencesDataSource.saveNgConfig(it) } },
                    useNicovideoGay = useNicovideoGay,
                    onUseNicovideoGayChanged = { scope.launch { playerPreferencesDataSource.setUseNicovideoGay(it) } },
                    syncViewModel = syncViewModel, syncUiState = syncUiState,
                    updateState = updateUiState, diagnosticInfo = diagnosticInfo, isDebuggable = isDebuggable,
                    crashDiagnosticsSummary = crashUiState.preferenceSummary,
                    onOpenHomeTabEditor = { if (!searchUiState.isSheetVisible && !hasCompetingOverlay) homeTabEditorViewModel.openEditor() },
                    onSetAutoCheckEnabled = appUpdateController::setAutoCheckEnabled,
                    onSetCheckInterval = appUpdateController::setCheckInterval,
                    onSetInstallMethod = { method -> appUpdateController.setInstallMethod(method, context) },
                    onCheckUpdatesManually = { appUpdateController.checkManually(context) },
                    onOpenChangelog = { isChangelogVisible = true },
                    onShowDebugSample = { appUpdateController.showDebugSampleSheet(context) },
                    onOpenCrashDiagnostics = crashDiagnosticsViewModel::openSheet,
                    onOpenOperationGuide = { if (!searchUiState.isSheetVisible && !hasCompetingOverlay && !isGuideDismissing) isGuideVisible = true },
                    onOpenExternalUrl = { url -> openExternalWebLink(context, uriHandler, url) },
                    onCopyDiagnostics = { text -> HycoShareUtils.copyToClipboard(context, "環境情報", text) },
                )
            },
        )
    }

    SettingsScreenOverlays(
        context = context, uriHandler = uriHandler, gestureMode = gestureMode,
        diagnosticInfo = diagnosticInfo, isDebuggable = isDebuggable,
        authRepository = authRepository, appUpdateRepository = appUpdateRepository,
        homeTabEditorViewModel = homeTabEditorViewModel, crashDiagnosticsViewModel = crashDiagnosticsViewModel,
        crashUiState = crashUiState, searchStateHolder = searchStateHolder, searchUiState = searchUiState,
        searchOverlayTag = searchOverlayTag, guideOverlayTag = guideOverlayTag,
        crashOverlayTag = crashOverlayTag, changelogOverlayTag = changelogOverlayTag,
        isGuideVisible = isGuideVisible, isChangelogVisible = isChangelogVisible,
        isLoginSheetVisible = isLoginSheetVisible, profileUserId = profileUserId,
        activeQualitySheet = activeQualitySheet, defaultQualityWifi = defaultQualityWifi, defaultQualityCellular = defaultQualityCellular,
        onGuideDismissRequest = { isGuideDismissing = true; isGuideVisible = false }, onGuideDismissFinished = { isGuideDismissing = false },
        onDismissChangelog = { isChangelogVisible = false }, onDismissLoginSheet = { isLoginSheetVisible = false },
        onDismissProfile = { profileUserId = null },
        onSelectQuality = { target, quality ->
            scope.launch {
                if (target == QualitySheetTarget.WIFI) playerPreferencesDataSource.setDefaultQualityWifi(quality)
                else playerPreferencesDataSource.setDefaultQualityCellular(quality)
            }
        },
        onDismissQualitySheet = { activeQualitySheet = null }, onPlayVideo = onPlayVideo, onOpenShort = onOpenShort,
    )
}
