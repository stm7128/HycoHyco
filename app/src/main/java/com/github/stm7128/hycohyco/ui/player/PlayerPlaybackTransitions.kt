package com.github.stm7128.hycohyco.ui.player

import com.github.stm7128.hycohyco.domain.model.VideoDetail
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.player.SleepTimerMode
import com.github.stm7128.hycohyco.player.model.PlaybackState
import com.github.stm7128.hycohyco.ui.common.video.VideoTagEditState
import com.github.stm7128.hycohyco.util.safeLogW
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** 動画再生開始時の既存キュー保持ポリシー。 */
enum class PlaybackStartQueueMode {
    /** 既存キューを由来問わずすべて解除する。 */
    CLEAR_ALL,
    /** 一覧自動生成キュー・プレイリストキューのみ解除し、手動キューは保持する。 */
    CLEAR_AUTO_AND_PLAYLIST,
    /** 現在のキューを維持する（キュー内移動・再試行等）。 */
    KEEP_EXISTING,
}

/** 再生開始時に適用するキュー状態の計算結果。 */
internal data class QueueStartMutation(
    val playbackQueue: List<String>,
    val queueOrigin: PlaybackQueueOrigin,
    val queueVideoSummaries: Map<String, VideoSummary>,
    val clearedExistingQueue: Boolean,
)

/** 動画終了時に選択すべき次動作。 */
internal enum class PlaybackEndAction {
    STOP_BY_SLEEP_TIMER,
    REPEAT_CURRENT,
    PLAY_NEXT_IN_QUEUE,
    START_SERIES_COUNTDOWN,
    STOP_AT_END,
}

/** 再生開始要求種別に応じてキュー状態を純粋計算する。 */
internal fun resolveQueueOnPlaybackStart(
    currentQueue: List<String>,
    currentOrigin: PlaybackQueueOrigin,
    currentSummaries: Map<String, VideoSummary>,
    queueMode: PlaybackStartQueueMode,
    videoDetail: VideoDetail? = null,
    recommendVideos: List<VideoSummary> = emptyList(),
): QueueStartMutation {
    val shouldClear = when (queueMode) {
        PlaybackStartQueueMode.CLEAR_ALL -> currentQueue.isNotEmpty() || currentOrigin != PlaybackQueueOrigin.NONE
        PlaybackStartQueueMode.CLEAR_AUTO_AND_PLAYLIST ->
            currentOrigin == PlaybackQueueOrigin.COLLECTION_AUTO || currentOrigin == PlaybackQueueOrigin.PLAYLIST
        PlaybackStartQueueMode.KEEP_EXISTING -> false
    }
    if (shouldClear) {
        return QueueStartMutation(
            playbackQueue = emptyList(),
            queueOrigin = PlaybackQueueOrigin.NONE,
            queueVideoSummaries = emptyMap(),
            clearedExistingQueue = true,
        )
    }
    return QueueStartMutation(
        playbackQueue = currentQueue,
        queueOrigin = currentOrigin,
        queueVideoSummaries = collectKnownQueueSummaries(
            queueIds = currentQueue,
            existingSummaries = currentSummaries,
            videoDetail = videoDetail,
            recommendVideos = recommendVideos,
        ),
        clearedExistingQueue = false,
    )
}

/**
 * 動画終了時の遷移優先順位を純粋判定する。
 *
 * 1. 動画終了時スリープタイマー停止 -> 2. リピート -> 3. 有効キュー次動画 -> 4. シリーズ自動再生 -> 5. 停止
 */
internal fun resolvePlaybackEndAction(
    sleepTimerStoppedPlayback: Boolean,
    sleepTimerMode: SleepTimerMode,
    isRepeatOne: Boolean,
    playbackQueue: List<String>,
    queueOrigin: PlaybackQueueOrigin,
    currentVideoId: String?,
    isAutoplayEnabled: Boolean,
    hasSeriesNext: Boolean,
): PlaybackEndAction {
    if (sleepTimerStoppedPlayback || sleepTimerMode == SleepTimerMode.END_OF_VIDEO) {
        return PlaybackEndAction.STOP_BY_SLEEP_TIMER
    }
    if (isRepeatOne) {
        return PlaybackEndAction.REPEAT_CURRENT
    }
    val nav = resolveQueueNavigation(playbackQueue, currentVideoId)
    if (nav.currentIndex >= 0) {
        val nextId = nav.nextVideoId ?: return PlaybackEndAction.STOP_AT_END
        if (nextId.isNotBlank()) {
            if (queueOrigin == PlaybackQueueOrigin.COLLECTION_AUTO && !isAutoplayEnabled) {
                return PlaybackEndAction.STOP_AT_END
            }
            return PlaybackEndAction.PLAY_NEXT_IN_QUEUE
        }
    }
    if (isAutoplayEnabled && hasSeriesNext) {
        return PlaybackEndAction.START_SERIES_COUNTDOWN
    }
    return PlaybackEndAction.STOP_AT_END
}

/**
 * `uiState.playbackState` を更新すべきか判定する。
 * `Ready` / `Buffering` 継続中の再生位置・バッファ位置のみの変化では `PlayerUiState` を再コピーしない。
 */
internal fun shouldUpdateUiPlaybackState(
    previous: PlaybackState,
    next: PlaybackState,
): Boolean = when {
    previous is PlaybackState.Ready && next is PlaybackState.Ready ->
        previous.isPlaying != next.isPlaying || previous.durationMs != next.durationMs
    previous is PlaybackState.Buffering && next is PlaybackState.Buffering ->
        previous.durationMs != next.durationMs || previous.playWhenReady != next.playWhenReady
    else -> previous != next
}

/** [PlayerViewModel] 側の再生状態更新と終了遷移処理を集約する。 */
internal fun PlayerViewModel.handlePlaybackStateUpdate(state: PlaybackState) {
    val current = uiState.value
    if (current.displayMode == PlayerDisplayMode.HIDDEN && current.videoDetail == null) {
        return
    }
    if (shouldUpdateUiPlaybackState(current.playbackState, state)) {
        updatePlayerUiState { it.copy(playbackState = state) }
    }
    val resolvedId = uiState.value.resolvedCurrentVideoId
    when (state) {
        is PlaybackState.Ready -> {
            val isFirstReady = !requestCoordinator.hasReachedReadyForCurrentVideo &&
                resolvedId != null &&
                requestCoordinator.preparedVideoId == resolvedId &&
                !playbackManager.isTransitioning
            if (isFirstReady) {
                requestCoordinator.markReachedReadyForCurrentVideo()
                saveCurrentProgress()
            } else if (!state.isPlaying) {
                saveCurrentProgress()
            }
        }
        is PlaybackState.Error -> {
            if (!requestCoordinator.hasReachedReadyForCurrentVideo && !playbackManager.isTransitioning) {
                requestCoordinator.clearPreparedVideo()
                updatePlayerUiState {
                    it.copy(
                        isLoading = false,
                        errorMessage = it.errorMessage ?: state.message,
                    )
                }
            }
        }
        is PlaybackState.Ended -> {
            val stoppedBySleep = sleepTimerManager?.consumePendingVideoEndStop() == true
            val latest = uiState.value
            val currentId = latest.resolvedCurrentVideoId
            when (
                resolvePlaybackEndAction(
                    sleepTimerStoppedPlayback = stoppedBySleep,
                    sleepTimerMode = latest.sleepTimerMode,
                    isRepeatOne = latest.isRepeatOne,
                    playbackQueue = latest.playbackQueue,
                    queueOrigin = latest.queueOrigin,
                    currentVideoId = currentId,
                    isAutoplayEnabled = latest.isAutoplayEnabled,
                    hasSeriesNext = latest.videoDetail?.series?.next != null,
                )
            ) {
                PlaybackEndAction.PLAY_NEXT_IN_QUEUE -> playNextInQueue()
                PlaybackEndAction.START_SERIES_COUNTDOWN -> handleSeriesPlaybackEnded()
                PlaybackEndAction.STOP_BY_SLEEP_TIMER,
                PlaybackEndAction.REPEAT_CURRENT,
                PlaybackEndAction.STOP_AT_END -> Unit
            }
        }
        else -> Unit
    }
}

/** ライブ再生位置・動画長を同期採取し、READY 到達済み動画のみ指定スコープで進捗を保存する。 */
internal fun PlayerViewModel.saveProgressWithSnapshot(
    targetScope: CoroutineScope,
    logPrefix: String,
) {
    val detail = uiState.value.videoDetail ?: return
    if (requestCoordinator.preparedVideoId != detail.id ||
        !requestCoordinator.hasReachedReadyForCurrentVideo ||
        playbackManager.isTransitioning
    ) return
    val snapshot = PlayerResumeHelper.captureProgressSnapshot(
        detail = detail,
        playbackState = playbackManager.playbackState.value,
        livePositionMs = playbackManager.currentPositionMs,
        liveDurationMs = playbackManager.durationMs,
    )
    launchSaveProgressSnapshot(targetScope, logPrefix, snapshot)
}

internal fun PlayerViewModel.launchSaveProgressSnapshot(
    targetScope: CoroutineScope,
    logPrefix: String,
    snapshot: ProgressSnapshot,
) {
    targetScope.launch {
        try {
            PlayerResumeHelper.saveProgressSnapshot(libraryRepository, snapshot)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            safeLogW("PlayerViewModel", "$logPrefix: videoId=${snapshot.detail.id}", e)
        }
    }
}

internal fun PlayerViewModel.persistProgressWithFallbackScope(onClearedSaveScope: CoroutineScope?) {
    val saveScope = onClearedSaveScope ?: CoroutineScope(SupervisorJob() + Dispatchers.IO)
    saveProgressWithSnapshot(saveScope, "終了時の再生位置保存に失敗")
}

/** 世代一致時のみ遅延取得されたサマリーを状態へ反映する純粋関数。 */
internal fun mergeQueueSummariesIfGenerationMatches(
    state: PlayerUiState,
    requestGeneration: Long,
    currentGeneration: Long,
    fetchedMap: Map<String, VideoSummary>,
): PlayerUiState {
    if (requestGeneration != currentGeneration || fetchedMap.isEmpty()) return state
    return state.copy(
        queueVideoSummaries = collectKnownQueueSummaries(
            queueIds = state.playbackQueue,
            existingSummaries = state.queueVideoSummaries + fetchedMap,
            videoDetail = state.videoDetail,
            recommendVideos = state.recommendVideos,
        ),
    )
}

/** 再生開始時の UI リセットとキュー引き継ぎ/解除を適用した次状態を構築する。 */
internal fun buildPlaybackStartUiState(
    current: PlayerUiState,
    queueMode: PlaybackStartQueueMode,
): Pair<PlayerUiState, Boolean> {
    val queueMutation = resolveQueueOnPlaybackStart(
        currentQueue = current.playbackQueue,
        currentOrigin = current.queueOrigin,
        currentSummaries = current.queueVideoSummaries,
        queueMode = queueMode,
        videoDetail = current.videoDetail,
        recommendVideos = current.recommendVideos,
    )
    val next = current.copy(
        displayMode = PlayerDisplayMode.EXPANDED,
        isLoading = true,
        isCommentLoading = true,
        errorMessage = null,
        videoDetail = null,
        selectedQualityId = null,
        comments = emptyList(),
        danmakuRenderItems = emptyList(),
        recommendVideos = emptyList(),
        isRecommendLoading = true,
        isOfflineMode = false,
        isLiked = false,
        likeCount = 0L,
        isLikeSubmitting = false,
        likeThanksMessage = null,
        isOwnerFollowed = false,
        isSelfOwner = false,
        isFollowSubmitting = false,
        isCommentSubmitting = false,
        playlistMessage = null,
        nextVideoCountdownSeconds = null,
        pastLogDateLabel = null,
        tagEditState = VideoTagEditState(),
        contentTree = null,
        isContentTreeLoading = true,
        contentTreeError = null,
        storyboard = null,
        playbackQueue = queueMutation.playbackQueue,
        queueOrigin = queueMutation.queueOrigin,
        queueVideoSummaries = queueMutation.queueVideoSummaries,
        isQueueMetadataLoading = if (queueMutation.clearedExistingQueue) false else current.isQueueMetadataLoading,
    )
    return next to queueMutation.clearedExistingQueue
}
