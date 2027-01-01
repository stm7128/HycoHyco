package com.github.stm7128.hycohyco.ui.shorts

import com.github.stm7128.hycohyco.domain.model.CommentFork
import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.domain.model.CommentNgFilter
import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.DownloadType
import com.github.stm7128.hycohyco.domain.model.feedbackMessage
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import com.github.stm7128.hycohyco.player.danmaku.DanmakuRenderPipeline
import com.github.stm7128.hycohyco.player.danmaku.DanmakuScaleMetrics
import com.github.stm7128.hycohyco.ui.player.CommentDraft
import com.github.stm7128.hycohyco.ui.player.resolveCommentAccountKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * ショート動画におけるいいね！・フォロー・コメント・ニコる・保存操作拡張
 */
private fun ShortsViewModel.isShortInteractionCurrent(
    guard: SessionRequestGuard,
    videoId: String,
    generation: Long,
): Boolean = isSessionCurrent(guard) &&
    activeShortGeneration == generation &&
    uiState.value.activeDetail?.id == videoId

fun ShortsViewModel.toggleLike() {
    val detail = uiState.value.activeDetail ?: return
    val currentLiked = uiState.value.isLiked
    val currentCount = uiState.value.likeCount
    if (uiState.value.isLikeSubmitting) return

    val targetVideoId = detail.id
    val shortGen = activeShortGeneration
    val guard = currentSessionGuard()
    likeJob?.cancel()
    likeJob = scope.launch {
        updateUiState { it.copy(isLikeSubmitting = true) }
        try {
            if (currentLiked) {
                interactionRepository.unlikeVideo(targetVideoId, expectedSession = guard)
                    .onSuccess {
                        if (!isShortInteractionCurrent(guard, targetVideoId, shortGen)) return@launch
                        updateUiState {
                            it.copy(
                                isLiked = false,
                                likeCount = (currentCount - 1).coerceAtLeast(0L),
                                isLikeSubmitting = false,
                            )
                        }
                    }
                    .onFailure { err ->
                        if (!isShortInteractionCurrent(guard, targetVideoId, shortGen)) return@launch
                        updateUiState { it.copy(isLikeSubmitting = false, feedbackMessage = err.localizedMessage) }
                    }
            } else {
                interactionRepository.likeVideo(targetVideoId, expectedSession = guard)
                    .onSuccess { result ->
                        if (!isShortInteractionCurrent(guard, targetVideoId, shortGen)) return@launch
                        updateUiState {
                            it.copy(
                                isLiked = true,
                                likeCount = currentCount + 1,
                                isLikeSubmitting = false,
                                likeThanksMessage = result.thanksMessage,
                            )
                        }
                    }
                    .onFailure { err ->
                        if (!isShortInteractionCurrent(guard, targetVideoId, shortGen)) return@launch
                        updateUiState { it.copy(isLikeSubmitting = false, feedbackMessage = err.localizedMessage) }
                    }
            }
        } finally {
            if (isShortInteractionCurrent(guard, targetVideoId, shortGen) && uiState.value.isLikeSubmitting) {
                updateUiState { it.copy(isLikeSubmitting = false) }
            }
        }
    }
}

fun ShortsViewModel.dismissLikeThanks() {
    updateUiState { it.copy(likeThanksMessage = null) }
}

fun ShortsViewModel.toggleFollowOwner() {
    val detail = uiState.value.activeDetail ?: return
    if (detail.ownerId <= 0L || uiState.value.isFollowSubmitting) return
    val currentFollowed = uiState.value.isOwnerFollowed
    val targetVideoId = detail.id
    val targetOwnerId = detail.ownerId
    val shortGen = activeShortGeneration
    val guard = currentSessionGuard()

    fun isStillCurrent(): Boolean =
        isShortInteractionCurrent(guard, targetVideoId, shortGen) &&
            uiState.value.activeDetail?.ownerId == targetOwnerId

    followJob?.cancel()
    followJob = scope.launch {
        updateUiState { it.copy(isFollowSubmitting = true) }
        try {
            val result = if (currentFollowed) {
                interactionRepository.unfollowUser(targetOwnerId, expectedSession = guard)
            } else {
                interactionRepository.followUser(targetOwnerId, expectedSession = guard)
            }
            if (!isStillCurrent()) return@launch
            result.onSuccess {
                updateUiState { it.copy(isOwnerFollowed = !currentFollowed, isFollowSubmitting = false) }
            }.onFailure { err ->
                updateUiState { it.copy(isFollowSubmitting = false, feedbackMessage = err.localizedMessage) }
            }
        } finally {
            if (isStillCurrent() && uiState.value.isFollowSubmitting) {
                updateUiState { it.copy(isFollowSubmitting = false) }
            }
        }
    }
}

fun ShortsViewModel.updateCommentDraft(draft: CommentDraft) {
    val videoId = uiState.value.activeDetail?.id ?: return
    val guard = currentSessionGuard()
    if (!guard.isLoggedIn) return
    commentDraftStore.saveDraft(resolveCommentAccountKey(guard), videoId, draft)
    updateUiState { it.copy(activeCommentDraft = draft) }
}

fun ShortsViewModel.submitComment(body: String, commands: List<String>) {
    val detail = uiState.value.activeDetail ?: return
    val threadId = detail.defaultThreadId ?: return
    val serverUrl = detail.nvCommentServer ?: "https://public.nvcomment.nicovideo.jp"
    if (body.isBlank() || uiState.value.isCommentSubmitting) return

    val targetVideoId = detail.id
    val shortGen = activeShortGeneration
    val guard = currentSessionGuard()
    if (!guard.isLoggedIn) {
        updateUiState { it.copy(feedbackMessage = "コメントを投稿するにはログインが必要です") }
        return
    }
    val accountKey = resolveCommentAccountKey(guard)
    commentSubmitJob?.cancel()
    commentSubmitJob = scope.launch {
        updateUiState { it.copy(isCommentSubmitting = true) }
        try {
            val vposMs = playbackManager.currentPositionMs
            interactionRepository.postComment(
                targetVideoId, threadId, serverUrl, body, commands, vposMs, expectedSession = guard
            ).onSuccess { posted ->
                if (!isShortInteractionCurrent(guard, targetVideoId, shortGen)) return@launch
                val updatedRaw = (pageCache[targetVideoId]?.rawComments ?: uiState.value.comments) + posted
                val ngConfigSnapshot = latestNgConfig
                val settingsSnapshot = latestDanmakuSettings
                val (filtered, danmaku) = withContext(Dispatchers.Default) {
                    val contentLengthMs = uiState.value.activeDetail?.durationSeconds?.takeIf { it > 0L }?.times(1000L)
                    DanmakuRenderPipeline.filterAndBuildWithComments(updatedRaw.sortedBy { it.vposMs }, ngConfigSnapshot, settingsSnapshot, isPortraitMode = true, contentLengthMs = contentLengthMs)
                }
                if (!isShortInteractionCurrent(guard, targetVideoId, shortGen)) return@launch
                commentDraftStore.clearDraft(accountKey, targetVideoId)
                pageCache[targetVideoId]?.let { pageCache[targetVideoId] = it.copy(rawComments = updatedRaw, danmakuItems = danmaku) }
                danmakuRecomputeJob?.cancel(); danmakuRecomputeJob = null; danmakuLayoutGeneration++
                updateUiState { state ->
                    if (!isShortInteractionCurrent(guard, targetVideoId, shortGen)) return@updateUiState state
                    state.copy(
                        isCommentSubmitting = false,
                        isCommentInputVisible = false,
                        activeCommentDraft = CommentDraft(),
                        comments = filtered,
                        danmakuItems = danmaku,
                        feedbackMessage = "コメントを投稿しました",
                    )
                }
                if (latestNgConfig != ngConfigSnapshot || DanmakuScaleMetrics.layoutKeyChanged(settingsSnapshot, latestDanmakuSettings)) {
                    recomputeActiveDanmakuLayout()
                }
            }.onFailure { err ->
                if (!isShortInteractionCurrent(guard, targetVideoId, shortGen)) return@launch
                updateUiState { it.copy(isCommentSubmitting = false, feedbackMessage = "投稿失敗: ${err.localizedMessage}") }
            }
        } finally {
            if (isShortInteractionCurrent(guard, targetVideoId, shortGen) && uiState.value.isCommentSubmitting) {
                updateUiState { it.copy(isCommentSubmitting = false) }
            }
        }
    }
}

fun ShortsViewModel.toggleNicoru(comment: CommentItem) {
    val detail = uiState.value.activeDetail ?: return
    val threadId = detail.defaultThreadId ?: return
    val serverUrl = detail.nvCommentServer ?: "https://public.nvcomment.nicovideo.jp"
    val latest = uiState.value.comments.find { it.id == comment.id } ?: comment
    if (latest.nicoruId?.startsWith("temp_") == true) return

    val targetVideoId = detail.id
    val shortGen = activeShortGeneration
    val guard = currentSessionGuard()
    val targetId = latest.nicoruId
    val optimistic = uiState.value.comments.map {
        if (it.id == latest.id) {
            it.copy(
                nicoruCount = if (targetId != null) (latest.nicoruCount - 1).coerceAtLeast(0) else latest.nicoruCount + 1,
                nicoruId = if (targetId != null) null else "temp_${latest.id}",
            )
        } else it
    }
    updateUiState { it.copy(comments = optimistic) }

    nicoruJob?.cancel()
    nicoruJob = scope.launch {
        if (targetId != null) {
            interactionRepository.deleteNicoru(targetId, expectedSession = guard).onFailure { err ->
                if (!isShortInteractionCurrent(guard, targetVideoId, shortGen)) return@launch
                updateUiState {
                    if (!isShortInteractionCurrent(guard, targetVideoId, shortGen)) return@updateUiState it
                    it.copy(comments = it.comments.map { c -> if (c.id == latest.id) latest else c }, feedbackMessage = err.localizedMessage)
                }
            }
        } else {
            interactionRepository.postNicoru(
                targetVideoId, threadId, serverUrl, latest.no, latest.body,
                if (latest.fork == CommentFork.OWNER) "owner" else "main",
                expectedSession = guard,
            ).onSuccess { (realId, realCount) ->
                if (!isShortInteractionCurrent(guard, targetVideoId, shortGen)) return@launch
                updateUiState {
                    if (!isShortInteractionCurrent(guard, targetVideoId, shortGen)) return@updateUiState it
                    it.copy(comments = it.comments.map { c -> if (c.id == latest.id) c.copy(nicoruId = realId, nicoruCount = realCount) else c })
                }
            }.onFailure { err ->
                if (!isShortInteractionCurrent(guard, targetVideoId, shortGen)) return@launch
                updateUiState {
                    if (!isShortInteractionCurrent(guard, targetVideoId, shortGen)) return@updateUiState it
                    it.copy(comments = it.comments.map { c -> if (c.id == latest.id) latest else c }, feedbackMessage = err.localizedMessage)
                }
            }
        }
    }
}

fun ShortsViewModel.toggleCommentSheet(visible: Boolean) = updateUiState { it.copy(isCommentSheetVisible = visible) }
fun ShortsViewModel.toggleCommentInput(visible: Boolean) = updateUiState { it.copy(isCommentInputVisible = visible) }
fun ShortsViewModel.toggleShareSheet(visible: Boolean) = updateUiState { it.copy(isShareSheetVisible = visible) }
fun ShortsViewModel.toggleDetailSheet(visible: Boolean) = updateUiState { it.copy(isDetailSheetVisible = visible) }
fun ShortsViewModel.clearFeedbackMessage() = updateUiState { it.copy(feedbackMessage = null) }

/** 視聴中のショート動画をオフライン保存キューに登録する */
fun ShortsViewModel.downloadActiveShort(downloadType: DownloadType = DownloadType.VIDEO_AND_DANMAKU) {
    val detail = uiState.value.activeDetail
    if (detail == null) {
        updateUiState { it.copy(feedbackMessage = "動画情報の読み込み完了後にお試しください") }
        return
    }
    val manager = offlineDownloadManager
    if (manager == null) {
        updateUiState { it.copy(feedbackMessage = "ダウンロード機能が利用できません") }
        return
    }
    val itemThumb = uiState.value.items.firstOrNull { it.contentId == detail.id }?.shortThumbnailUrl
        ?.ifBlank { detail.thumbnailUrl }
        ?: detail.thumbnailUrl
    scope.launch {
        val existing = uiState.value.downloadsByVideoId[detail.id]
            ?: withContext(Dispatchers.IO) { manager.getDownload(detail.id) }
        when (existing?.status) {
            DownloadStatus.COMPLETED -> {
                updateUiState { it.copy(feedbackMessage = "すでにオフライン保存済みです（ライブラリ＞ダウンロード）") }
                return@launch
            }
            DownloadStatus.QUEUED, DownloadStatus.DOWNLOADING -> {
                updateUiState { it.copy(feedbackMessage = "ダウンロード進行中です (${existing.progressPercent}%)") }
                return@launch
            }
            else -> Unit
        }
        val result = manager.enqueueDownload(
            videoId = detail.id,
            title = detail.title,
            durationMs = detail.durationSeconds * 1000L,
            ownerName = detail.ownerName,
            thumbnailUrl = itemThumb,
            downloadType = downloadType,
            allowShort = true,
        )
        val successText = if (downloadType == DownloadType.AUDIO_ONLY_AND_DANMAKU) {
            "音声のオフライン保存を開始しました"
        } else {
            "ショートのオフライン保存を開始しました"
        }
        updateUiState { it.copy(feedbackMessage = result.feedbackMessage(successText)) }
    }
}
