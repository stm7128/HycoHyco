package com.github.stm7128.hycohyco.ui.main

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.ui.common.HycoShareUtils
import com.github.stm7128.hycohyco.ui.common.HycoUrlShareSheet
import com.github.stm7128.hycohyco.ui.common.NotificationPermissionFeature
import com.github.stm7128.hycohyco.ui.common.rememberNotificationPermissionAction
import com.github.stm7128.hycohyco.ui.common.video.LocalVideoItemActionDispatcher
import com.github.stm7128.hycohyco.ui.common.video.VideoItemActionDispatcher
import com.github.stm7128.hycohyco.ui.common.video.VideoItemActionRequest
import com.github.stm7128.hycohyco.ui.common.video.VideoItemActionSheet
import com.github.stm7128.hycohyco.ui.common.video.VideoItemStandardAction
import com.github.stm7128.hycohyco.ui.designsystem.HycoDarkThemeScope
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAnimatedOverlaySlot
import com.github.stm7128.hycohyco.ui.player.AddToPlaylistSheet
import com.github.stm7128.hycohyco.ui.player.PlayerDisplayMode
import com.github.stm7128.hycohyco.ui.player.PlayerUiState
import com.github.stm7128.hycohyco.ui.player.PlayerViewModel
import com.github.stm7128.hycohyco.ui.player.addVideoSummaryToPlaylist
import com.github.stm7128.hycohyco.ui.player.addVideoToMylist
import com.github.stm7128.hycohyco.ui.player.addVideoToWatchLater
import com.github.stm7128.hycohyco.ui.player.clearPlaylistMessage
import com.github.stm7128.hycohyco.ui.player.createPlaylistAndAddVideoSummary
import com.github.stm7128.hycohyco.domain.model.feedbackMessage
import com.github.stm7128.hycohyco.ui.player.enqueueOfflineDownload
import com.github.stm7128.hycohyco.ui.player.QueueActionResult
import com.github.stm7128.hycohyco.ui.player.queueVideo
import com.github.stm7128.hycohyco.ui.player.loadUserMylists
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/**
 * 画面全体の動画カードメニュー要求を受け取る [LocalVideoItemActionDispatcher] を提供し、
 * 共通アクションシート・プレイリスト追加シート・共有シートを単一ルートで描画するホスト。
 */
@Composable
internal fun ProvideVideoItemActionHost(
    isFullscreen: Boolean,
    isInPip: Boolean,
    onExitFullscreen: () -> Unit,
    playerViewModel: PlayerViewModel,
    playerUiState: PlayerUiState,
    onStartStandardPlayback: (String) -> Unit,
    onOpenUser: (Long) -> Unit,
    context: Context,
    authRepository: AuthRepository = koinInject(),
    accountSessionTracker: AccountSessionTracker = koinInject(),
    content: @Composable () -> Unit,
) {
    var activeRequest by remember { mutableStateOf<VideoItemActionRequest?>(null) }
    val dispatcher = remember {
        VideoItemActionDispatcher { request -> activeRequest = request }
    }

    CompositionLocalProvider(LocalVideoItemActionDispatcher provides dispatcher) {
        content()
        MainShellVideoActionHost(
            activeRequest = activeRequest,
            onDismissRequest = { activeRequest = null },
            isFullscreen = isFullscreen,
            isInPip = isInPip,
            onExitFullscreen = onExitFullscreen,
            playerViewModel = playerViewModel,
            playerUiState = playerUiState,
            onStartStandardPlayback = onStartStandardPlayback,
            onOpenUser = onOpenUser,
            context = context,
            authRepository = authRepository,
            accountSessionTracker = accountSessionTracker,
        )
    }
}

/**
 * 画面全体の動画カードメニュー要求を単一ルートで受け取り、共通アクションシートと連携シートを管理するホスト。
 */
@Composable
internal fun MainShellVideoActionHost(
    activeRequest: VideoItemActionRequest?,
    onDismissRequest: () -> Unit,
    isFullscreen: Boolean,
    isInPip: Boolean,
    onExitFullscreen: () -> Unit,
    playerViewModel: PlayerViewModel,
    playerUiState: PlayerUiState,
    onStartStandardPlayback: (String) -> Unit,
    onOpenUser: (Long) -> Unit,
    context: Context,
    authRepository: AuthRepository = koinInject(),
    accountSessionTracker: AccountSessionTracker = koinInject(),
) {
    val sessionState by accountSessionTracker.state.collectAsStateWithLifecycle()
    val authSession by authRepository.userSession.collectAsStateWithLifecycle(initialValue = UserSession())
    val session = if (sessionState.generation > 0L || sessionState.session.isLoggedIn) sessionState.session else authSession
    val scope = rememberCoroutineScope()
    val requestNotificationPermission = rememberNotificationPermissionAction()
    var playlistTargetVideo by remember { mutableStateOf<VideoSummary?>(null) }
    var shareTargetVideo by remember { mutableStateOf<VideoSummary?>(null) }

    val sessionKey = listOf(
        sessionState.generation,
        session.userId,
        session.isLoggedIn,
        authSession.userId,
        authSession.isLoggedIn,
        authSession.userSessionCookie,
    )
    var lastSessionKey by remember { mutableStateOf(sessionKey) }
    LaunchedEffect(sessionKey) {
        if (lastSessionKey != sessionKey) {
            lastSessionKey = sessionKey
            onDismissRequest()
            playlistTargetVideo = null
            shareTargetVideo = null
        }
    }

    LaunchedEffect(isInPip) {
        if (isInPip) {
            onDismissRequest()
            playlistTargetVideo = null
            shareTargetVideo = null
        }
    }

    val handleStandardAction: (VideoItemStandardAction, VideoSummary) -> Unit = { action, video ->
        onDismissRequest()
        when (action) {
            VideoItemStandardAction.PLAY_NEXT, VideoItemStandardAction.ADD_TO_QUEUE -> {
                val playNext = action == VideoItemStandardAction.PLAY_NEXT
                val message = when (playerViewModel.queueVideo(video.contentId, playNext)) {
                    QueueActionResult.ADDED -> if (playNext) "次に再生する動画に設定しました" else "再生キューに追加しました"
                    QueueActionResult.START_NOW -> {
                        onStartStandardPlayback(video.contentId)
                        "動画を読み込んでいます"
                    }
                    QueueActionResult.UNCHANGED -> "すでに再生中かキューに登録済みです"
                    QueueActionResult.INVALID -> "この動画は再生キューに追加できません"
                }
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
            VideoItemStandardAction.ADD_TO_WATCH_LATER -> {
                playerViewModel.addVideoToWatchLater(video.contentId) { msg ->
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            }
            VideoItemStandardAction.ADD_TO_PLAYLIST -> {
                playerViewModel.clearPlaylistMessage()
                if (session.isLoggedIn) playerViewModel.loadUserMylists()
                playlistTargetVideo = video
            }
            VideoItemStandardAction.DOWNLOAD_OFFLINE -> {
                requestNotificationPermission(NotificationPermissionFeature.DOWNLOAD) {
                    scope.launch {
                        val result = playerViewModel.enqueueOfflineDownload(video)
                        Toast.makeText(context, result.feedbackMessage("オフライン保存を開始しました"), Toast.LENGTH_SHORT).show()
                    }
                }
            }
            VideoItemStandardAction.OPEN_OWNER -> {
                video.ownerId.toLongOrNull()?.takeIf { it > 0L }?.let { ownerId ->
                    if (isFullscreen) onExitFullscreen()
                    if (playerUiState.displayMode == PlayerDisplayMode.EXPANDED) {
                        playerViewModel.minimizePlayer()
                    }
                    onOpenUser(ownerId)
                }
            }
            VideoItemStandardAction.SHARE_VIDEO -> {
                shareTargetVideo = video
            }
        }
    }

    HycoDarkThemeScope(enabled = isFullscreen) {
        HycoAnimatedOverlaySlot(
            targetState = if (!isInPip) activeRequest else null
        ) { visible, request, onDismissFinished ->
            VideoItemActionSheet(
                visible = visible,
                request = request,
                isLoggedIn = session.isLoggedIn,
                onDismissRequest = onDismissRequest,
                onDismissFinished = onDismissFinished,
                onStandardAction = handleStandardAction,
                onContextAction = { ctx ->
                    onDismissRequest()
                    ctx.onClick()
                },
            )
        }

        HycoAnimatedOverlaySlot(
            targetState = if (!isInPip) playlistTargetVideo else null
        ) { visible, targetVideo, onDismissFinished ->
            AddToPlaylistSheet(
                visible = visible,
                videoDetail = null,
                hasTargetVideo = true,
                isLoggedIn = session.isLoggedIn,
                playlists = playerUiState.availablePlaylists,
                userMylists = playerUiState.userMylists,
                playlistMessage = playerUiState.playlistMessage,
                onDismiss = {
                    playerViewModel.clearPlaylistMessage()
                    playlistTargetVideo = null
                },
                onDismissFinished = onDismissFinished,
                onAddToWatchLater = { playerViewModel.addVideoToWatchLater(targetVideo.contentId) },
                onAddToMylist = { mylistId -> playerViewModel.addVideoToMylist(mylistId, targetVideo.contentId) },
                onAddToPlaylist = { playlistId -> playerViewModel.addVideoSummaryToPlaylist(playlistId, targetVideo) },
                onCreateAndAdd = { title -> playerViewModel.createPlaylistAndAddVideoSummary(title, targetVideo) },
                onClearMessage = { playerViewModel.clearPlaylistMessage() },
            )
        }

        HycoAnimatedOverlaySlot(
            targetState = if (!isInPip) shareTargetVideo else null
        ) { visible, targetVideo, onDismissFinished ->
            HycoUrlShareSheet(
                visible = visible,
                headerTitle = "動画を共有",
                title = targetVideo.title,
                url = HycoShareUtils.videoUrl(targetVideo.contentId),
                rawId = targetVideo.contentId,
                idLabel = "動画ID",
                onDismissRequest = { shareTargetVideo = null },
                onDismissFinished = onDismissFinished,
            )
        }
    }
}
