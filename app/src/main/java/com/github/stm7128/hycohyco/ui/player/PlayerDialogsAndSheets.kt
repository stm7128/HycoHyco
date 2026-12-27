package com.github.stm7128.hycohyco.ui.player

import androidx.compose.runtime.Composable
import com.github.stm7128.hycohyco.domain.model.DownloadType
import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAnimatedOverlaySlot
import com.github.stm7128.hycohyco.ui.user.UserDetailSheet

/**
 * プレイヤー画面上に重なる各種ボトムシートおよびダイアログ群
 */
@Composable
fun PlayerDialogsAndSheets(
    uiState: PlayerUiState,
    selectedOwnerInfo: Pair<Long, String>?,
    onDismissOwnerSheet: () -> Unit,
    onOwnerFollowChanged: (Long, Boolean) -> Unit = { _, _ -> },
    onCloseSettings: () -> Unit,
    onSpeedSelected: (Float) -> Unit,
    onRepeatToggle: (Boolean) -> Unit,
    onQualitySelected: (String) -> Unit,
    onGestureModeSelected: (PlayerGestureMode) -> Unit,
    onDownloadVideo: (DownloadType) -> Unit,
    onCloseAddToPlaylist: () -> Unit,
    onAddToPlaylist: (String) -> Unit,
    onCreateAndAddToPlaylist: (String) -> Unit,
    onPlayVideo: (String) -> Unit,
    onOpenShort: (String, List<VideoSummary>) -> Unit = { id, _ -> onPlayVideo(id) },
    onDismissLikeThanks: () -> Unit = {},
    onCloseCommentInput: () -> Unit = {},
    onCommentDraftChange: (CommentDraft) -> Unit = {},
    onSubmitComment: (String, List<String>) -> Unit = { _, _ -> },
    onAutoplayToggle: (Boolean) -> Unit = {},
    onResumePlaybackToggle: (Boolean) -> Unit = {},
    onDoubleTapSeekSecondsChange: (Int) -> Unit = {},
    onAddToWatchLater: () -> Unit = {},
    onAddToMylist: (Long) -> Unit = {},
    onClearPlaylistMessage: () -> Unit = {},
    onUseNicovideoGayChange: (Boolean) -> Unit = {},
    onTimerModeSelected: (com.github.stm7128.hycohyco.player.SleepTimerMode) -> Unit = {},
    onCustomTimerMinutesSelected: (Int) -> Unit = {},
    onExtendTimer: () -> Unit = {},
    onCoexistAudioChange: (Boolean) -> Unit = {},
    onAutoEnterPipChange: (Boolean) -> Unit = {},
    contentTreeSheetTarget: ContentTreeSheetTarget? = null,
    onDismissContentTreeSheet: () -> Unit = {},
    onOpenExternalUrl: (String) -> Unit = {},
    queueActions: PlayerQueueActions = PlayerQueueActions(),
) {
    // 1. 再生・画質・速度設定シート
    PlayerSettingsSheet(
        visible = uiState.isSettingsSheetVisible,
        onDismissRequest = onCloseSettings,
        currentSpeed = uiState.playbackSpeed,
        onSpeedSelected = onSpeedSelected,
        isRepeatEnabled = uiState.isRepeatOne,
        onRepeatToggle = onRepeatToggle,
        availableQualities = uiState.videoDetail?.availableQualities.orEmpty(),
        selectedQualityId = uiState.selectedQualityId,
        onQualitySelected = onQualitySelected,
        gestureMode = uiState.gestureMode,
        onGestureModeSelected = onGestureModeSelected,
        onDownloadSelected = onDownloadVideo,
        canDownload = uiState.videoDetail?.isShort == false,
        isAutoplayEnabled = uiState.isAutoplayEnabled,
        onAutoplayToggle = onAutoplayToggle,
        isResumePlaybackEnabled = uiState.isResumePlaybackEnabled,
        onResumePlaybackToggle = onResumePlaybackToggle,
        doubleTapSeekSeconds = uiState.doubleTapSeekSeconds,
        onDoubleTapSeekSecondsChange = onDoubleTapSeekSecondsChange,
        useNicovideoGay = uiState.useNicovideoGay,
        onUseNicovideoGayChange = onUseNicovideoGayChange,
        currentTimerMode = uiState.sleepTimerMode,
        remainingTimerSeconds = uiState.sleepTimerRemainingSeconds,
        onTimerModeSelected = onTimerModeSelected,
        customTimerMinutes = uiState.sleepTimerCustomMinutes,
        onCustomTimerMinutesSelected = onCustomTimerMinutesSelected,
        onExtendTimer = onExtendTimer,
        isCoexistAudio = uiState.isCoexistAudio,
        onCoexistAudioChange = onCoexistAudioChange,
        isAutoEnterPip = uiState.isAutoEnterPip,
        onAutoEnterPipChange = onAutoEnterPipChange,
    )

    // 2. プレイリスト追加シート
    HycoAnimatedOverlaySlot(
        targetState = if (uiState.isAddToPlaylistSheetVisible) uiState.videoDetail else null
    ) { visible, detail, onDismissFinished ->
        AddToPlaylistSheet(
            visible = visible,
            videoDetail = detail,
            isLoggedIn = uiState.isLoggedIn,
            playlists = uiState.availablePlaylists,
            userMylists = uiState.userMylists,
            playlistMessage = uiState.playlistMessage,
            onDismiss = onCloseAddToPlaylist,
            onAddToWatchLater = onAddToWatchLater,
            onAddToMylist = onAddToMylist,
            onAddToPlaylist = onAddToPlaylist,
            onCreateAndAdd = onCreateAndAddToPlaylist,
            onClearMessage = onClearPlaylistMessage,
            onDismissFinished = onDismissFinished,
        )
    }

    // 3. 投稿者プロフィール・ユーザー詳細シート
    HycoAnimatedOverlaySlot(targetState = selectedOwnerInfo) { visible, ownerInfo, onDismissFinished ->
        val (ownerId, ownerName) = ownerInfo
        UserDetailSheet(
            visible = visible,
            userId = ownerId,
            initialNickname = ownerName,
            onDismissRequest = onDismissOwnerSheet,
            onVideoClick = { videoId ->
                onDismissOwnerSheet()
                onPlayVideo(videoId)
            },
            onShortClick = { videoId, queue ->
                onDismissOwnerSheet()
                onOpenShort(videoId, queue)
            },
            onFollowChanged = onOwnerFollowChanged,
            onDismissFinished = onDismissFinished
        )
    }

    // 4. いいね！お礼メッセージダイアログ
    HycoAnimatedOverlaySlot(targetState = uiState.likeThanksMessage) { visible, thanksMsg, onDismissFinished ->
        LikeThanksDialog(
            visible = visible,
            thanksMessage = thanksMsg,
            ownerName = uiState.videoDetail?.ownerName.orEmpty(),
            onDismissRequest = onDismissLikeThanks,
            onDismissFinished = onDismissFinished
        )
    }

    // 5. コメント投稿ボトムシート
    CommentInputSheet(
        visible = uiState.isCommentInputSheetVisible,
        onDismissRequest = onCloseCommentInput,
        onSubmitComment = onSubmitComment,
        isSubmitting = uiState.isCommentSubmitting,
        sessionKey = uiState.sessionGeneration,
        videoId = uiState.videoDetail?.id.orEmpty(),
        isLoggedIn = uiState.isLoggedIn,
        draft = uiState.activeCommentDraft,
        onDraftChange = onCommentDraftChange,
    )

    // 6. コンテンツツリー（親作品・子作品）全一覧シート
    HycoAnimatedOverlaySlot(targetState = contentTreeSheetTarget) { visible, target, onDismissFinished ->
        ContentTreeSheet(
            visible = visible,
            target = target,
            onDismissRequest = onDismissContentTreeSheet,
            onPlayVideo = onPlayVideo,
            onOpenUrl = onOpenExternalUrl,
            onDismissFinished = onDismissFinished
        )
    }

    // 7. 再生キュー一覧・編集シート
    PlaybackQueueSheet(
        uiState = uiState,
        queueActions = queueActions,
    )
}
