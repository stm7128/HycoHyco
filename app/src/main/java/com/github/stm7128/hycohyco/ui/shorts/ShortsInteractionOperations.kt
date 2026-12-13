package com.github.stm7128.hycohyco.ui.shorts

import com.github.stm7128.hycohyco.domain.model.CommentFork
import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.domain.model.CommentNgFilter
import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.DownloadType
import com.github.stm7128.hycohyco.player.danmaku.DanmakuLayoutEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * ショート動画におけるいいね！・フォロー・コメント・ニコる・プレイリスト保存操作拡張
 */
fun ShortsViewModel.toggleLike() {
    val detail = uiState.value.activeDetail ?: return
    val currentLiked = uiState.value.isLiked
    val currentCount = uiState.value.likeCount
    if (uiState.value.isLikeSubmitting) return

    val guard = currentSessionGuard()
    likeJob?.cancel()
    likeJob = scope.launch {
        updateUiState { it.copy(isLikeSubmitting = true) }
        if (currentLiked) {
            interactionRepository.unlikeVideo(detail.id, expectedSession = guard)
                .onSuccess {
                    if (!isSessionCurrent(guard)) return@launch
                    updateUiState {
                        it.copy(isLiked = false, likeCount = (currentCount - 1).coerceAtLeast(0L), isLikeSubmitting = false)
                    }
                }
                .onFailure { err ->
                    if (!isSessionCurrent(guard)) return@launch
                    updateUiState { it.copy(isLikeSubmitting = false, feedbackMessage = err.localizedMessage) }
                }
        } else {
            interactionRepository.likeVideo(detail.id, expectedSession = guard)
                .onSuccess { result ->
                    if (!isSessionCurrent(guard)) return@launch
                    updateUiState {
                        it.copy(
                            isLiked = true,
                            likeCount = currentCount + 1,
                            isLikeSubmitting = false,
                            likeThanksMessage = result.thanksMessage
                        )
                    }
                }
                .onFailure { err ->
                    if (!isSessionCurrent(guard)) return@launch
                    updateUiState { it.copy(isLikeSubmitting = false, feedbackMessage = err.localizedMessage) }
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

    val guard = currentSessionGuard()
    followJob?.cancel()
    followJob = scope.launch {
        updateUiState { it.copy(isFollowSubmitting = true) }
        val result = if (currentFollowed) {
            interactionRepository.unfollowUser(detail.ownerId, expectedSession = guard)
        } else {
            interactionRepository.followUser(detail.ownerId, expectedSession = guard)
        }
        if (!isSessionCurrent(guard)) return@launch
        result.onSuccess {
            updateUiState { it.copy(isOwnerFollowed = !currentFollowed, isFollowSubmitting = false) }
        }.onFailure { err ->
            updateUiState { it.copy(isFollowSubmitting = false, feedbackMessage = err.localizedMessage) }
        }
    }
}

fun ShortsViewModel.submitComment(body: String, commands: List<String>) {
    val detail = uiState.value.activeDetail ?: return
    val threadId = detail.defaultThreadId ?: return
    val serverUrl = detail.nvCommentServer ?: "https://public.nvcomment.nicovideo.jp"
    if (body.isBlank() || uiState.value.isCommentSubmitting) return

    val guard = currentSessionGuard()
    commentSubmitJob?.cancel()
    commentSubmitJob = scope.launch {
        updateUiState { it.copy(isCommentSubmitting = true) }
        val vposMs = playbackManager.currentPositionMs
        interactionRepository.postComment(detail.id, threadId, serverUrl, body, commands, vposMs, expectedSession = guard)
            .onSuccess { posted ->
                if (!isSessionCurrent(guard)) return@launch
                val updatedRaw = (pageCache[detail.id]?.rawComments ?: uiState.value.comments) + posted
                pageCache[detail.id]?.let { pageCache[detail.id] = it.copy(rawComments = updatedRaw) }
                val filtered = withContext(Dispatchers.Default) {
                    CommentNgFilter.filter(updatedRaw.sortedBy { it.vposMs }, latestNgConfig)
                }
                val danmaku = withContext(Dispatchers.Default) {
                    DanmakuLayoutEngine.buildRenderItems(filtered, isPortraitMode = true)
                }
                updateUiState {
                    it.copy(
                        isCommentSubmitting = false,
                        isCommentInputVisible = false,
                        comments = filtered,
                        danmakuItems = danmaku,
                        feedbackMessage = "コメントを投稿しました"
                    )
                }
            }
            .onFailure { err ->
                if (!isSessionCurrent(guard)) return@launch
                updateUiState { it.copy(isCommentSubmitting = false, feedbackMessage = "投稿失敗: ${err.localizedMessage}") }
            }
    }
}

fun ShortsViewModel.toggleNicoru(comment: CommentItem) {
    val detail = uiState.value.activeDetail ?: return
    val threadId = detail.defaultThreadId ?: return
    val serverUrl = detail.nvCommentServer ?: "https://public.nvcomment.nicovideo.jp"
    val latest = uiState.value.comments.find { it.id == comment.id } ?: comment
    if (latest.nicoruId?.startsWith("temp_") == true) return

    val guard = currentSessionGuard()
    val targetId = latest.nicoruId
    val optimistic = uiState.value.comments.map {
        if (it.id == latest.id) {
            it.copy(
                nicoruCount = if (targetId != null) (latest.nicoruCount - 1).coerceAtLeast(0) else latest.nicoruCount + 1,
                nicoruId = if (targetId != null) null else "temp_${latest.id}"
            )
        } else it
    }
    updateUiState { it.copy(comments = optimistic) }

    nicoruJob?.cancel()
    nicoruJob = scope.launch {
        if (targetId != null) {
            interactionRepository.deleteNicoru(targetId, expectedSession = guard).onFailure { err ->
                if (!isSessionCurrent(guard)) return@launch
                updateUiState {
                    it.copy(comments = it.comments.map { c -> if (c.id == latest.id) latest else c }, feedbackMessage = err.localizedMessage)
                }
            }
        } else {
            interactionRepository.postNicoru(
                detail.id, threadId, serverUrl, latest.no, latest.body,
                if (latest.fork == CommentFork.OWNER) "owner" else "main",
                expectedSession = guard,
            ).onSuccess { (realId, realCount) ->
                if (!isSessionCurrent(guard)) return@launch
                updateUiState {
                    it.copy(comments = it.comments.map { c -> if (c.id == latest.id) c.copy(nicoruId = realId, nicoruCount = realCount) else c })
                }
            }.onFailure { err ->
                if (!isSessionCurrent(guard)) return@launch
                updateUiState {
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
        val accepted = manager.enqueueDownload(
            videoId = detail.id,
            title = detail.title,
            durationMs = detail.durationSeconds * 1000L,
            ownerName = detail.ownerName,
            thumbnailUrl = itemThumb,
            downloadType = downloadType,
            allowShort = true
        )
        val message = when {
            !accepted -> "保存を予約できませんでした"
            downloadType == DownloadType.AUDIO_ONLY_AND_DANMAKU -> "音声のオフライン保存を開始しました"
            else -> "ショートのオフライン保存を開始しました"
        }
        updateUiState { it.copy(feedbackMessage = message) }
    }
}

fun ShortsViewModel.togglePlaylistSheet(visible: Boolean) {
    updateUiState { it.copy(isPlaylistSheetVisible = visible) }
    val guard = currentSessionGuard()
    if (visible && userMylistsSessionGeneration != guard.generation) {
        playlistLoadJob?.cancel()
        playlistLoadJob = scope.launch {
            cloudLibraryRepository?.getMylists(expectedSession = guard)?.onSuccess { mylists ->
                if (!isSessionCurrent(guard)) return@launch
                userMylistsSessionGeneration = guard.generation
                updateUiState { it.copy(userMylists = mylists) }
            }
        }
    }
}

fun ShortsViewModel.addToWatchLater() {
    val detail = uiState.value.activeDetail ?: return
    val guard = currentSessionGuard()
    scope.launch {
        val result = cloudLibraryRepository?.addWatchLater(detail.id, expectedSession = guard)
        if (!isSessionCurrent(guard)) return@launch
        updateUiState {
            it.copy(feedbackMessage = if (result?.isSuccess == true) "「あとで見る」に追加しました" else "追加に失敗しました")
        }
    }
}

fun ShortsViewModel.addToMylist(mylistId: Long) {
    val detail = uiState.value.activeDetail ?: return
    val guard = currentSessionGuard()
    scope.launch {
        val result = cloudLibraryRepository?.addMylistItem(mylistId, detail.id, expectedSession = guard)
        if (!isSessionCurrent(guard)) return@launch
        updateUiState {
            it.copy(feedbackMessage = if (result?.isSuccess == true) "マイリストに追加しました" else "追加に失敗しました")
        }
    }
}

fun ShortsViewModel.addToLocalPlaylist(playlistId: String) {
    val detail = uiState.value.activeDetail ?: return
    scope.launch {
        libraryRepository.addVideoToPlaylist(
            playlistId = playlistId, videoId = detail.id, title = detail.title,
            thumbnailUrl = detail.thumbnailUrl, durationMs = detail.durationSeconds * 1000L,
            ownerName = detail.ownerName, viewCounter = detail.viewCount.toInt(),
            commentCounter = detail.commentCount.toInt(), likeCounter = detail.likeCount.toInt(),
            mylistCounter = detail.mylistCount.toInt()
        )
        updateUiState { it.copy(feedbackMessage = "プレイリストに追加しました") }
    }
}

fun ShortsViewModel.createPlaylistAndAdd(title: String) {
    val detail = uiState.value.activeDetail ?: return
    if (title.isBlank()) return
    scope.launch {
        val newId = libraryRepository.createPlaylist(title.trim())
        libraryRepository.addVideoToPlaylist(
            playlistId = newId, videoId = detail.id, title = detail.title,
            thumbnailUrl = detail.thumbnailUrl, durationMs = detail.durationSeconds * 1000L,
            ownerName = detail.ownerName, viewCounter = detail.viewCount.toInt(),
            commentCounter = detail.commentCount.toInt(), likeCounter = detail.likeCount.toInt(),
            mylistCounter = detail.mylistCount.toInt()
        )
        updateUiState { it.copy(feedbackMessage = "「${title.trim()}」に保存しました") }
    }
}
