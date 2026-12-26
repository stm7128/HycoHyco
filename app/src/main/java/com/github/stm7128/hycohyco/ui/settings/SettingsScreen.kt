package com.github.stm7128.hycohyco.ui.settings

import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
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
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.player.danmaku.DanmakuDisplaySettings
import com.github.stm7128.hycohyco.ui.common.AppUpdateController
import com.github.stm7128.hycohyco.ui.designsystem.components.rememberHasOtherActiveOverlay
import com.github.stm7128.hycohyco.ui.guide.GuideEntryContext
import com.github.stm7128.hycohyco.ui.guide.OperationGuideSheet
import com.github.stm7128.hycohyco.ui.settings.search.LocalSettingsAnchorRegistry
import com.github.stm7128.hycohyco.ui.settings.search.LocalSettingsHighlightTarget
import com.github.stm7128.hycohyco.ui.settings.search.SettingsAnchorRegistry
import com.github.stm7128.hycohyco.ui.settings.search.SettingsAvailabilityContext
import com.github.stm7128.hycohyco.ui.settings.search.SettingsSearchEntryRow
import com.github.stm7128.hycohyco.ui.settings.search.SettingsSearchNavigationEffect
import com.github.stm7128.hycohyco.ui.settings.search.SettingsSearchSheet
import com.github.stm7128.hycohyco.ui.settings.search.SettingsSearchStateHolder
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/**
 * メイン設定画面
 *
 * 14カテゴリの購読・保存用 scope・検索状態ホルダー・アンカー移動先と各オーバーレイを管理する。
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
    externalOverlayActive: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    authRepository: AuthRepository = koinInject(),
    playerPreferencesDataSource: PlayerPreferencesDataSource = koinInject(),
    ngPreferencesDataSource: NgPreferencesDataSource = koinInject(),
    appUpdateController: AppUpdateController = koinInject(),
    syncViewModel: SettingsWatchHistorySyncViewModel = koinViewModel(),
    homeTabEditorViewModel: HomeTabEditorViewModel = koinViewModel(),
) {
    val userSession by authRepository.userSession.collectAsStateWithLifecycle(initialValue = UserSession())
    val syncUiState by syncViewModel.uiState.collectAsStateWithLifecycle()
    val updateUiState by appUpdateController.uiState.collectAsStateWithLifecycle()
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

    var activeQualitySheet by remember { mutableStateOf<QualitySheetTarget?>(null) }
    var isLoginSheetVisible by remember { mutableStateOf(false) }
    var isGuideVisible by remember { mutableStateOf(false) }
    var isGuideDismissing by remember { mutableStateOf(false) }
    var profileUserId by remember { mutableStateOf<Long?>(null) }
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val layoutDirection = LocalLayoutDirection.current

    val isSyncReady = syncUiState.isLoggedIn &&
        userSession.isLoggedIn &&
        syncUiState.isSyncStateLoaded &&
        syncUiState.accountId == userSession.userId
    val availabilityContext = remember(
        themeSettings.themeMode,
        themeSettings.darkThemeConfig,
        userSession.isLoggedIn,
        isSyncReady,
        updateUiState.autoCheckEnabled,
    ) {
        SettingsAvailabilityContext(
            themeMode = themeSettings.themeMode,
            darkThemeConfig = themeSettings.darkThemeConfig,
            sdkInt = Build.VERSION.SDK_INT,
            isLoggedIn = userSession.isLoggedIn,
            isWatchHistorySyncReady = isSyncReady,
            isAutoUpdateCheckEnabled = updateUiState.autoCheckEnabled,
        )
    }

    val anchorRegistry = remember { SettingsAnchorRegistry() }
    val searchStateHolder = remember { SettingsSearchStateHolder(initialContext = availabilityContext) }
    val searchUiState by searchStateHolder.uiState.collectAsStateWithLifecycle()
    val editorUiState by homeTabEditorViewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(availabilityContext) {
        searchStateHolder.updateAvailabilityContext(availabilityContext)
    }
    LaunchedEffect(userSession.userId, syncUiState.sessionGeneration) {
        searchStateHolder.onAccountSessionChanged(
            accountId = userSession.userId,
            sessionGeneration = syncUiState.sessionGeneration,
        )
    }
    DisposableEffect(searchStateHolder) {
        onDispose { searchStateHolder.cancelNavigation() }
    }
    DisposableEffect(homeTabEditorViewModel) {
        onDispose { homeTabEditorViewModel.forceResetOnDispose() }
    }

    val searchOverlayTag = remember { Any() }
    val guideOverlayTag = remember { Any() }
    val hasOtherOverlay = rememberHasOtherActiveOverlay(excludingTag = searchOverlayTag)
    val hasCompetingOverlay = externalOverlayActive || updateUiState.activeRelease != null ||
        isLoginSheetVisible || isGuideVisible || isGuideDismissing ||
        profileUserId != null || activeQualitySheet != null || editorUiState.isVisible || hasOtherOverlay

    LaunchedEffect(externalOverlayActive, updateUiState.activeRelease) {
        if (externalOverlayActive || updateUiState.activeRelease != null) isGuideVisible = false
    }

    SettingsSearchNavigationEffect(
        stateHolder = searchStateHolder,
        uiState = searchUiState,
        scrollState = scrollState,
        anchorRegistry = anchorRegistry,
        availabilityContext = availabilityContext,
        hasCompetingOverlay = hasCompetingOverlay,
    )

    CompositionLocalProvider(
        LocalSettingsAnchorRegistry provides anchorRegistry,
        LocalSettingsHighlightTarget provides searchUiState.highlightedTarget?.target,
    ) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(
                    start = contentPadding.calculateStartPadding(layoutDirection) + 16.dp,
                    end = contentPadding.calculateEndPadding(layoutDirection) + 16.dp,
                    top = contentPadding.calculateTopPadding() + 16.dp,
                    bottom = contentPadding.calculateBottomPadding() + 16.dp,
                ),
        ) {
            SettingsSectionsColumn(
                anchorRegistry = anchorRegistry,
                userSession = userSession,
                themeSettings = themeSettings,
                onThemeModeChanged = onThemeModeChanged,
                onDarkThemeConfigChanged = onDarkThemeConfigChanged,
                onDynamicColorChanged = onDynamicColorChanged,
                onAmoledBlackChanged = onAmoledBlackChanged,
                onBlurEnabledChanged = onBlurEnabledChanged,
                onDefaultHomeModeChanged = onDefaultHomeModeChanged,
                showShortsBottomTab = showShortsBottomTab,
                onShowShortsBottomTabChanged = { scope.launch { playerPreferencesDataSource.setShowShortsBottomTab(it) } },
                gestureMode = gestureMode,
                onGestureModeChanged = onGestureModeChanged,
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
                defaultQualityWifi = defaultQualityWifi,
                defaultQualityCellular = defaultQualityCellular,
                onOpenQualitySheet = { activeQualitySheet = it },
                danmakuSettings = danmakuSettings,
                onUpdateDanmakuSettings = { scope.launch { playerPreferencesDataSource.setDanmakuSettings(it) } },
                ngConfig = ngConfig,
                onUpdateNgConfig = { scope.launch { ngPreferencesDataSource.saveNgConfig(it) } },
                useNicovideoGay = useNicovideoGay,
                onUseNicovideoGayChanged = { scope.launch { playerPreferencesDataSource.setUseNicovideoGay(it) } },
                syncViewModel = syncViewModel,
                syncUiState = syncUiState,
                appUpdateController = appUpdateController,
                onLoginClick = { isLoginSheetVisible = true },
                onLogoutClick = { scope.launch { authRepository.logout() } },
                onProfileClick = { userId -> profileUserId = userId },
                homeTabEditorViewModel = homeTabEditorViewModel,
                onOpenOperationGuide = {
                    if (!searchUiState.isSheetVisible && !hasCompetingOverlay && !isGuideDismissing) {
                        isGuideVisible = true
                    }
                },
                onOpenPlaybackStats = onOpenPlaybackStats,
                canOpenHomeTabEditor = { !searchUiState.isSheetVisible && !hasCompetingOverlay },
                leadingContent = {
                    SettingsSearchEntryRow(
                        onClick = {
                            if (!editorUiState.isVisible && !isGuideVisible && !isGuideDismissing && !hasOtherOverlay) {
                                searchStateHolder.openSheet()
                            }
                        },
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                },
            )
        }
    }

    SettingsSearchSheet(
        uiState = searchUiState,
        onQueryChange = searchStateHolder::updateQuery,
        onClearQuery = searchStateHolder::clearQuery,
        onSelectTarget = searchStateHolder::selectTarget,
        onDismissRequest = searchStateHolder::dismissSheet,
        onDismissFinished = searchStateHolder::onSheetDismissFinished,
        overlayTag = searchOverlayTag,
    )

    OperationGuideSheet(
        visible = isGuideVisible, entryContext = GuideEntryContext.SETTINGS, gestureMode = gestureMode,
        onDismissRequest = { isGuideDismissing = true; isGuideVisible = false },
        onDismissFinished = { isGuideDismissing = false }, overlayTag = guideOverlayTag,
    )

    SettingsAccountOverlays(
        isLoginSheetVisible = isLoginSheetVisible,
        profileUserId = profileUserId,
        authRepository = authRepository,
        onDismissLoginSheet = { isLoginSheetVisible = false },
        onLoginSuccess = { isLoginSheetVisible = false },
        onDismissProfile = { profileUserId = null },
        onPlayVideo = onPlayVideo,
        onOpenShort = onOpenShort,
    )

    SettingsQualitySheetOverlay(
        activeTarget = activeQualitySheet,
        defaultQualityWifi = defaultQualityWifi,
        defaultQualityCellular = defaultQualityCellular,
        onSelectQuality = { target, quality ->
            scope.launch {
                if (target == QualitySheetTarget.WIFI) {
                    playerPreferencesDataSource.setDefaultQualityWifi(quality)
                } else {
                    playerPreferencesDataSource.setDefaultQualityCellular(quality)
                }
            }
        },
        onDismissRequest = { activeQualitySheet = null },
    )
}
