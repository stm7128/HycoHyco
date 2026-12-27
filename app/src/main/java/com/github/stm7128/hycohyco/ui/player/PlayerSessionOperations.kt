package com.github.stm7128.hycohyco.ui.player

import com.github.stm7128.hycohyco.domain.model.VideoTag
import com.github.stm7128.hycohyco.domain.model.clearAccountOwnership
import com.github.stm7128.hycohyco.domain.model.mergeNicodicMetadataFrom
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import com.github.stm7128.hycohyco.player.danmaku.DanmakuFontRegistry
import com.github.stm7128.hycohyco.ui.common.video.VideoTagEditState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

/**
 * [PlayerViewModel] のアカウントセッション監視・切替時クラウド状態初期化操作。
 */
internal fun PlayerViewModel.currentSessionGuard(): SessionRequestGuard =
    sessionTracker.currentGuard()

internal fun PlayerViewModel.isSessionCurrent(guard: SessionRequestGuard): Boolean =
    sessionTracker.matches(guard)

internal fun PlayerViewModel.currentCommentAccountKey(): String =
    resolveCommentAccountKey(currentSessionGuard())

internal fun PlayerViewModel.currentCommentDraft(videoId: String): CommentDraft =
    commentDraftStore.getDraft(currentCommentAccountKey(), videoId)

internal fun PlayerViewModel.observeAccountSession() {
    sessionTracker.state
        .onEach { sessionState ->
            val prevGen = lastSessionGeneration
            lastSessionGeneration = sessionState.generation
            val sessionChanged = prevGen != null && prevGen != sessionState.generation
            val isLoggedIn = sessionState.session.isLoggedIn

            if (sessionChanged) {
                resetSessionBoundState(
                    isLoggedIn = isLoggedIn,
                    generation = sessionState.generation,
                )
            } else {
                updatePlayerUiState {
                    it.copy(
                        isLoggedIn = isLoggedIn,
                        sessionGeneration = sessionState.generation,
                        activeCommentDraft = activeVideoId?.let(::currentCommentDraft) ?: CommentDraft(),
                    )
                }
            }
        }
        .launchIn(scope)
}

internal fun PlayerViewModel.observePlayerPreferences() {
    playerPreferencesDataSource?.gestureMode?.onEach { mode -> updatePlayerUiState { it.copy(gestureMode = mode) } }?.launchIn(scope)
    playerPreferencesDataSource?.autoplayEnabled?.onEach { enabled -> updatePlayerUiState { it.copy(isAutoplayEnabled = enabled) } }?.launchIn(scope)
    playerPreferencesDataSource?.doubleTapSeekSeconds?.onEach { s -> updatePlayerUiState { it.copy(doubleTapSeekSeconds = s) } }?.launchIn(scope)
    playerPreferencesDataSource?.useNicovideoGay?.onEach { gay -> updatePlayerUiState { it.copy(useNicovideoGay = gay) } }?.launchIn(scope)
    playerPreferencesDataSource?.coexistAudio?.onEach { coexist ->
        playbackManager.setAudioCoexistence(coexist)
        updatePlayerUiState { it.copy(isCoexistAudio = coexist) }
    }?.launchIn(scope)
    playerPreferencesDataSource?.autoEnterPip?.onEach { pip -> updatePlayerUiState { it.copy(isAutoEnterPip = pip) } }?.launchIn(scope)
    playerPreferencesDataSource?.isResumePlaybackEnabled?.onEach { resume -> updatePlayerUiState { it.copy(isResumePlaybackEnabled = resume) } }?.launchIn(scope)
    playerPreferencesDataSource?.sleepTimerCustomMinutes?.onEach { minutes -> updatePlayerUiState { it.copy(sleepTimerCustomMinutes = minutes) } }?.launchIn(scope)
    playerPreferencesDataSource?.danmakuSettings?.onEach { settings ->
        val current = uiState.value.danmakuSettings
        if (danmakuSaveJob?.isActive == true && settings != current) return@onEach
        updatePlayerUiState { it.copy(danmakuSettings = settings) }
        if (com.github.stm7128.hycohyco.player.danmaku.DanmakuScaleMetrics.layoutKeyChanged(current, settings)) {
            launchDanmakuRecompute(
                targetNgConfig = uiState.value.ngConfig,
                targetSettings = settings,
            )
        }
    }?.launchIn(scope)
    sleepTimerManager?.currentMode?.onEach { mode -> updatePlayerUiState { it.copy(sleepTimerMode = mode) } }?.launchIn(scope)
    sleepTimerManager?.remainingSeconds?.onEach { sec -> updatePlayerUiState { it.copy(sleepTimerRemainingSeconds = sec) } }?.launchIn(scope)
    DanmakuFontRegistry.revision
        .drop(1)
        .onEach {
            launchDanmakuRecompute(
                targetNgConfig = uiState.value.ngConfig,
                targetSettings = uiState.value.danmakuSettings,
            )
        }
        .launchIn(scope)
}

private fun PlayerViewModel.resetSessionBoundState(
    isLoggedIn: Boolean,
    generation: Long,
) {
    playlistJob?.cancel(); playlistJob = null
    qualityChangeJob?.cancel(); qualityChangeJob = null
    likeJob?.cancel(); likeJob = null
    followJob?.cancel(); followJob = null
    followSyncJob?.cancel(); followSyncJob = null
    commentLoadJob?.cancel(); commentLoadJob = null
    commentLoadGeneration.incrementAndGet()
    danmakuRecomputeJob?.cancel(); danmakuRecomputeJob = null
    danmakuLayoutGeneration++
    commentSubmitJob?.cancel(); commentSubmitJob = null
    nicoruJob?.cancel(); nicoruJob = null
    tagMutationJob?.cancel(); tagMutationJob = null
    sessionDetailRefreshJob?.cancel(); sessionDetailRefreshJob = null
    storyboardLoadJob?.cancel(); storyboardLoadJob = null

    val hasActiveInitialOwner =
        playJob?.isActive == true && requestCoordinator.hasActiveInitialPlayTicket()
    val shouldAbortOrphanedInitialTransition =
        !requestCoordinator.hasPreparedCurrentVideo &&
            playbackManager.isTransitioning &&
            !hasActiveInitialOwner
    if (shouldAbortOrphanedInitialTransition) {
        playJob?.cancel()
        playJob = null
        playbackManager.abortTransition(requestCoordinator.currentPlaybackGeneration)
    }

    val currentVideoId = activeVideoId
    val isOffline = uiState.value.isOfflineMode

    var commentsChanged = false
    updatePlayerUiState { current ->
        val cleanedComments = current.comments
            .filterNot { it.id.startsWith("temp_my_") }
            .map { it.clearAccountOwnership() }
        commentsChanged = cleanedComments != current.comments
        val cleanedDanmaku = if (commentsChanged) {
            current.danmakuRenderItems
                .filterNot { it.comment.id.startsWith("temp_my_") }
                .map { it.copy(comment = it.comment.clearAccountOwnership()) }
        } else {
            current.danmakuRenderItems
        }
        current.copy(
            isLoggedIn = isLoggedIn,
            sessionGeneration = generation,
            userMylists = emptyList(),
            isLiked = false,
            isOwnerFollowed = false,
            isSelfOwner = false,
            isLikeSubmitting = false,
            isFollowSubmitting = false,
            isCommentSubmitting = false,
            isCommentLoading = false,
            isLoading = if (shouldAbortOrphanedInitialTransition) false else current.isLoading,
            likeThanksMessage = null,
            playlistMessage = null,
            tagEditState = VideoTagEditState(),
            activeCommentDraft = currentVideoId?.let(::currentCommentDraft) ?: CommentDraft(),
            comments = cleanedComments,
            danmakuRenderItems = cleanedDanmaku,
            storyboard = null,
        )
    }
    if (commentsChanged) {
        launchDanmakuRecompute()
    }

    if (currentVideoId != null && !isOffline) {
        refreshSessionScopedVideoState(currentVideoId)
    }
    if (uiState.value.isAddToPlaylistSheetVisible && isLoggedIn) {
        loadUserMylists()
    }
}

private fun PlayerViewModel.refreshSessionScopedVideoState(videoId: String) {
    val guard = currentSessionGuard()
    val playGen = requestCoordinator.playbackGeneration
    val ownerId = uiState.value.videoDetail?.ownerId ?: 0L
    if (ownerId > 0L) {
        syncOwnerFollowStatus(ownerId)
    }
    if (uiState.value.pastLogDateLabel == null) {
        launchCommentLoad(
            videoId = videoId,
            expectedSession = guard,
            expectedPlayGeneration = playGen,
        )
    }
    sessionDetailRefreshJob = scope.launch {
        videoRepository.getVideoDetail(videoId, expectedSession = guard).onSuccess { detail ->
            if (!isSessionCurrent(guard) || activeVideoId != videoId) return@onSuccess
            updatePlayerUiState { state ->
                val currentDetail = state.videoDetail
                val mergedTags: List<VideoTag> = if (currentDetail != null) {
                    detail.tags.mergeNicodicMetadataFrom(currentDetail.tags)
                } else {
                    detail.tags
                }
                state.copy(
                    videoDetail = detail.copy(tags = mergedTags),
                    isLiked = detail.isLiked,
                    likeCount = detail.likeCount,
                    isOwnerFollowed = detail.isOwnerFollowed,
                )
            }
            syncOwnerFollowStatus(detail.ownerId)
        }
    }
    storyboardLoadJob = scope.launch {
        val storyboard = try {
            videoRepository.getVideoStoryboard(videoId, expectedSession = guard).getOrNull()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } ?: return@launch
        if (!isSessionCurrent(guard) || activeVideoId != videoId || uiState.value.isOfflineMode) return@launch
        updatePlayerUiState { it.copy(storyboard = storyboard) }
    }
}
