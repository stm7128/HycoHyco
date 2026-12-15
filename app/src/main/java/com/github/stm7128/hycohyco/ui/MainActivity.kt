package com.github.stm7128.hycohyco.ui

import android.Manifest
import android.content.Context
import android.content.res.Configuration
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.github.stm7128.hycohyco.domain.util.NicoParsedIntent
import com.github.stm7128.hycohyco.domain.util.NicoUrlParser
import com.github.stm7128.hycohyco.player.NicoPlaybackManager
import com.github.stm7128.hycohyco.player.model.isActiveOrBuffering
import com.github.stm7128.hycohyco.player.service.HycoPlaybackService
import com.github.stm7128.hycohyco.ui.LocalIsInPipMode
import com.github.stm7128.hycohyco.ui.common.LocalNotificationPermissionRequester
import com.github.stm7128.hycohyco.ui.common.NotificationPermissionFeature
import com.github.stm7128.hycohyco.ui.common.NotificationPermissionGateState
import com.github.stm7128.hycohyco.ui.common.NotificationPermissionRationaleDialog
import com.github.stm7128.hycohyco.ui.common.hasNotificationPermission
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.rememberInitialSplashBackgroundColor
import com.github.stm7128.hycohyco.ui.main.MainShellScreen
import com.github.stm7128.hycohyco.ui.player.LocalPipSourceRectReporter
import com.github.stm7128.hycohyco.ui.player.PipAutoEnterCoordinator
import com.github.stm7128.hycohyco.ui.player.PipHelper
import com.github.stm7128.hycohyco.ui.player.PlayerViewModel
import com.github.stm7128.hycohyco.ui.search.SearchViewModel
import com.github.stm7128.hycohyco.ui.setup.ThemeSetupScreen
import com.github.stm7128.hycohyco.ui.shorts.ShortsViewModel
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel

/**
 * PiP (Picture-in-Picture) モード中かどうかを提供する CompositionLocal
 */
val LocalIsInPipMode = staticCompositionLocalOf { false }

/**
 * HycoHyco メインアクティビティ
 *
 * アプリの画面遷移エントリーポイント。テーマ状態を監視し、
 * 初回起動画面 (`ThemeSetupScreen`) とメイン画面 (`MainShellScreen`) を切り替える。
 * また、Android 8.0+ の PiP (Picture-in-Picture) 自動小窓再生を制御する。
 */
class MainActivity : ComponentActivity() {

    private val playbackManager: NicoPlaybackManager by inject()
    private val autoSyncCoordinator: com.github.stm7128.hycohyco.data.sync.WatchHistoryAutoSyncCoordinator by inject()
    private val mainViewModel: MainViewModel by viewModel()
    private val playerViewModel: PlayerViewModel by viewModel()
    private val shortsViewModel: ShortsViewModel by viewModel()
    private val searchViewModel: SearchViewModel by viewModel()
    private var isInPipMode by mutableStateOf(false)
    private var isPipDismissed = false
    private var wasInPipMode = false
    private val pipAutoEnterCoordinator by lazy(LazyThreadSafetyMode.NONE) {
        PipAutoEnterCoordinator(this, playerViewModel, shortsViewModel, playbackManager)
    }

    private val notificationPermissionGate = NotificationPermissionGateState()
    private var pendingNotificationFeature by mutableStateOf<NotificationPermissionFeature?>(null)
    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ -> }

    private fun requestNotificationPermissionIfNeeded(feature: NotificationPermissionFeature, onProceed: () -> Unit) {
        onProceed()
        if (notificationPermissionGate.tryAcquirePrompt(feature, Build.VERSION.SDK_INT, hasNotificationPermission())) {
            pendingNotificationFeature = feature
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)
        pipAutoEnterCoordinator.attach()
        if (savedInstanceState == null) {
            autoSyncCoordinator.triggerOnAppLaunch()
        }

        setContent {
            val uiState by mainViewModel.uiState.collectAsState()
            val selectedTab by mainViewModel.selectedTab.collectAsState()
            val gestureMode by mainViewModel.gestureMode.collectAsState()
            val showShortsBottomTab by mainViewModel.showShortsBottomTab.collectAsState()
            val openedUserId by mainViewModel.openedUserId.collectAsState()
            val openedMylistId by mainViewModel.openedMylistId.collectAsState()
            val openedSeriesId by mainViewModel.openedSeriesId.collectAsState()

            CompositionLocalProvider(
                LocalIsInPipMode provides isInPipMode,
                LocalPipSourceRectReporter provides pipAutoEnterCoordinator::reportSourceRect,
                LocalNotificationPermissionRequester provides ::requestNotificationPermissionIfNeeded,
            ) {
                when (val state = uiState) {
                    is ThemeUiState.Loading -> {
                        // チラつき防止用の初期ローディング画面
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(rememberInitialSplashBackgroundColor())
                        )
                    }

                    is ThemeUiState.Success -> {
                        // 選択されたテーマ設定をアプリ全体に適用
                        HycoTheme(themeSettings = state.settings) {
                            Crossfade(
                                targetState = state.settings.isFirstLaunchCompleted,
                                label = "FirstLaunchTransition"
                            ) { isCompleted ->
                                if (isCompleted) {
                                    MainShellScreen(
                                        selectedTab = selectedTab,
                                        onSelectTab = mainViewModel::selectTab,
                                        themeSettings = state.settings,
                                        onThemeModeChanged = mainViewModel::setThemeMode,
                                        onDarkThemeConfigChanged = mainViewModel::setDarkThemeConfig,
                                        onDynamicColorChanged = mainViewModel::setDynamicColor,
                                        onAmoledBlackChanged = mainViewModel::setAmoledBlack,
                                        onBlurEnabledChanged = mainViewModel::setBlurEnabled,
                                        onDefaultHomeModeChanged = mainViewModel::setDefaultHomeMode,
                                        gestureMode = gestureMode,
                                        onGestureModeChanged = mainViewModel::setGestureMode,
                                        showShortsBottomTab = showShortsBottomTab,
                                        openedUserId = openedUserId,
                                        onCloseUserPage = mainViewModel::closeUserPage,
                                        onOpenUserPage = mainViewModel::openUserPage,
                                        openedMylistId = openedMylistId,
                                        onCloseMylist = mainViewModel::closeMylist,
                                        onOpenMylist = mainViewModel::openMylist,
                                        openedSeriesId = openedSeriesId,
                                        onCloseSeries = mainViewModel::closeSeries,
                                        onOpenSeries = mainViewModel::openSeries,
                                        playerViewModel = playerViewModel,
                                        shortsViewModel = shortsViewModel,
                                        searchViewModel = searchViewModel,
                                    )
                                } else {
                                    ThemeSetupScreen(
                                        themeSettings = state.settings,
                                        onSelectThemeMode = mainViewModel::setThemeMode,
                                        onConfirm = mainViewModel::completeFirstLaunch
                                    )
                                }
                            }
                            NotificationPermissionRationaleDialog(
                                feature = pendingNotificationFeature,
                                onDismiss = { pendingNotificationFeature = null },
                                onConfirmRequest = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val text = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data?.toString()
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            else -> null
        } ?: return
        when (val parsed = NicoUrlParser.parse(text) ?: return) {
            is NicoParsedIntent.PlayVideo -> {
                shortsViewModel.closeOverlay()
                playerViewModel.playVideo(parsed.videoId, this, initialPositionMs = parsed.startPositionMs.takeIf { it > 0L })
            }
            is NicoParsedIntent.PlayShort -> {
                playerViewModel.closePlayer()
                shortsViewModel.openShortById(parsed.videoId, this)
            }
            is NicoParsedIntent.OpenUser -> mainViewModel.openUserPage(parsed.userId)
            is NicoParsedIntent.OpenMylist -> mainViewModel.openMylist(parsed.mylistId)
            is NicoParsedIntent.OpenSeries -> mainViewModel.openSeries(parsed.seriesId)
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // API 31+ は PipAutoEnterCoordinator の setAutoEnterEnabled(true) に委譲し二重発火を防ぐ
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return
        val isShortsActive = shortsViewModel.uiState.value.isActiveOverlay
        val pState = playerViewModel.uiState.value
        val (isPlayingNow, _) = playbackManager.resolvePipControlState()
        if (PipHelper.shouldAutoEnterPip(
                isShortsActive = isShortsActive,
                isPlaying = isPlayingNow,
                isAutoEnterPip = pState.isAutoEnterPip,
                displayMode = pState.displayMode,
            )
        ) {
            val (w, h) = PipHelper.resolvePipAspectRatio(pState.videoDetail?.isPortraitVideo == true)
            PipHelper.enterPip(this, w, h, playbackManager.playbackState.value.isActiveOrBuffering)
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        val previouslyInPip = isInPipMode
        isInPipMode = isInPictureInPictureMode
        if (isInPictureInPictureMode) {
            wasInPipMode = true
            isPipDismissed = false
        } else {
            // PiP モードから抜けた際、Activity が CREATED (onStop済み) または終了中であれば、
            // フルスクリーン復帰 (STARTED -> RESUMED) ではなくホーム画面上で PiP 小窓が閉じられたと判定
            if (previouslyInPip &&
                (isFinishing || lifecycle.currentState == androidx.lifecycle.Lifecycle.State.CREATED)
            ) {
                handlePipDismissed()
            } else {
                pipAutoEnterCoordinator.invalidateAndSync()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // アプリがフルスクリーンで復帰・再開された場合は PiP 終了フラグをリセット
        wasInPipMode = false
        isPipDismissed = false
    }

    override fun onStop() {
        super.onStop()
        // 画面オフや端末スリープ（ロック画面）による onStop() の場合は PiP 小窓が閉じられたわけではないため、
        // プレイヤーやサービスを強制終了せず、バックグラウンド再生を維持する
        val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val isScreenOn = powerManager?.isInteractive ?: true
        if (!isScreenOn) {
            return
        }

        // ホーム画面上の PiP 小窓は表示中 PAUSED (STARTED) 状態を維持し、
        // ユーザーが 'X' ボタンやスワイプで小窓を閉じた瞬間に onStop() が呼ばれる（isFinishing は false のまま）
        if ((isInPipMode || wasInPipMode) && !isPipDismissed) {
            handlePipDismissed()
        }
    }

    override fun onDestroy() {
        if ((isInPipMode || wasInPipMode) && !isPipDismissed) {
            handlePipDismissed()
        }
        super.onDestroy()
    }

    /**
     * ユーザーが PiP 小窓の 'X' ボタン押下やドラッグで明示的に小窓を閉じた場合の終了処理
     */
    private fun handlePipDismissed() {
        if (isPipDismissed) return
        isPipDismissed = true
        wasInPipMode = false
        playerViewModel.closePlayer()
        try {
            stopService(Intent(this, HycoPlaybackService::class.java))
        } catch (_: Exception) {}
    }
}
