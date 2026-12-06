package com.github.stm7128.hycohyco.ui.main

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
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
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.ui.LocalIsInPipMode
import com.github.stm7128.hycohyco.ui.designsystem.HycoDarkThemeScope
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoBottomBar
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoBottomBarItem
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoOverlayHost
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoScaffold
import com.github.stm7128.hycohyco.ui.home.HomeScreen
import com.github.stm7128.hycohyco.ui.library.LibraryScreen
import com.github.stm7128.hycohyco.ui.player.PlayerDisplayMode
import com.github.stm7128.hycohyco.ui.player.PlayerViewModel
import com.github.stm7128.hycohyco.ui.player.setPlaybackQueue
import com.github.stm7128.hycohyco.ui.search.SearchScreen
import com.github.stm7128.hycohyco.ui.search.SearchViewModel
import com.github.stm7128.hycohyco.ui.settings.SettingsScreen
import com.github.stm7128.hycohyco.ui.shorts.ShortsPagerScreen
import com.github.stm7128.hycohyco.ui.shorts.ShortsViewModel
import org.koin.androidx.compose.koinViewModel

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
    onBlurEnabledChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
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
    val activity = context as? Activity
    val isPortraitVideo = playerUiState.videoDetail?.isPortraitVideo == true

    val toggleFullscreen: () -> Unit = {
        val next = !isFullscreen
        isFullscreen = next
        applyFullscreenSystemState(activity, next, isPortraitVideo)
    }

    LaunchedEffect(isFullscreen, isPortraitVideo) {
        if (isFullscreen) {
            applyFullscreenSystemState(activity, true, isPortraitVideo)
        }
    }
    LaunchedEffect(playerUiState.displayMode) {
        if (playerUiState.displayMode != PlayerDisplayMode.EXPANDED && isFullscreen) {
            isFullscreen = false
            applyFullscreenSystemState(activity, false, false)
        }
    }

    LaunchedEffect(showShortsBottomTab, selectedTab) {
        if (!showShortsBottomTab && selectedTab == MainTab.SHORTS) {
            onSelectTab(MainTab.HOME)
        }
    }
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

    val openShort: (String, List<VideoSummary>) -> Unit = { videoId, queue ->
        playerViewModel.closePlayer()
        shortsViewModel.openShortById(videoId = videoId, context = context, initialQueue = queue)
    }

    val playStandardOrShort: (String, Long?, Boolean) -> Unit = { videoId, posMs, forceOffline ->
        launchPlayStandardOrShort(
            videoId = videoId, posMs = posMs, forceOffline = forceOffline,
            selectedTab = selectedTab, onSelectTab = onSelectTab,
            playerViewModel = playerViewModel, shortsViewModel = shortsViewModel,
            context = context, openShort = openShort
        )
    }

    val openBaseVideoFromShorts: (String) -> Unit = { baseVideoId ->
        shortsViewModel.closeOverlay()
        if (selectedTab == MainTab.SHORTS) {
            shortsViewModel.stopShortsPlayback()
            onSelectTab(MainTab.HOME)
        }
        playerViewModel.playVideo(videoId = baseVideoId, context = context)
    }

    val searchVideoTag: (String) -> Unit = { tag ->
        launchSearchTagFromShell(tag, false, playerViewModel, shortsViewModel, searchViewModel, onSelectTab)
    }
    val searchShortTag: (String) -> Unit = { tag ->
        launchSearchTagFromShell(tag, true, playerViewModel, shortsViewModel, searchViewModel, onSelectTab)
    }

    val visibleTabs = remember(showShortsBottomTab) {
        if (showShortsBottomTab) MainTab.entries else MainTab.entries.filter { it != MainTab.SHORTS }
    }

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
                    if (selectedTab != MainTab.SHORTS) {
                        MainShellTopBar(selectedTab = selectedTab)
                    }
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
                            onPlayVideo = { id -> playStandardOrShort(id, null, false) },
                            onOpenShort = openShort,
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
                            onOpenBaseVideo = openBaseVideoFromShorts,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(bottom = innerPadding.calculateBottomPadding()),
                            hasActiveOverlay = hasActiveOverlay,
                            onSearchShortTag = searchShortTag
                        )

                        MainTab.SEARCH -> SearchScreen(
                            onPlayVideo = { id -> playStandardOrShort(id, null, false) },
                            onOpenShort = openShort,
                            onOpenMylist = onOpenMylist,
                            onOpenSeries = onOpenSeries,
                            contentPadding = innerPadding,
                            viewModel = searchViewModel
                        )

                        MainTab.LIBRARY -> LibraryScreen(
                            isPlayerExpanded = playerUiState.displayMode == PlayerDisplayMode.EXPANDED,
                            hasActiveOverlay = hasActiveOverlay,
                            onPlayVideo = { id -> playStandardOrShort(id, null, false) },
                            onPlayVideoAtPosition = { id, posMs -> playStandardOrShort(id, posMs, false) },
                            onPlayDownloadedVideo = { id -> playStandardOrShort(id, null, true) },
                            onPlayPlaylist = { videoIds, startIndex ->
                                shortsViewModel.closeOverlay()
                                playerViewModel.setPlaybackQueue(videoIds)
                                if (videoIds.isNotEmpty() && startIndex in videoIds.indices) {
                                    playerViewModel.playVideo(videoIds[startIndex], context)
                                }
                            },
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
                            onPlayVideo = { id -> playStandardOrShort(id, null, false) },
                            onOpenShort = openShort,
                            contentPadding = innerPadding
                        )
                    }
                }
            }
        }

        MainShellAuxiliaryOverlays(
            shortsViewModel = shortsViewModel, shortsUiState = shortsUiState,
            isInPip = isInPip, hasActiveOverlay = hasActiveOverlay,
            onOpenBaseVideoFromShorts = openBaseVideoFromShorts, onSearchShortTag = searchShortTag,
            openedUserId = openedUserId, onCloseUserPage = onCloseUserPage,
            onPlayVideoFromUser = { id -> playStandardOrShort(id, null, false) },
            onOpenShortFromUser = openShort,
            openedMylistId = openedMylistId, onCloseMylist = onCloseMylist,
            onPlayVideoFromMylist = { id -> playStandardOrShort(id, null, false) },
            openedSeriesId = openedSeriesId, onCloseSeries = onCloseSeries,
            onPlayVideoFromSeries = { id -> playStandardOrShort(id, null, false) },
        )

        HycoDarkThemeScope(enabled = isFullscreen) {
            MainShellPlayerOverlays(
                playerViewModel = playerViewModel, playerUiState = playerUiState,
                isInPip = isInPip, isFullscreen = isFullscreen, hasActiveOverlay = hasActiveOverlay,
                onToggleFullscreen = toggleFullscreen,
                onPlayVideo = { id -> playStandardOrShort(id, null, false) },
                onOpenShort = openShort,
                onSearchTag = searchVideoTag, onOpenMylist = onOpenMylist,
                onOpenSeries = onOpenSeries, context = context
            )
        }
    }
    }
    }
}
