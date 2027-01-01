package com.github.stm7128.hycohyco.ui.shorts

import android.content.Context
import com.github.stm7128.hycohyco.domain.model.VideoDetail
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import com.github.stm7128.hycohyco.player.danmaku.DanmakuRecomputeTarget
import com.github.stm7128.hycohyco.player.danmaku.DanmakuRenderPipeline
import com.github.stm7128.hycohyco.ui.player.PlayerQualityResolver
import com.github.stm7128.hycohyco.util.safeLogW
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * ショート連続視聴のページデータ取得・プリフェッチ・キュー延長・履歴/フォロー同期拡張
 */
internal fun ShortsViewModel.openShortByIdInternal(
    videoId: String,
    context: Context?,
    initialQueue: List<VideoSummary>? = null
) {
    val queue = if (!initialQueue.isNullOrEmpty()) {
        val foundIndex = initialQueue.indexOfFirst { it.contentId.equals(videoId, ignoreCase = true) }
        if (foundIndex >= 0) initialQueue else listOf(createPlaceholderSummary(videoId)) + initialQueue
    } else {
        listOf(createPlaceholderSummary(videoId))
    }
    val targetIndex = queue.indexOfFirst { it.contentId.equals(videoId, ignoreCase = true) }.coerceAtLeast(0)

    updateUiState {
        it.copy(
            isActiveOverlay = true,
            items = queue,
            currentIndex = targetIndex,
            scrollRequestToken = it.scrollRequestToken + 1,
            errorMessage = null
        )
    }
    lastRequestedIndex = -1
    lastRequestedVideoId = null
    onPageSettled(targetIndex, context)

    if (queue.size <= 3) {
        extendQueueFromSeed(videoId)
    }
}

internal fun ShortsViewModel.ensureTabFeedLoadedInternal(context: Context?, forceRefresh: Boolean = false) {
    val guard = currentSessionGuard()
    val current = uiState.value
    cancelFeedLoad()
    val sameSessionFeed = feedSessionGeneration == guard.generation
    if (!forceRefresh && sameSessionFeed && current.items.isNotEmpty()) {
        onPageSettled(current.currentIndex, context)
        return
    }
    feedLoadJob = scope.launch {
        updateUiState { it.copy(isLoadingFeed = true, errorMessage = null) }
        videoRepository.getRecommendedShorts(limit = 20, expectedSession = guard)
            .onSuccess { feed ->
                if (!isActive || !isSessionCurrent(guard)) return@launch
                if (feed.isEmpty()) {
                    updateUiState { it.copy(isLoadingFeed = false, errorMessage = "ショート動画が見つかりませんでした") }
                } else {
                    feedSessionGeneration = guard.generation
                    updateUiState {
                        it.copy(
                            isLoadingFeed = false,
                            items = feed,
                            currentIndex = 0,
                            scrollRequestToken = it.scrollRequestToken + 1,
                            errorMessage = null
                        )
                    }
                    lastRequestedIndex = -1
                    lastRequestedVideoId = null
                    onPageSettled(0, context)
                }
            }
            .onFailure { error ->
                if (!isActive || !isSessionCurrent(guard)) return@launch
                updateUiState {
                    it.copy(isLoadingFeed = false, errorMessage = error.localizedMessage ?: "読み込み失敗")
                }
            }
    }
}

internal suspend fun ShortsViewModel.fetchShortPageData(
    videoId: String,
    context: Context?,
    expectedSession: SessionRequestGuard? = null,
): ShortPageCache? = coroutineScope {
    try {
        val qualityPref = PlayerQualityResolver.resolveQualityPreference(context, playerPreferencesDataSource)
        val detailDeferred = async { videoRepository.getVideoDetail(videoId, expectedSession = expectedSession) }
        val streamDeferred = async {
            videoRepository.getStreamSession(videoId, qualityPreference = qualityPref, expectedSession = expectedSession)
        }
        val commentsDeferred = async { videoRepository.getVideoComments(videoId, expectedSession = expectedSession) }

        val detail = detailDeferred.await().getOrNull() ?: return@coroutineScope null
        val stream = streamDeferred.await().getOrNull()
        val comments = commentsDeferred.await().getOrElse { emptyList() }
        val ngSnapshot = latestNgConfig
        val settingsSnapshot = latestDanmakuSettings
        val danmaku = withContext(Dispatchers.Default) {
            DanmakuRenderPipeline.filterAndBuild(
                rawComments = comments,
                ngConfig = ngSnapshot,
                settings = settingsSnapshot,
                isPortraitMode = true,
                contentLengthMs = detail.durationSeconds.takeIf { it > 0L }?.times(1000L),
            )
        }
        ShortPageCache(detail = detail, streamSession = stream, rawComments = comments, danmakuItems = danmaku)
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}

internal fun ShortsViewModel.prefetchNextShort(nextIndex: Int, context: Context?) {
    val nextItem = uiState.value.items.getOrNull(nextIndex) ?: return
    val guard = currentSessionGuard()
    if (getPageCache(nextItem.contentId) != null || !prefetchingIds.add(nextItem.contentId)) return
    val job = scope.launch {
        try {
            val cached = fetchShortPageData(nextItem.contentId, context, expectedSession = guard)
            if (cached != null && isSessionCurrent(guard)) {
                putPageCache(nextItem.contentId, cached)
            }
        } finally {
            prefetchingIds.remove(nextItem.contentId)
            prefetchJobs.remove(nextItem.contentId)
        }
    }
    prefetchJobs[nextItem.contentId] = job
}

internal fun ShortsViewModel.extendQueueFromSeed(seedVideoId: String) {
    if (extendJob?.isActive == true) return
    val guard = currentSessionGuard()
    extendJob = scope.launch {
        val fetched = videoRepository.getShortsPlaylist(seedVideoId, expectedSession = guard).getOrNull()
            ?.takeIf { it.isNotEmpty() }
            ?: videoRepository.getRecommendedShorts(limit = 20, expectedSession = guard).getOrNull()
            ?: emptyList()
        if (fetched.isEmpty() || !isSessionCurrent(guard)) return@launch
        updateUiState { state ->
            val existingIds = state.items.mapTo(HashSet()) { it.contentId }
            val additions = fetched.filter { it.contentId.isNotBlank() && existingIds.add(it.contentId) }
            if (additions.isEmpty()) state else state.copy(items = state.items + additions)
        }
    }
}

internal fun ShortsViewModel.saveHistoryIfNeeded(detail: VideoDetail) {
    scope.launch {
        saveShortHistorySafely {
            if (libraryRepository is com.github.stm7128.hycohyco.domain.repository.WatchHistoryLocalProgressStore) {
                libraryRepository.saveWatchProgressWithType(
                    videoId = detail.id,
                    title = detail.title,
                    thumbnailUrl = detail.thumbnailUrl,
                    durationMs = detail.durationSeconds * 1000L,
                    positionMs = 0L,
                    ownerName = detail.ownerName,
                    contentType = com.github.stm7128.hycohyco.domain.model.WatchHistoryContentType.SHORT,
                )
            } else {
                libraryRepository.saveWatchProgress(
                    videoId = detail.id,
                    title = detail.title,
                    thumbnailUrl = detail.thumbnailUrl,
                    durationMs = detail.durationSeconds * 1000L,
                    positionMs = 0L,
                    ownerName = detail.ownerName,
                )
            }
        }
    }
}

internal fun ShortsViewModel.refreshOwnerFollowState(
    ownerId: Long,
    expectedVideoId: String? = null,
    expectedGeneration: Long? = null,
) {
    if (ownerId <= 0L) return
    val targetVideoId = expectedVideoId ?: uiState.value.activeDetail?.id ?: return
    val shortGen = expectedGeneration ?: activeShortGeneration
    val guard = currentSessionGuard()
    followSyncJob?.cancel()
    followSyncJob = scope.launch {
        interactionRepository.isUserFollowed(ownerId, expectedSession = guard).onSuccess { followed ->
            if (isSessionCurrent(guard) &&
                activeShortGeneration == shortGen &&
                uiState.value.activeDetail?.id == targetVideoId &&
                uiState.value.activeDetail?.ownerId == ownerId
            ) {
                updateUiState { state ->
                    if (activeShortGeneration != shortGen || state.activeDetail?.id != targetVideoId) {
                        state
                    } else {
                        state.copy(isOwnerFollowed = followed)
                    }
                }
            }
        }
    }
}

internal fun ShortsViewModel.recomputeActiveDanmakuLayout() {
    val activeId = uiState.value.activeDetail?.id ?: return
    val cached = pageCache[activeId]
    val rawComments = cached?.rawComments ?: uiState.value.comments
    val targetNg = latestNgConfig
    val targetSettings = latestDanmakuSettings
    val guard = currentSessionGuard()
    val shortGen = activeShortGeneration
    val layoutGen = ++danmakuLayoutGeneration
    val expectedTarget = DanmakuRecomputeTarget(activeId, targetNg, targetSettings)
    danmakuRecomputeJob?.cancel()
    danmakuRecomputeJob = scope.launch {
        val contentLengthMs = uiState.value.activeDetail?.durationSeconds?.takeIf { it > 0L }?.times(1000L)
        val (filtered, danmaku) = withContext(Dispatchers.Default) {
            DanmakuRenderPipeline.filterAndBuildWithComments(
                rawComments = rawComments,
                ngConfig = targetNg,
                settings = targetSettings,
                isPortraitMode = true,
                contentLengthMs = contentLengthMs,
            )
        }
        if (!isSessionCurrent(guard) ||
            activeShortGeneration != shortGen ||
            !DanmakuRenderPipeline.matchesRecomputeTarget(
                expectedGeneration = layoutGen,
                currentGeneration = danmakuLayoutGeneration,
                expectedTarget = expectedTarget,
                currentVideoId = uiState.value.activeDetail?.id,
                currentNgConfig = latestNgConfig,
                currentSettings = latestDanmakuSettings,
            )
        ) {
            return@launch
        }
        pageCache[activeId]?.let { entry ->
            pageCache[activeId] = entry.copy(danmakuItems = danmaku)
        }
        updateUiState { state ->
            if (!DanmakuRenderPipeline.matchesRecomputeTarget(
                    expectedGeneration = layoutGen,
                    currentGeneration = danmakuLayoutGeneration,
                    expectedTarget = expectedTarget,
                    currentVideoId = state.activeDetail?.id,
                    currentNgConfig = latestNgConfig,
                    currentSettings = latestDanmakuSettings,
                )
            ) {
                state
            } else {
                state.copy(comments = filtered, danmakuItems = danmaku)
            }
        }
    }
}

internal fun createPlaceholderSummary(videoId: String) = VideoSummary(
    contentId = videoId,
    title = "読み込み中...",
    viewCounter = 0,
    commentCounter = 0,
    likeCounter = 0,
    mylistCounter = 0,
    lengthSeconds = 0,
    thumbnailUrl = "",
    startTime = "",
    contentType = "short"
)

/** 履歴保存の失敗は固定文言だけで記録し、キャンセルは呼び出し側へ伝える。 */
internal suspend fun saveShortHistorySafely(save: suspend () -> Unit) {
    try {
        save()
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (_: Exception) {
        safeLogW("ShortsQueueOperations", "ショートの視聴履歴を保存できませんでした")
    }
}
