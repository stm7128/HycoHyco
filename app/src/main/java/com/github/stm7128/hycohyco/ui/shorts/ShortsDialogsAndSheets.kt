package com.github.stm7128.hycohyco.ui.shorts

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.ui.common.NotificationPermissionFeature
import com.github.stm7128.hycohyco.ui.common.rememberNotificationPermissionAction
import com.github.stm7128.hycohyco.ui.common.video.VideoTagActions
import org.koin.compose.koinInject
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoAnimatedOverlaySlot
import com.github.stm7128.hycohyco.ui.player.AddToPlaylistSheet
import com.github.stm7128.hycohyco.ui.player.CommentInputSheet
import com.github.stm7128.hycohyco.ui.player.LikeThanksDialog
import com.github.stm7128.hycohyco.ui.player.PlayerShareSheet
import com.github.stm7128.hycohyco.ui.user.UserDetailSheet

/**
 * ショート画面内の各種ボトムシート・ダイアログ群
 */
@Composable
internal fun ShortsDialogsAndSheets(
    uiState: ShortsUiState,
    viewModel: ShortsViewModel,
    context: Context,
    currentPositionMs: Long,
    selectedOwner: Pair<Long, String>?,
    onOpenOwnerProfile: (Long, String) -> Unit,
    onDismissOwner: () -> Unit,
    onOpenBaseVideo: (String) -> Unit,
    onSearchShortTag: (String) -> Unit = {}
) {
    val requestNotificationPermission = rememberNotificationPermissionAction()
    HycoAnimatedOverlaySlot(
        targetState = if (uiState.isDetailSheetVisible) uiState.activeDetail else null
    ) { visible, activeDetail, onDismissFinished ->
        ShortsDetailSheet(
            visible = visible,
            detail = activeDetail,
            isOwnerFollowed = uiState.isOwnerFollowed,
            isFollowSubmitting = uiState.isFollowSubmitting,
            downloadItem = uiState.downloadsByVideoId[activeDetail.id],
            onDismiss = { viewModel.toggleDetailSheet(false) },
            onToggleFollow = viewModel::toggleFollowOwner,
            onOpenOwnerProfile = onOpenOwnerProfile,
            onPlayLinkedVideo = { linkedId ->
                if (linkedId.startsWith("ss", ignoreCase = true)) {
                    viewModel.openShortById(linkedId, context)
                } else {
                    onOpenBaseVideo(linkedId)
                }
            },
            onSeekTo = viewModel::seekTo,
            onDownload = { type ->
                requestNotificationPermission(NotificationPermissionFeature.DOWNLOAD) {
                    viewModel.downloadActiveShort(type)
                }
            },
            tagEditState = uiState.tagEditState,
            tagActions = VideoTagActions(
                onTagClick = onSearchShortTag,
                onAddTag = viewModel::addTag,
                onDeleteTag = viewModel::deleteTag,
                onToggleTagLock = viewModel::toggleTagLock,
                onBatchOperations = viewModel::executeTagBatch,
                onClearEditFeedback = viewModel::clearTagEditFeedback
            ),
            onDismissFinished = onDismissFinished
        )
    }

    ShortsCommentSheet(
        visible = uiState.isCommentSheetVisible,
        comments = uiState.comments,
        onDismiss = { viewModel.toggleCommentSheet(false) },
        onSeekTo = viewModel::seekTo,
        onToggleNicoru = viewModel::toggleNicoru,
        onOpenCommentInput = { viewModel.toggleCommentInput(true) }
    )

    CommentInputSheet(
        visible = uiState.isCommentInputVisible,
        isSubmitting = uiState.isCommentSubmitting,
        sessionKey = uiState.sessionGeneration,
        videoId = uiState.activeDetail?.id.orEmpty(),
        isLoggedIn = uiState.isLoggedIn,
        draft = uiState.activeCommentDraft,
        onDraftChange = viewModel::updateCommentDraft,
        onSubmitComment = { body, cmds -> viewModel.submitComment(body, cmds) },
        onDismissRequest = { viewModel.toggleCommentInput(false) }
    )

    val session = koinInject<AuthRepository>().userSession.collectAsStateWithLifecycle(UserSession())
    AddToPlaylistSheet(
        visible = uiState.isPlaylistSheetVisible,
        videoDetail = uiState.activeDetail,
        isLoggedIn = session.value.isLoggedIn,
        playlists = uiState.localPlaylists,
        userMylists = uiState.userMylists,
        onDismiss = { viewModel.togglePlaylistSheet(false) },
        onAddToWatchLater = viewModel::addToWatchLater,
        onAddToMylist = viewModel::addToMylist,
        onAddToPlaylist = viewModel::addToLocalPlaylist,
        onCreateAndAdd = viewModel::createPlaylistAndAdd
    )

    HycoAnimatedOverlaySlot(
        targetState = if (uiState.isShareSheetVisible) uiState.activeDetail else null
    ) { visible, detailForShare, onDismissFinished ->
        PlayerShareSheet(
            visible = visible,
            detail = detailForShare,
            currentPositionMs = currentPositionMs,
            useNicovideoGay = uiState.useNicovideoGay,
            onDismissRequest = { viewModel.toggleShareSheet(false) },
            onDismissFinished = onDismissFinished
        )
    }

    HycoAnimatedOverlaySlot(
        targetState = uiState.likeThanksMessage?.takeIf { it.isNotBlank() }
    ) { visible, thanks, onDismissFinished ->
        LikeThanksDialog(
            visible = visible,
            thanksMessage = thanks,
            ownerName = uiState.activeDetail?.ownerName ?: "",
            onDismissRequest = viewModel::dismissLikeThanks,
            onDismissFinished = onDismissFinished
        )
    }

    HycoAnimatedOverlaySlot(targetState = selectedOwner) { visible, ownerPair, onDismissFinished ->
        val (uid, uname) = ownerPair
        UserDetailSheet(
            visible = visible,
            userId = uid,
            initialNickname = uname,
            onDismissRequest = onDismissOwner,
            onVideoClick = { clickedId ->
                onDismissOwner()
                if (clickedId.startsWith("ss", ignoreCase = true)) {
                    viewModel.openShortById(clickedId, context)
                } else {
                    onOpenBaseVideo(clickedId)
                }
            },
            onShortClick = { clickedId, queue ->
                onDismissOwner()
                viewModel.openShortById(clickedId, context, queue)
            },
            onDismissFinished = onDismissFinished
        )
    }
}
