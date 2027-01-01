package com.github.stm7128.hycohyco.ui.shorts

import android.content.Context
import com.github.stm7128.hycohyco.domain.model.toPlaybackStatsVideoMeta
import com.github.stm7128.hycohyco.player.danmaku.DanmakuFontRegistry
import com.github.stm7128.hycohyco.player.danmaku.DanmakuRenderPipeline
import com.github.stm7128.hycohyco.player.danmaku.DanmakuScaleMetrics
import com.github.stm7128.hycohyco.ui.common.video.VideoTagEditState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * [ShortsViewModel] の確定ページ読込・再生開始拡張。
 */
internal fun ShortsViewModel.loadPageInternal(
    index: Int,
    context: Context?,
    forceReload: Boolean,
    preservePlaybackStatsSession: Boolean = false,
) {
    val current = uiState.value
    val target = current.items.getOrNull(index) ?: return
    val isAlreadyActive = isShortsSessionActive &&
        index == lastRequestedIndex &&
        target.contentId == lastRequestedVideoId &&
        (current.isLoadingCurrentVideo || current.activeDetail?.id == target.contentId)
    if (isAlreadyActive && !forceReload) return
    playbackQueueBridge?.clearAvailabilityForExternalPlayback()

    if (!isShortsSessionActive) {
        prevRepeatOne = playbackManager.isRepeatOne
        prevSpeed = playbackManager.currentPlaybackSpeed
    }
    isShortsSessionActive = true
    lastRequestedIndex = index
    lastRequestedVideoId = target.contentId

    playLoadJob?.cancel()
    danmakuRecomputeJob?.cancel(); danmakuRecomputeJob = null
    danmakuLayoutGeneration++
    cancelInteractionJobs()
    cancelTagEdit()
    if (preservePlaybackStatsSession) playbackManager.stopPreservingPlaybackStatsSession() else playbackManager.stop()

    val guard = currentSessionGuard()
    val targetGeneration = ++activeShortGeneration
    updateUiState {
        it.copy(
            currentIndex = index,
            isLoadingCurrentVideo = true,
            errorMessage = null,
            activeDetail = null,
            tagEditState = VideoTagEditState(),
            comments = emptyList(),
            danmakuItems = emptyList(),
            isLiked = false,
            likeCount = 0L,
            isLikeSubmitting = false,
            likeThanksMessage = null,
            isOwnerFollowed = false,
            isFollowSubmitting = false,
            isCommentSubmitting = false,
            isCommentSheetVisible = false,
            isCommentInputVisible = false,
            activeCommentDraft = currentCommentDraft(target.contentId),
            isShareSheetVisible = false,
            isPlaylistSheetVisible = false,
            isDetailSheetVisible = false,
        )
    }

    playLoadJob = scope.launch {
        playbackManager.setRepeatOne(true)
        playbackManager.setPlaybackSpeed(1.0f)
        val cached = if (forceReload) null else getPageCache(target.contentId)
        val pageData = cached ?: fetchShortPageData(target.contentId, context, expectedSession = guard)
        if (!isSessionCurrent(guard) || activeShortGeneration != targetGeneration) return@launch
        if (pageData == null || pageData.streamSession == null) {
            updateUiState {
                if (activeShortGeneration != targetGeneration) return@updateUiState it
                it.copy(isLoadingCurrentVideo = false, errorMessage = "このショート動画を再生できませんでした")
            }
            return@launch
        }

        putPageCache(target.contentId, pageData)
        val detail = pageData.detail
        val ngSnapshot = latestNgConfig
        val settingsSnapshot = latestDanmakuSettings
        val fontRevisionSnapshot = DanmakuFontRegistry.revision.value
        val (filteredComments, danmaku) = withContext(Dispatchers.Default) {
            DanmakuRenderPipeline.filterAndBuildWithComments(
                rawComments = pageData.rawComments,
                ngConfig = ngSnapshot,
                settings = settingsSnapshot,
                isPortraitMode = true,
                contentLengthMs = detail.durationSeconds.takeIf { it > 0L }?.times(1000L),
            )
        }
        if (!isSessionCurrent(guard) || activeShortGeneration != targetGeneration) return@launch
        danmakuRecomputeJob?.cancel(); danmakuRecomputeJob = null
        danmakuLayoutGeneration++

        val needsRecompute = latestNgConfig != ngSnapshot ||
            DanmakuFontRegistry.revision.value != fontRevisionSnapshot ||
            DanmakuScaleMetrics.layoutKeyChanged(settingsSnapshot, latestDanmakuSettings)

        updateUiState { state ->
            if (activeShortGeneration != targetGeneration) return@updateUiState state
            val updatedItems = state.items.map { item ->
                if (item.contentId == detail.id && (item.title == "読み込み中..." || item.thumbnailUrl.isBlank())) {
                    item.copy(
                        title = detail.title,
                        ownerName = detail.ownerName,
                        ownerId = detail.ownerId.toString(),
                        thumbnailUrl = detail.thumbnailUrl,
                        viewCounter = detail.viewCount.toInt(),
                        commentCounter = detail.commentCount.toInt(),
                        likeCounter = detail.likeCount.toInt(),
                        mylistCounter = detail.mylistCount.toInt(),
                        lengthSeconds = detail.durationSeconds.toInt(),
                        contentType = "short",
                    )
                } else item
            }
            state.copy(
                items = updatedItems,
                isLoadingCurrentVideo = false,
                activeDetail = detail,
                comments = filteredComments,
                danmakuItems = if (needsRecompute) state.danmakuItems else danmaku,
                isLiked = detail.isLiked,
                likeCount = detail.likeCount,
                isOwnerFollowed = detail.isOwnerFollowed,
            )
        }
        if (needsRecompute) {
            recomputeActiveDanmakuLayout()
        }

        playbackManager.prepareAndPlay(
            session = pageData.streamSession,
            title = detail.title,
            artist = detail.ownerName,
            thumbnailUrl = detail.thumbnailUrl,
        )
        saveHistoryIfNeeded(detail)
        playbackStatsRecorder?.recordVideoMeta(detail.toPlaybackStatsVideoMeta())
        refreshOwnerFollowState(detail.ownerId, detail.id, targetGeneration)
        enrichTagsWithNicodic(detail.id, detail.tags)
        prefetchNextShort(index + 1, context)
        prefetchNextShort(index + 2, context)
        if (index >= uiState.value.items.size - 5) {
            extendQueueFromSeed(detail.id)
        }
    }
}
