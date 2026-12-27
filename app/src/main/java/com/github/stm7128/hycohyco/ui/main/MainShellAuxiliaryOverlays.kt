package com.github.stm7128.hycohyco.ui.main

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.stm7128.hycohyco.data.update.ApkUpdateDownloader
import com.github.stm7128.hycohyco.data.update.IntentApkInstaller
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.ui.common.AppUpdateController
import com.github.stm7128.hycohyco.ui.common.AppUpdatePhase
import com.github.stm7128.hycohyco.ui.common.openExternalWebLink
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAnimatedOverlaySlot
import com.github.stm7128.hycohyco.ui.library.MylistDetailSheet
import com.github.stm7128.hycohyco.ui.series.SeriesDetailSheet
import com.github.stm7128.hycohyco.ui.shorts.ShortsPagerScreen
import com.github.stm7128.hycohyco.ui.shorts.ShortsUiState
import com.github.stm7128.hycohyco.ui.shorts.ShortsViewModel
import com.github.stm7128.hycohyco.ui.stats.PlaybackStatsSheet
import com.github.stm7128.hycohyco.ui.user.UserDetailSheet
import org.koin.compose.koinInject

/**
 * メインシェル画面上の補助オーバーレイ（ショート全画面オーバーレイ & Deep Link ユーザー/マイリスト/シリーズ詳細シート）
 */
@Composable
internal fun MainShellAuxiliaryOverlays(
    shortsViewModel: ShortsViewModel,
    shortsUiState: ShortsUiState,
    isInPip: Boolean,
    hasActiveOverlay: Boolean,
    onOpenBaseVideoFromShorts: (String) -> Unit,
    onSearchShortTag: (String) -> Unit,
    openedUserId: Long?,
    onCloseUserPage: () -> Unit,
    onPlayVideoFromUser: (String) -> Unit,
    onOpenShortFromUser: (String, List<VideoSummary>) -> Unit = { id, _ -> onPlayVideoFromUser(id) },
    onPlayCollectionFromUser: ((VideoSummary, List<VideoSummary>) -> Unit)? = null,
    openedMylistId: Long? = null,
    onCloseMylist: () -> Unit = {},
    onPlayVideoFromMylist: (String) -> Unit = {},
    onPlayCollectionFromMylist: ((VideoSummary, List<VideoSummary>) -> Unit)? = null,
    openedSeriesId: Long? = null,
    onCloseSeries: () -> Unit = {},
    onPlayVideoFromSeries: (String) -> Unit = {},
    onPlayCollectionFromSeries: ((VideoSummary, List<VideoSummary>) -> Unit)? = null,
    isStatsSheetVisible: Boolean = false,
    isStatsStoryVisible: Boolean = false,
    onDismissStatsSheet: () -> Unit = {},
    onOpenStatsStory: (() -> Unit)? = null,
    onPlayVideoFromStats: (String) -> Unit = {},
    onSearchTagFromStats: (String) -> Unit = {},
    onOpenUserFromStats: (Long) -> Unit = {},
    appUpdateController: AppUpdateController = koinInject(),
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val updateState by appUpdateController.uiState.collectAsStateWithLifecycle()
    val unknownSourcesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        appUpdateController.onReturnedFromUnknownSourcesSettings(context)
    }

    LaunchedEffect(Unit) {
        appUpdateController.checkOnLaunchIfNeeded(context)
    }
    LaunchedEffect(updateState.updatePhase) {
        val phase = updateState.updatePhase
        if (phase is AppUpdatePhase.WaitingUnknownAppPermission && phase.autoLaunchSettings) {
            appUpdateController.markUnknownSourcesPromptLaunched()
            unknownSourcesLauncher.launch(IntentApkInstaller.buildUnknownAppSourcesSettingsIntent(context))
        }
    }
    // 自動 PiP 移行時に補助詳細シートを即時クリアして小窓復帰後の再出現を防ぐ
    LaunchedEffect(isInPip) {
        if (isInPip) {
            onCloseUserPage()
            onCloseMylist()
            onCloseSeries()
            onDismissStatsSheet()
        }
    }

    // ショート全画面オーバーレイ (ホームカード / 検索 / DeepLink 起動時)
    AnimatedVisibility(
        visible = shortsUiState.isActiveOverlay && !isInPip,
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
        modifier = Modifier.fillMaxSize()
    ) {
        ShortsPagerScreen(
            viewModel = shortsViewModel,
            isOverlayMode = true,
            onClose = { shortsViewModel.closeOverlay() },
            onOpenBaseVideo = onOpenBaseVideoFromShorts,
            hasActiveOverlay = hasActiveOverlay,
            onSearchShortTag = onSearchShortTag
        )
    }

    // ユーザーページ Deep Link 起動時の投稿者詳細シート
    HycoAnimatedOverlaySlot(
        targetState = if (!isInPip) openedUserId else null
    ) { visible, userId, onDismissFinished ->
        UserDetailSheet(
            visible = visible,
            userId = userId,
            onDismissRequest = onCloseUserPage,
            onVideoClick = { videoId ->
                onCloseUserPage()
                onPlayVideoFromUser(videoId)
            },
            onShortClick = { videoId, queue ->
                onCloseUserPage()
                onOpenShortFromUser(videoId, queue)
            },
            onCollectionVideoClick = onPlayCollectionFromUser,
            onDismissFinished = onDismissFinished
        )
    }

    // マイリスト Deep Link / 共有 / 検索直接展開時のマイリスト詳細シート
    HycoAnimatedOverlaySlot(
        targetState = if (!isInPip) openedMylistId else null
    ) { visible, mylistId, onDismissFinished ->
        MylistDetailSheet(
            visible = visible,
            mylistId = mylistId,
            onDismissRequest = onCloseMylist,
            onVideoClick = { videoId ->
                onCloseMylist()
                onPlayVideoFromMylist(videoId)
            },
            onVideoClickWithQueue = { video, list ->
                onCloseMylist()
                onPlayCollectionFromMylist?.invoke(video, list) ?: onPlayVideoFromMylist(video.contentId)
            },
            onDismissFinished = onDismissFinished
        )
    }

    // シリーズ Deep Link / 共有 / 検索直接展開時のシリーズ詳細シート
    HycoAnimatedOverlaySlot(
        targetState = if (!isInPip) openedSeriesId else null
    ) { visible, seriesId, onDismissFinished ->
        SeriesDetailSheet(
            visible = visible,
            seriesId = seriesId,
            onDismissRequest = onCloseSeries,
            onVideoClick = { videoId ->
                onCloseSeries()
                onPlayVideoFromSeries(videoId)
            },
            onVideoClickWithQueue = { video, list ->
                onCloseSeries()
                onPlayCollectionFromSeries?.invoke(video, list) ?: onPlayVideoFromSeries(video.contentId)
            },
            onDismissFinished = onDismissFinished
        )
    }

    // アプリ内アップデート案内シート (Morphe スタイル)
    HycoAnimatedOverlaySlot(
        targetState = if (!isInPip) updateState.activeRelease else null
    ) { visible, release, onDismissFinished ->
        val hasDirectApk = ApkUpdateDownloader.isAllowedInitialApkUrl(release.downloadUrl)
        AppUpdateSheet(
            visible = visible,
            release = release,
            currentVersion = updateState.currentVersion,
            onDismissRequest = appUpdateController::dismissSheet,
            onSkipVersion = appUpdateController::skipActiveVersion,
            onOpenGitHub = {
                openExternalWebLink(context, uriHandler, release.htmlUrl)
            },
            onDownload = {
                if (hasDirectApk) {
                    appUpdateController.startDownloadAndInstall(context)
                } else {
                    openExternalWebLink(context, uriHandler, release.downloadUrl) {
                        appUpdateController.dismissSheet()
                    }
                }
            },
            onDismissFinished = onDismissFinished,
            hasDirectApk = hasDirectApk,
            installMethod = updateState.installMethod,
            methodAvailabilities = updateState.methodAvailabilities,
            updatePhase = updateState.updatePhase,
            onSelectInstallMethod = { method -> appUpdateController.setInstallMethod(method, context) },
            onCancelDownload = appUpdateController::cancelDownload,
            onFallbackToNativeInstall = { appUpdateController.installCachedWithNative(context) },
            onOpenUnknownAppSourcesSettings = {
                unknownSourcesLauncher.launch(IntentApkInstaller.buildUnknownAppSourcesSettingsIntent(context))
            },
            unappliedReleases = updateState.unappliedReleases,
        )
    }

    // 視聴統計ダッシュボードシート（常駐 visible 契約・ストーリー表示中は背後へ退避）
    PlaybackStatsSheet(
        visible = isStatsSheetVisible && !isStatsStoryVisible && !isInPip,
        onDismissRequest = onDismissStatsSheet,
        onPlayVideo = onPlayVideoFromStats,
        onSearchTag = onSearchTagFromStats,
        onOpenUser = onOpenUserFromStats,
        onOpenStory = onOpenStatsStory,
    )
}
