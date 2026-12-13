package com.github.stm7128.hycohyco.ui.player

import kotlinx.coroutines.launch

/**
 * プレイヤー画面における双方向インタラクション（いいね！・お礼・フォロー）操作
 */
fun PlayerViewModel.toggleLike() {
    val detail = uiState.value.videoDetail ?: return
    val currentLiked = uiState.value.isLiked
    val currentCount = uiState.value.likeCount
    if (uiState.value.isLikeSubmitting) return

    val targetVideoId = detail.id
    val playGen = requestCoordinator.playbackGeneration
    val guard = currentSessionGuard()

    fun isStillCurrent(): Boolean =
        isSessionCurrent(guard) && requestCoordinator.isVideoGenerationCurrent(targetVideoId, playGen)

    likeJob?.cancel()
    likeJob = scope.launch {
        updatePlayerUiState { it.copy(isLikeSubmitting = true) }
        try {
            val repo = interactionRepository
            if (repo == null) {
                if (isStillCurrent()) {
                    updatePlayerUiState { it.copy(isLikeSubmitting = false, userFeedbackMessage = "機能が利用できません") }
                }
                return@launch
            }

            if (currentLiked) {
                repo.unlikeVideo(targetVideoId, expectedSession = guard)
                    .onSuccess {
                        if (!isStillCurrent()) return@launch
                        updatePlayerUiState {
                            it.copy(
                                isLiked = false,
                                likeCount = (currentCount - 1).coerceAtLeast(0L),
                                isLikeSubmitting = false,
                            )
                        }
                    }
                    .onFailure { error ->
                        if (!isStillCurrent()) return@launch
                        updatePlayerUiState { it.copy(isLikeSubmitting = false, userFeedbackMessage = error.localizedMessage) }
                    }
            } else {
                repo.likeVideo(targetVideoId, expectedSession = guard)
                    .onSuccess { result ->
                        if (!isStillCurrent()) return@launch
                        updatePlayerUiState {
                            it.copy(
                                isLiked = true,
                                likeCount = currentCount + 1,
                                isLikeSubmitting = false,
                                likeThanksMessage = result.thanksMessage,
                            )
                        }
                    }
                    .onFailure { error ->
                        if (!isStillCurrent()) return@launch
                        updatePlayerUiState { it.copy(isLikeSubmitting = false, userFeedbackMessage = error.localizedMessage) }
                    }
            }
        } finally {
            if (isStillCurrent() && uiState.value.isLikeSubmitting) {
                updatePlayerUiState { it.copy(isLikeSubmitting = false) }
            }
        }
    }
}

/** お礼メッセージダイアログを閉じる */
fun PlayerViewModel.dismissLikeThanksMessage() {
    updatePlayerUiState { it.copy(likeThanksMessage = null) }
}

/** 投稿者のフォロー / フォロー解除をトグル切り替えする */
fun PlayerViewModel.toggleFollowOwner() {
    val detail = uiState.value.videoDetail ?: return
    val ownerId = detail.ownerId
    if (ownerId <= 0L) return
    val currentFollowed = uiState.value.isOwnerFollowed
    if (uiState.value.isFollowSubmitting) return

    val targetVideoId = detail.id
    val playGen = requestCoordinator.playbackGeneration
    val guard = currentSessionGuard()

    fun isStillCurrent(): Boolean =
        isSessionCurrent(guard) &&
            requestCoordinator.isVideoGenerationCurrent(targetVideoId, playGen) &&
            uiState.value.videoDetail?.ownerId == ownerId

    followJob?.cancel()
    followJob = scope.launch {
        updatePlayerUiState { it.copy(isFollowSubmitting = true) }
        try {
            val repo = interactionRepository
            if (repo == null) {
                if (isStillCurrent()) {
                    updatePlayerUiState { it.copy(isFollowSubmitting = false, userFeedbackMessage = "機能が利用できません") }
                }
                return@launch
            }

            if (currentFollowed) {
                repo.unfollowUser(ownerId, expectedSession = guard)
                    .onSuccess {
                        if (!isStillCurrent()) return@launch
                        updatePlayerUiState { it.copy(isOwnerFollowed = false, isFollowSubmitting = false) }
                    }
                    .onFailure { error ->
                        if (!isStillCurrent()) return@launch
                        updatePlayerUiState { it.copy(isFollowSubmitting = false, userFeedbackMessage = error.localizedMessage) }
                    }
            } else {
                repo.followUser(ownerId, expectedSession = guard)
                    .onSuccess {
                        if (!isStillCurrent()) return@launch
                        updatePlayerUiState { it.copy(isOwnerFollowed = true, isFollowSubmitting = false) }
                    }
                    .onFailure { error ->
                        if (!isStillCurrent()) return@launch
                        updatePlayerUiState { it.copy(isFollowSubmitting = false, userFeedbackMessage = error.localizedMessage) }
                    }
            }
        } finally {
            if (isStillCurrent() && uiState.value.isFollowSubmitting) {
                updatePlayerUiState { it.copy(isFollowSubmitting = false) }
            }
        }
    }
}

/** 投稿者のフォロー状態と自投稿判定を非同期で確認・UIへ同期する */
fun PlayerViewModel.syncOwnerFollowStatus(ownerId: Long) {
    if (ownerId <= 0L) return
    val targetVideoId = activeVideoId ?: uiState.value.videoDetail?.id ?: return
    val playGen = requestCoordinator.playbackGeneration
    val guard = currentSessionGuard()

    fun isStillCurrent(): Boolean =
        isSessionCurrent(guard) &&
            requestCoordinator.isVideoGenerationCurrent(targetVideoId, playGen) &&
            (uiState.value.videoDetail == null || uiState.value.videoDetail?.ownerId == ownerId)

    followSyncJob?.cancel()
    followSyncJob = scope.launch {
        val myUserId = sessionTracker.currentState.session.userId
        val isSelf = guard.isLoggedIn && myUserId > 0L && myUserId == ownerId
        if (!isStillCurrent()) return@launch
        updatePlayerUiState { it.copy(isSelfOwner = isSelf) }
        if (!isSelf) {
            interactionRepository?.isUserFollowed(ownerId, expectedSession = guard)?.onSuccess { isFollowed ->
                if (!isStillCurrent()) return@launch
                updatePlayerUiState { it.copy(isOwnerFollowed = isFollowed) }
            }
        }
    }
}

/** ユーザー詳細シート等でのフォロー変更を視聴画面へ即時反映する */
fun PlayerViewModel.updateOwnerFollowState(ownerId: Long, isFollowed: Boolean) {
    if (uiState.value.videoDetail?.ownerId == ownerId) {
        updatePlayerUiState { it.copy(isOwnerFollowed = isFollowed) }
    }
}
