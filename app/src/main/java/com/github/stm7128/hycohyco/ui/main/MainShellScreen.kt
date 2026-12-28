package com.github.stm7128.hycohyco.ui.main

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.DarkThemeConfig
import com.github.stm7128.hycohyco.domain.model.HomeMode
import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode
import com.github.stm7128.hycohyco.domain.model.ThemeSettings
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.ui.LocalIsInPipMode
import com.github.stm7128.hycohyco.ui.common.LocalLoginLauncher
import com.github.stm7128.hycohyco.ui.common.ProvideWatchedTagActions
import com.github.stm7128.hycohyco.ui.designsystem.HycoDarkThemeScope
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoBottomBar
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoBottomBarItem
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoOverlayHost
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoScaffold
import com.github.stm7128.hycohyco.ui.home.HomeScreen
import com.github.stm7128.hycohyco.ui.library.LibraryScreen
import com.github.stm7128.hycohyco.ui.player.PlayerDisplayMode
import com.github.stm7128.hycohyco.ui.player.PlayerViewModel
import com.github.stm7128.hycohyco.ui.search.SearchScreen
import com.github.stm7128.hycohyco.ui.search.SearchViewModel
import com.github.stm7128.hycohyco.ui.settings.LoginSheet
import com.github.stm7128.hycohyco.ui.settings.SettingsScreen
import com.github.stm7128.hycohyco.ui.shorts.ShortsPagerScreen
import com.github.stm7128.hycohyco.ui.shorts.ShortsViewModel
import com.github.stm7128.hycohyco.ui.stats.PlaybackStatsStoryOverlay
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject

/**
 * メイン画面骨格コンポーザブル
 *
 * デュアル・デザインシステム対応のトップバー・ボトムナビゲーション（ショートタブON/OFF対応）を管理し、
 * 各タブ画面・通常展開プレイヤー・ミニプレイヤー・ショート連続視聴プレイヤーを統合制御する。
 */
@Composable
fun MainShellScreen(
    selectedTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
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
    showShortsBottomTab: Boolean = true,
    openedUserId: Long? = null,
    onCloseUserPage: () -> Unit = {},
    onOpenUserPage: (Long) -> Unit = {},
    openedMylistId: Long? = null,
    onCloseMylist: () -> Unit = {},
    onOpenMylist: (Long) -> Unit = {},
    openedSeriesId: Long? = null,
    onCloseSeries: () -> Unit = {},
    onOpenSeries: (Long) -> Unit = {},
    playerViewModel: PlayerViewModel = koinViewModel(),
    shortsViewModel: ShortsViewModel = koinViewModel(),
    searchViewModel: SearchViewModel = koinViewModel(),
) {
    val context = LocalContext.current
    val isInPip = LocalIsInPipMode.current
    val playerUiState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val shortsUiState by shortsViewModel.uiState.collectAsStateWithLifecycle()

    var isFullscreen by remember { mutableStateOf(false) }
    var isGlobalLoginSheetVisible by remember { mutableStateOf(false) }
    var isStatsSheetVisible by remember { mutableStateOf(false) }; var isStatsStoryVisible by remember { mutableStateOf(false) }
    var isSettingsSubPageActive by remember { mutableStateOf(false) }
    LaunchedEffect(selectedTab) { if (selectedTab != MainTab.SETTINGS) isSettingsSubPageActive = false }
    LaunchedEffect(isInPip) { if (isInPip) { isStatsStoryVisible = false; isStatsSheetVisible = false } }
    val shellAuthRepository: AuthRepository = koinInject()
    val activity = context as? Activity
    val isPortraitVideo = playerUiState.videoDetail?.isPortraitVideo == true
    val toggleFullscreen: () -> Unit = {
        val next = !isFullscreen; isFullscreen = next; applyFullscreenSystemState(activity, next, isPortraitVideo)
    }
    LaunchedEffect(isFullscreen, isPortraitVideo) { if (isFullscreen) applyFullscreenSystemState(activity, true, isPortraitVideo) }
    LaunchedEffect(playerUiState.displayMode) {
        if (playerUiState.displayMode != PlayerDisplayMode.EXPANDED && isFullscreen) {
            isFullscreen = false; applyFullscreenSystemState(activity, false, false)
        }
    }
    LaunchedEffect(showShortsBottomTab, selectedTab) { if (!showShortsBottomTab && selectedTab == MainTab.SHORTS) onSelectTab(MainTab.HOME) }
    LaunchedEffect(selectedTab, shortsUiState.isActiveOverlay) {
        if (!shortsUiState.isActiveOverlay) {
            if (selectedTab == MainTab.SHORTS) {
                playerViewModel.closePlayer()
                shortsViewModel.ensureTabFeedLoaded(context)
            } else {
                shortsViewModel.stopShortsPlayback()
            }
        }
    }

    val actions = rememberMainShellPlaybackActions(
        context = context,
        playerViewModel = playerViewModel,
        shortsViewModel = shortsViewModel,
        searchViewModel = searchViewModel,
        selectedTab = selectedTab,
        onSelectTab = onSelectTab,
    )

    val visibleTabs = remember(showShortsBottomTab) {
        if (showShortsBottomTab) MainTab.entries else MainTab.entries.filter { it != MainTab.SHORTS }
    }

    CompositionLocalProvider(
        LocalCollectionQueuePlayHandler provides actions.playCollectionItem,
        LocalLoginLauncher provides { isGlobalLoginSheetVisible = true },
    ) {
    ProvideWatchedTagActions {
    HycoOverlayHost(
        isFullscreen = isFullscreen,
        modifier = modifier.fillMaxSize()
    ) { hasActiveOverlay ->
        ProvideVideoItemActionHost(
            isFullscreen = isFullscreen,
            isInPip = isInPip,
            onExitFullscreen = { if (isFullscreen) toggleFullscreen() },
            playerViewModel = playerViewModel,
            playerUiState = playerUiState,
            onStartStandardPlayback = actions.playQueuedInStandardPlayer,
            onOpenUser = onOpenUserPage,
            context = context,
        ) {
        BackHandler(enabled = isFullscreen && !isInPip && !hasActiveOverlay) { toggleFullscreen() }
        BackHandler(enabled = !shortsUiState.isActiveOverlay && selectedTab == MainTab.SHORTS && !isInPip && !hasActiveOverlay) {
            onSelectTab(MainTab.HOME)
        }

        Box(modifier = Modifier.fillMaxSize()) {
        if (!isInPip && !isFullscreen) {
            val isChromeOccluded = isFullscreen ||
                isInPip ||
                playerUiState.displayMode == PlayerDisplayMode.EXPANDED ||
                shortsUiState.isActiveOverlay ||
                selectedTab == MainTab.SHORTS ||
                hasActiveOverlay
            HycoScaffold(
                modifier = Modifier.fillMaxSize(),
                isChromeOccluded = isChromeOccluded,
                topBar = {
                    if (selectedTab != MainTab.SHORTS && !(selectedTab == MainTab.SETTINGS && isSettingsSubPageActive)) MainShellTopBar(selectedTab = selectedTab)
                },
                bottomBar = {
                    HycoBottomBar {
                        visibleTabs.forEach { tab ->
                            HycoBottomBarItem(
                                selected = selectedTab == tab,
                                onClick = { onSelectTab(tab) },
                                icon = tab.icon,
                                label = tab.title,
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Box(modifier = Modifier.fillMaxSize()) {
                    when (selectedTab) {
                        MainTab.HOME -> HomeScreen(
                            onPlayVideo = { id -> actions.playStandardOrShort(id, null, false) },
                            onOpenShort = actions.openShort,
                            onSearchTag = { tag ->
                                onSelectTab(MainTab.SEARCH)
                                searchViewModel.searchTag(tag = tag, isShorts = false)
                            },
                            contentPadding = innerPadding
                        )

                        MainTab.SHORTS -> ShortsPagerScreen(
                            viewModel = shortsViewModel,
                            isOverlayMode = false,
                            onClose = { onSelectTab(MainTab.HOME) },
                            onOpenBaseVideo = actions.playInStandardPlayer,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(bottom = innerPadding.calculateBottomPadding()),
                            hasActiveOverlay = hasActiveOverlay,
                            onSearchShortTag = actions.searchShortTag
                        )

                        MainTab.SEARCH -> SearchScreen(
                            onPlayVideo = { id -> actions.playStandardOrShort(id, null, false) },
                            onOpenShort = actions.openShort,
                            onOpenMylist = onOpenMylist,
                            onOpenSeries = onOpenSeries,
                            contentPadding = innerPadding,
                            viewModel = searchViewModel
                        )

                        MainTab.LIBRARY -> LibraryScreen(
                            isPlayerExpanded = playerUiState.displayMode == PlayerDisplayMode.EXPANDED,
                            hasActiveOverlay = hasActiveOverlay,
                            onPlayVideo = { id -> actions.playStandardOrShort(id, null, false) },
                            onPlayVideoAtPosition = { id, posMs -> actions.playStandardOrShort(id, posMs, false) },
                            onPlayDownloadedVideo = { id -> actions.playStandardOrShort(id, null, true) },
                            onPlayPlaylist = actions.playPlaylistIds,
                            onPlayCollectionItem = actions.playCollectionItem,
                            contentPadding = innerPadding
                        )

                        MainTab.SETTINGS -> SettingsScreen(
                            themeSettings = themeSettings,
                            onThemeModeChanged = onThemeModeChanged,
                            onDarkThemeConfigChanged = onDarkThemeConfigChanged,
                            onDynamicColorChanged = onDynamicColorChanged,
                            onAmoledBlackChanged = onAmoledBlackChanged,
                            onBlurEnabledChanged = onBlurEnabledChanged,
                            onDefaultHomeModeChanged = onDefaultHomeModeChanged,
                            gestureMode = gestureMode,
                            onGestureModeChanged = onGestureModeChanged,
                            onPlayVideo = { id -> actions.playStandardOrShort(id, null, false) },
                            onOpenShort = actions.openShort,
                            onOpenPlaybackStats = { isStatsSheetVisible = true },
                            isTabSelected = selectedTab == MainTab.SETTINGS,
                            onSubPageActiveChanged = { isSettingsSubPageActive = it },
                            externalOverlayActive = playerUiState.displayMode == PlayerDisplayMode.EXPANDED ||
                                shortsUiState.isActiveOverlay || isStatsSheetVisible || isStatsStoryVisible ||
                                isGlobalLoginSheetVisible || openedUserId != null || openedMylistId != null || openedSeriesId != null,
                            contentPadding = innerPadding
                        )
                    }
                }
            }
        }

        MainShellAuxiliaryOverlays(
            shortsViewModel = shortsViewModel, shortsUiState = shortsUiState,
            isInPip = isInPip, hasActiveOverlay = hasActiveOverlay,
            onOpenBaseVideoFromShorts = actions.playInStandardPlayer, onSearchShortTag = actions.searchShortTag,
            openedUserId = openedUserId, onCloseUserPage = onCloseUserPage,
            onPlayVideoFromUser = { id -> actions.playStandardOrShort(id, null, false) },
            onOpenShortFromUser = actions.openShort,
            onPlayCollectionFromUser = actions.playCollectionItem,
            openedMylistId = openedMylistId, onCloseMylist = onCloseMylist,
            onPlayVideoFromMylist = { id -> actions.playStandardOrShort(id, null, false) },
            onPlayCollectionFromMylist = actions.playCollectionItem,
            openedSeriesId = openedSeriesId, onCloseSeries = onCloseSeries,
            onPlayVideoFromSeries = { id -> actions.playStandardOrShort(id, null, false) },
            onPlayCollectionFromSeries = actions.playCollectionItem,
            isStatsSheetVisible = isStatsSheetVisible, isStatsStoryVisible = isStatsStoryVisible,
            onDismissStatsSheet = { isStatsStoryVisible = false; isStatsSheetVisible = false },
            onOpenStatsStory = { isStatsStoryVisible = true },
            onPlayVideoFromStats = { id -> isStatsStoryVisible = false; isStatsSheetVisible = false; actions.playStandardOrShort(id, null, false) },
            onSearchTagFromStats = { tag -> isStatsStoryVisible = false; isStatsSheetVisible = false; actions.searchVideoTag(tag) },
            onOpenUserFromStats = { userId -> isStatsStoryVisible = false; isStatsSheetVisible = false; onOpenUserPage(userId) },
        )

        HycoDarkThemeScope(enabled = isFullscreen) {
            MainShellPlayerOverlays(
                playerViewModel = playerViewModel, playerUiState = playerUiState,
                isInPip = isInPip, isFullscreen = isFullscreen, hasActiveOverlay = hasActiveOverlay,
                onToggleFullscreen = toggleFullscreen,
                onPlayVideo = { id -> actions.playStandardOrShort(id, null, false) },
                onOpenShort = actions.openShort,
                onSearchTag = actions.searchVideoTag, onOpenMylist = onOpenMylist,
                onOpenSeries = onOpenSeries, context = context
            )
        }
        PlaybackStatsStoryOverlay(
            visible = isStatsStoryVisible && !isInPip,
            onDismissRequest = { isStatsStoryVisible = false },
            onReplayVideo = { id -> isStatsStoryVisible = false; isStatsSheetVisible = false; actions.playStandardOrShort(id, null, false) },
        )
        LoginSheet(
            visible = isGlobalLoginSheetVisible,
            authRepository = shellAuthRepository,
            onDismissRequest = { isGlobalLoginSheetVisible = false },
            onLoginSuccess = { isGlobalLoginSheetVisible = false },
        )
    }
    }
    }
    }
    }
}
