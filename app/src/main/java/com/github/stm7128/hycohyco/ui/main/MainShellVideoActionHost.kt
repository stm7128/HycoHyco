package com.github.stm7128.hycohyco.ui.main

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.ui.common.HycoShareUtils
import com.github.stm7128.hycohyco.ui.common.HycoUrlShareSheet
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
import com.github.stm7128.hycohyco.ui.player.enqueueOfflineDownload
import com.github.stm7128.hycohyco.ui.player.enqueueToPlaybackQueue
import com.github.stm7128.hycohyco.ui.player.insertPlayNext
import com.github.stm7128.hycohyco.ui.player.loadUserMylists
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
    onOpenUser: (Long) -> Unit,
    context: Context,
    authRepository: AuthRepository = koinInject(),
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
            onOpenUser = onOpenUser,
            context = context,
            authRepository = authRepository,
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
    onOpenUser: (Long) -> Unit,
    context: Context,
    authRepository: AuthRepository = koinInject(),
) {
    val session by authRepository.userSession.collectAsStateWithLifecycle(initialValue = UserSession())
    var playlistTargetVideo by remember { mutableStateOf<VideoSummary?>(null) }
    var shareTargetVideo by remember { mutableStateOf<VideoSummary?>(null) }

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
            VideoItemStandardAction.PLAY_NEXT -> {
                val queued = playerViewModel.insertPlayNext(video.contentId, context)
                val msg = if (queued) "「${video.title}」を次に再生します" else "再生を開始しました"
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
            VideoItemStandardAction.ADD_TO_QUEUE -> {
                val queued = playerViewModel.enqueueToPlaybackQueue(video.contentId, context)
                val msg = if (queued) "再生キューに追加しました" else "再生を開始しました"
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
            VideoItemStandardAction.ADD_TO_WATCH_LATER -> {
                playerViewModel.addVideoToWatchLater(video.contentId) { msg ->
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            }
            VideoItemStandardAction.ADD_TO_PLAYLIST -> {
                playerViewModel.clearPlaylistMessage()
                playerViewModel.loadUserMylists()
                playlistTargetVideo = video
            }
            VideoItemStandardAction.DOWNLOAD_OFFLINE -> {
                val started = playerViewModel.enqueueOfflineDownload(video)
                val msg = if (started) "オフライン保存を開始しました" else "オフライン保存を開始できませんでした"
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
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
