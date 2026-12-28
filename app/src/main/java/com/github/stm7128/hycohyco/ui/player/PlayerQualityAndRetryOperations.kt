package com.github.stm7128.hycohyco.ui.player

import android.content.Context
import com.github.stm7128.hycohyco.domain.model.toPlaybackStatsVideoMeta
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * [PlayerViewModel] のオンライン再生初期化・失敗時再試行・画質変更調停操作。
 */
internal suspend fun PlayerViewModel.playOnlineVideo(
    ticket: PlaybackRequestTicket,
    context: Context?,
    initialPositionMs: Long? = null,
) {
    val videoId = ticket.videoId
    val guard = currentSessionGuard()
    launchCommentLoad(
        videoId = videoId,
        expectedSession = guard,
        expectedPlayGeneration = ticket.playbackGeneration,
    )
    auxiliaryLoadJob = PlayerContentTreeOperations.launchAuxiliaryLoads(
        scope = scope,
        videoRepository = videoRepository,
        videoId = videoId,
        uiState = mutableUiState,
        isStillCurrent = { requestCoordinator.isPlaybackCurrent(ticket) },
    )

    val detailResult = videoRepository.getVideoDetail(videoId, expectedSession = guard)
    if (!requestCoordinator.isPlaybackCurrent(ticket)) return
    if (detailResult.isFailure) {
        val offline = offlinePlaybackResolver?.resolve(videoId)
        if (!requestCoordinator.isPlaybackCurrent(ticket)) return
        if (offline != null) {
            PlayerOfflinePlaybackHelper.playOffline(
                this, offline, initialPositionMs,
                transitionToken = ticket.playbackGeneration,
                isStillCurrent = { requestCoordinator.isPlaybackCurrent(ticket) },
                onPrepared = { requestCoordinator.markInitialVideoPrepared(ticket) },
            )
            return
        }
        playbackManager.abortTransition(ticket.playbackGeneration)
        val error = detailResult.exceptionOrNull()
        updatePlayerUiState { it.copy(isLoading = false, errorMessage = error?.localizedMessage ?: "動画取得失敗") }
        return
    }
    val detail = detailResult.getOrThrow()
    val sessionStillValid = isSessionCurrent(guard)
    updatePlayerUiState {
        it.copy(
            videoDetail = detail,
            isLiked = if (sessionStillValid) detail.isLiked else false,
            likeCount = detail.likeCount,
            isOwnerFollowed = if (sessionStillValid) detail.isOwnerFollowed else false,
        )
    }
    syncOwnerFollowStatus(detail.ownerId)
    enrichTagsWithNicodic(detail.id, detail.tags)
    playbackStatsRecorder?.recordVideoMeta(detail.toPlaybackStatsVideoMeta())

    val qualityPref = PlayerQualityResolver.resolveQualityPreference(
        context = context,
        preferencesDataSource = playerPreferencesDataSource,
        isWifiConnected = isWifiConnected,
    )
    if (!requestCoordinator.isQualityCurrent(ticket)) return
    val sessionResult = videoRepository.getStreamSession(
        videoId = videoId,
        qualityPreference = qualityPref,
        expectedSession = currentSessionGuard(),
    )
    if (!requestCoordinator.isQualityCurrent(ticket)) return
    if (sessionResult.isFailure) {
        val offline = offlinePlaybackResolver?.resolve(videoId)
        if (!requestCoordinator.isQualityCurrent(ticket)) return
        if (offline != null) {
            PlayerOfflinePlaybackHelper.playOffline(
                this, offline, initialPositionMs,
                transitionToken = ticket.playbackGeneration,
                isStillCurrent = { requestCoordinator.isQualityCurrent(ticket) },
                onPrepared = { requestCoordinator.markInitialVideoPrepared(ticket) },
            )
            return
        }
        playbackManager.abortTransition(ticket.playbackGeneration)
        val error = sessionResult.exceptionOrNull()
        updatePlayerUiState { it.copy(isLoading = false, errorMessage = "HLS取得失敗: ${error?.localizedMessage}") }
        return
    }
    val session = sessionResult.getOrThrow()
    val initialQualityId = if (qualityPref.targetHeight != null) {
        session.selectedVideoQualityId.takeIf { it.isNotBlank() }
    } else null

    val prepared = playbackManager.prepareAndPlay(
        session = session,
        title = detail.title,
        artist = detail.ownerName,
        thumbnailUrl = detail.thumbnailUrl,
        initialPositionMs = initialPositionMs ?: 0L,
        playWhenReady = true,
        transitionToken = ticket.playbackGeneration,
    )
    if (!prepared) {
        if (requestCoordinator.isQualityCurrent(ticket)) {
            playbackManager.abortTransition(ticket.playbackGeneration)
            updatePlayerUiState { it.copy(isLoading = false, errorMessage = "動画の再生準備に失敗しました") }
        }
        return
    }
    requestCoordinator.markInitialVideoPrepared(ticket)
    updatePlayerUiState { it.copy(selectedQualityId = initialQualityId) }
    launchStoryboardLoad(ticket, currentSessionGuard())
    val isResumeEnabled = playerPreferencesDataSource?.isResumePlaybackEnabled?.first() ?: uiState.value.isResumePlaybackEnabled
    if (!requestCoordinator.isQualityCurrent(ticket)) return
    PlayerResumeHelper.restoreResumePosition(
        libraryRepository,
        playbackManager,
        detail.id,
        detail.durationSeconds * 1000L,
        detail.title,
        detail.ownerName,
        detail.thumbnailUrl,
        initialPositionMs,
        isResumeEnabled,
        canSeek = { requestCoordinator.isQualityCurrent(ticket) },
    )
    if (requestCoordinator.isQualityCurrent(ticket)) {
        updatePlayerUiState { it.copy(isLoading = false) }
    }
}

fun PlayerViewModel.retryCurrentVideo(context: Context? = null) {
    val saved = requestCoordinator.retryRequest() ?: return
    val resumePositionMs = playbackManager.currentPositionMs.takeIf { it > 0L } ?: saved.initialPositionMs
    playVideo(
        videoId = saved.videoId,
        context = context,
        forceOffline = saved.forceOffline,
        initialPositionMs = resumePositionMs,
        queueMode = PlaybackStartQueueMode.KEEP_EXISTING,
        isRetry = true,
    )
}

fun PlayerViewModel.changeQuality(qualityId: String) {
    val detail = uiState.value.videoDetail ?: return
    if (uiState.value.isOfflineMode) return
    val ticket = requestCoordinator.beginQualityChange(detail.id, qualityId) ?: return
    val guard = currentSessionGuard()

    qualityChangeJob?.cancel()
    qualityChangeJob = scope.launch {
        updatePlayerUiState { it.copy(isLoading = true, errorMessage = null) }
        try {
            videoRepository.getStreamSession(
                videoId = detail.id,
                preferredQualityId = qualityId,
                expectedSession = guard,
            ).onSuccess { session ->
                if (!isSessionCurrent(guard)) {
                    if (requestCoordinator.isQualityCurrent(ticket) && !requestCoordinator.hasPreparedCurrentVideo) {
                        playbackManager.abortTransition(ticket.playbackGeneration)
                    }
                    return@onSuccess
                }
                if (!requestCoordinator.isQualityCurrent(ticket)) return@onSuccess
                val wasInitialPreparation = !requestCoordinator.hasPreparedCurrentVideo
                val initialStartPositionMs = requestCoordinator.lastPlayRequest?.initialPositionMs
                val livePositionMs = playbackManager.currentPositionMs.takeIf { it > 0L }
                    ?: initialStartPositionMs?.takeIf { wasInitialPreparation && it > 0L }
                    ?: 0L
                val shouldPlay = if (wasInitialPreparation) true else playbackManager.shouldPlayWhenReady
                val prepared = playbackManager.prepareAndPlay(
                    session = session,
                    title = detail.title,
                    artist = detail.ownerName,
                    thumbnailUrl = detail.thumbnailUrl,
                    initialPositionMs = livePositionMs,
                    playWhenReady = shouldPlay,
                    transitionToken = if (wasInitialPreparation) ticket.playbackGeneration else null,
                )
                if (!prepared) {
                    if (wasInitialPreparation && requestCoordinator.isQualityCurrent(ticket)) {
                        playbackManager.abortTransition(ticket.playbackGeneration)
                    }
                    return@onSuccess
                }
                requestCoordinator.markPreparedByQualityChange(ticket)
                val appliedQualityId = session.selectedVideoQualityId.ifBlank { qualityId }
                updatePlayerUiState {
                    it.copy(
                        selectedQualityId = appliedQualityId,
                    )
                }
                if (wasInitialPreparation) {
                    launchStoryboardLoad(
                        PlaybackRequestTicket(ticket.videoId, ticket.playbackGeneration, ticket.qualityGeneration),
                        currentSessionGuard(),
                    )
                    val isResumeEnabled = playerPreferencesDataSource?.isResumePlaybackEnabled?.first()
                        ?: uiState.value.isResumePlaybackEnabled
                    if (!requestCoordinator.isQualityCurrent(ticket)) return@onSuccess
                    PlayerResumeHelper.restoreResumePosition(
                        libraryRepository,
                        playbackManager,
                        detail.id,
                        detail.durationSeconds * 1000L,
                        detail.title,
                        detail.ownerName,
                        detail.thumbnailUrl,
                        initialStartPositionMs,
                        isResumeEnabled,
                        canSeek = { requestCoordinator.isQualityCurrent(ticket) },
                    )
                }
                if (requestCoordinator.isQualityCurrent(ticket)) {
                    updatePlayerUiState { it.copy(isLoading = false) }
                }
            }.onFailure { error ->
                if (!isSessionCurrent(guard)) {
                    if (requestCoordinator.isQualityCurrent(ticket) && !requestCoordinator.hasPreparedCurrentVideo) {
                        playbackManager.abortTransition(ticket.playbackGeneration)
                    }
                    return@onFailure
                }
                if (!requestCoordinator.isQualityCurrent(ticket)) return@onFailure
                if (!requestCoordinator.hasPreparedCurrentVideo) {
                    val offline = offlinePlaybackResolver?.resolve(detail.id)
                    if (!requestCoordinator.isQualityCurrent(ticket)) return@onFailure
                    if (offline != null) {
                        PlayerOfflinePlaybackHelper.playOffline(
                            this@changeQuality,
                            offline,
                            requestCoordinator.lastPlayRequest?.initialPositionMs,
                            transitionToken = ticket.playbackGeneration,
                            isStillCurrent = { requestCoordinator.isQualityCurrent(ticket) },
                            onPrepared = { requestCoordinator.markPreparedByQualityChange(ticket) },
                        )
                        return@onFailure
                    }
                    playbackManager.abortTransition(ticket.playbackGeneration)
                    updatePlayerUiState {
                        it.copy(
                            isLoading = false,
                            errorMessage = "画質切替に失敗しました: ${error.localizedMessage ?: "通信エラー"}",
                        )
                    }
                } else {
                    updatePlayerUiState {
                        it.copy(
                            isLoading = false,
                            userFeedbackMessage = "画質切替に失敗しました: ${error.localizedMessage ?: "通信エラー"}",
                        )
                    }
                }
            }
        } finally {
            if (requestCoordinator.isQualityCurrent(ticket)) {
                updatePlayerUiState { it.copy(isLoading = false) }
            }
        }
    }
}
