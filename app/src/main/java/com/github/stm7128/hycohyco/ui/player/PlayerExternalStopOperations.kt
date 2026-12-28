package com.github.stm7128.hycohyco.ui.player

import com.github.stm7128.hycohyco.player.ExternalStopSnapshot
import com.github.stm7128.hycohyco.ui.common.video.VideoTagEditState

/**
 * [PlayerViewModel] の外部 STOP 処理およびプレイヤー終了時の共通状態初期化ヘルパー。
 */
internal fun PlayerViewModel.registerExternalStopHandler() {
    playbackManager.attachExternalStopHandler(this) { snapshot ->
        handleExternalStop(snapshot)
    }
}

internal fun PlayerViewModel.handleExternalStop(snapshot: ExternalStopSnapshot) {
    val currentState = uiState.value
    val hasActiveSession = requestCoordinator.activeVideoId != null ||
        playJob?.isActive == true ||
        qualityChangeJob?.isActive == true ||
        currentState.activeVideoId != null ||
        currentState.videoDetail != null ||
        currentState.displayMode != PlayerDisplayMode.HIDDEN ||
        currentState.playbackQueue.isNotEmpty() ||
        currentState.isLoading
    if (!hasActiveSession) return

    // 停止前に採取した位置スナップショットから READY 到達済み動画の保存対象を同期確定
    val savedProgress = captureExternalStopProgressSnapshot(snapshot)
    resetPlaybackRequestsAndTimers()
    updatePlayerUiState(::buildClosedPlayerUiState)
    if (savedProgress != null) {
        launchSaveProgressSnapshot(scope, "外部停止時の再生位置保存に失敗", savedProgress)
    }
}

private fun PlayerViewModel.captureExternalStopProgressSnapshot(
    snapshot: ExternalStopSnapshot,
): ProgressSnapshot? {
    if (snapshot.wasTransitioning) return null
    val detail = uiState.value.videoDetail ?: return null
    if (requestCoordinator.preparedVideoId != detail.id || !requestCoordinator.hasReachedReadyForCurrentVideo) {
        return null
    }
    return PlayerResumeHelper.captureProgressSnapshot(
        detail = detail,
        playbackState = playbackManager.playbackState.value,
        livePositionMs = snapshot.positionMs,
        liveDurationMs = snapshot.durationMs,
    )
}

internal fun PlayerViewModel.resetPlaybackRequestsAndTimers() {
    requestCoordinator.closePlayback()
    seriesCountdownJob?.cancel(); seriesCountdownJob = null
    cancelPlaybackScopedJobs()
    queueMetadataJob?.cancel(); queueMetadataGeneration++
    sleepTimerManager?.cancelTimer()
    playbackManager.setVolume(1.0f)
}

internal fun buildClosedPlayerUiState(current: PlayerUiState): PlayerUiState =
    current.copy(
        displayMode = PlayerDisplayMode.HIDDEN,
        activeVideoId = null,
        videoDetail = null,
        selectedQualityId = null,
        comments = emptyList(),
        danmakuRenderItems = emptyList(),
        recommendVideos = emptyList(),
        isRecommendLoading = false,
        errorMessage = null,
        isLoading = false,
        isOfflineMode = false,
        isLiked = false,
        likeCount = 0L,
        isLikeSubmitting = false,
        likeThanksMessage = null,
        isOwnerFollowed = false,
        isSelfOwner = false,
        isFollowSubmitting = false,
        isCommentSubmitting = false,
        isCommentInputSheetVisible = false,
        activeCommentDraft = CommentDraft(),
        playlistMessage = null,
        tagEditState = VideoTagEditState(),
        playbackQueue = emptyList(),
        queueOrigin = PlaybackQueueOrigin.NONE,
        queueVideoSummaries = emptyMap(),
        nextVideoCountdownSeconds = null,
        isQueueSheetVisible = false,
        isQueueMetadataLoading = false,
        storyboard = null,
    )
