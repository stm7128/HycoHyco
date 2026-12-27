package com.github.stm7128.hycohyco.ui.shorts

import com.github.stm7128.hycohyco.domain.model.clearAccountOwnership
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import com.github.stm7128.hycohyco.player.danmaku.DanmakuFontRegistry
import com.github.stm7128.hycohyco.ui.common.video.VideoTagEditState
import com.github.stm7128.hycohyco.ui.player.CommentDraft
import com.github.stm7128.hycohyco.ui.player.resolveCommentAccountKey
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

/**
 * [ShortsViewModel] のアカウントセッション監視・切替時状態初期化操作。
 */
internal fun ShortsViewModel.currentSessionGuard(): SessionRequestGuard =
    sessionTracker.currentGuard()

internal fun ShortsViewModel.isSessionCurrent(guard: SessionRequestGuard): Boolean =
    sessionTracker.matches(guard)

internal fun ShortsViewModel.currentCommentAccountKey(): String =
    resolveCommentAccountKey(currentSessionGuard())

internal fun ShortsViewModel.currentCommentDraft(videoId: String): CommentDraft =
    commentDraftStore.getDraft(currentCommentAccountKey(), videoId)

internal fun ShortsViewModel.observeAccountSession() {
    sessionTracker.state
        .onEach { sessionState ->
            val prevGen = lastSessionGeneration
            lastSessionGeneration = sessionState.generation
            val sessionChanged = prevGen != null && prevGen != sessionState.generation
            val loggedIn = sessionState.session.isLoggedIn

            if (sessionChanged) {
                resetSessionBoundState(sessionState.generation, loggedIn)
            } else {
                val activeVideoId = uiState.value.activeDetail?.id ?: lastRequestedVideoId
                updateUiState {
                    it.copy(
                        isLoggedIn = loggedIn,
                        sessionGeneration = sessionState.generation,
                        activeCommentDraft = activeVideoId?.let(::currentCommentDraft) ?: CommentDraft(),
                    )
                }
            }
        }
        .launchIn(scope)
}

internal fun ShortsViewModel.observeShortsPreferencesAndLibrary() {
    playerPreferencesDataSource.danmakuSettings
        .onEach { settings ->
            val prev = latestDanmakuSettings
            latestDanmakuSettings = settings
            updateUiState { it.copy(danmakuSettings = settings) }
            if (com.github.stm7128.hycohyco.player.danmaku.DanmakuScaleMetrics.layoutKeyChanged(prev, settings)) {
                recomputeActiveDanmakuLayout()
            }
        }
        .launchIn(scope)
    playerPreferencesDataSource.useNicovideoGay
        .onEach { gay -> updateUiState { it.copy(useNicovideoGay = gay) } }
        .launchIn(scope)
    ngPreferencesDataSource.ngConfig
        .onEach { config ->
            latestNgConfig = config
            recomputeActiveDanmakuLayout()
        }
        .launchIn(scope)
    libraryRepository.getPlaylists()
        .onEach { lists -> updateUiState { it.copy(localPlaylists = lists) } }
        .launchIn(scope)
    offlineDownloadManager?.allDownloads
        ?.onEach { downloads ->
            updateUiState { it.copy(downloadsByVideoId = downloads.associateBy { item -> item.videoId }) }
        }
        ?.launchIn(scope)
    DanmakuFontRegistry.revision
        .drop(1)
        .onEach { recomputeActiveDanmakuLayout() }
        .launchIn(scope)
}

internal fun ShortsViewModel.resetSessionBoundState(
    generation: Long,
    isLoggedIn: Boolean = sessionTracker.currentState.session.isLoggedIn,
) {
    activeShortGeneration++
    playLoadJob?.cancel(); playLoadJob = null
    danmakuRecomputeJob?.cancel(); danmakuRecomputeJob = null
    danmakuLayoutGeneration++
    tagMutationJob?.cancel(); tagMutationJob = null
    extendJob?.cancel(); extendJob = null
    feedLoadJob?.cancel(); feedLoadJob = null
    cancelInteractionJobs()
    playlistLoadJob?.cancel(); playlistLoadJob = null
    prefetchJobs.values.forEach { it.cancel() }
    prefetchJobs.clear()
    prefetchingIds.clear()
    pageCache.clear()
    userMylistsSessionGeneration = -1L
    feedSessionGeneration = -1L

    val wasTabMode = !uiState.value.isActiveOverlay
    val activeId = uiState.value.activeDetail?.id
    val shouldClearTabFeed = wasTabMode && uiState.value.items.isNotEmpty()
    val wasActivePlayback = isShortsSessionActive
    if (shouldClearTabFeed && wasActivePlayback) {
        stopShortsPlayback()
    }

    var commentsChanged = false
    updateUiState { state ->
        val nextComments = if (shouldClearTabFeed) {
            emptyList()
        } else {
            state.comments.filterNot { it.id.startsWith("temp_my_") }.map { it.clearAccountOwnership() }
        }
        commentsChanged = !shouldClearTabFeed && nextComments != state.comments
        val nextDanmaku = when {
            shouldClearTabFeed -> emptyList()
            commentsChanged -> state.danmakuItems
                .filterNot { it.comment.id.startsWith("temp_my_") }
                .map { it.copy(comment = it.comment.clearAccountOwnership()) }
            else -> state.danmakuItems
        }
        state.copy(
            isLoggedIn = isLoggedIn,
            sessionGeneration = generation,
            items = if (shouldClearTabFeed) emptyList() else state.items,
            currentIndex = if (shouldClearTabFeed) 0 else state.currentIndex,
            activeDetail = if (shouldClearTabFeed) null else state.activeDetail,
            comments = nextComments,
            danmakuItems = nextDanmaku,
            isLoadingFeed = false,
            isLoadingCurrentVideo = if (shouldClearTabFeed) false else state.isLoadingCurrentVideo,
            userMylists = emptyList(),
            isLiked = false,
            isOwnerFollowed = false,
            isLikeSubmitting = false,
            isFollowSubmitting = false,
            isCommentSubmitting = false,
            activeCommentDraft = if (shouldClearTabFeed || activeId == null) {
                CommentDraft()
            } else {
                currentCommentDraft(activeId)
            },
            likeThanksMessage = null,
            tagEditState = VideoTagEditState(),
        )
    }

    if (shouldClearTabFeed && wasActivePlayback) {
        ensureTabFeedLoaded(null, forceRefresh = true)
    } else if (!shouldClearTabFeed && activeId != null && wasActivePlayback) {
        lastRequestedIndex = -1
        lastRequestedVideoId = null
        loadPage(uiState.value.currentIndex, context = null, forceReload = true, preservePlaybackStatsSession = true)
    } else if (commentsChanged) {
        recomputeActiveDanmakuLayout()
    }
}
