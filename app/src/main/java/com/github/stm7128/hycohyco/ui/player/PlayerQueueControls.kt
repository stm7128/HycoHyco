package com.github.stm7128.hycohyco.ui.player

import android.content.Context
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.player.QueueSkipAvailability
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun PlayerViewModel.computeQueueSkipAvailability(
    state: PlayerUiState = uiState.value,
): QueueSkipAvailability {
    val currentId = state.resolvedCurrentVideoId
    val nav = resolveQueueNavigation(state.playbackQueue, currentId)
    return if (state.displayMode == PlayerDisplayMode.HIDDEN || nav.currentIndex < 0) {
        QueueSkipAvailability()
    } else {
        QueueSkipAvailability(
            isQueueActive = true,
            canSkipPrevious = nav.previousVideoId != null,
            canSkipNext = nav.nextVideoId != null,
        )
    }
}

/** 明示的な通常再生開始時に、外部再生クリア後の Bridge 可否を同じキュー構成でも再同期する。 */
internal fun PlayerViewModel.syncQueueBridgeAvailability(expectedEpoch: Long? = null) {
    val bridge = playbackQueueBridge ?: return
    val availability = computeQueueSkipAvailability()
    if (expectedEpoch != null) {
        bridge.activateAvailability(this, availability, expectedEpoch)
    } else {
        bridge.updateAvailability(this, availability)
    }
}

/** [PlayerViewModel] を [PlaybackQueueBridge] に登録し、キュー状態変化を OS 側へ自動同期する。 */
internal fun PlayerViewModel.registerQueueBridge() {
    val bridge = playbackQueueBridge ?: return
    bridge.attachNavigator(
        owner = this,
        onSkipPrevious = {
            if (!bridge.isOwnerActive(this)) return@attachNavigator false
            val currentId = uiState.value.resolvedCurrentVideoId
            val prevId = resolveQueueNavigation(uiState.value.playbackQueue, currentId).previousVideoId
                ?: return@attachNavigator false
            playQueueVideo(prevId)
            true
        },
        onSkipNext = {
            if (!bridge.isOwnerActive(this)) return@attachNavigator false
            val currentId = uiState.value.resolvedCurrentVideoId
            val nextId = resolveQueueNavigation(uiState.value.playbackQueue, currentId).nextVideoId
                ?: return@attachNavigator false
            playQueueVideo(nextId)
            true
        },
    )
    uiState
        .map(::computeQueueSkipAvailability)
        .distinctUntilChanged()
        .onEach { availability -> bridge.updateAvailability(this, availability) }
        .launchIn(scope)
}

/**
 * [PlayerViewModel] の再生キュー操作（シート開閉・スキップ・並び替え・削除・メタデータ解決）拡張。
 */
fun PlayerViewModel.setPlaybackQueue(
    queue: List<String>,
    origin: PlaybackQueueOrigin = PlaybackQueueOrigin.PLAYLIST,
    initialSummaries: Map<String, VideoSummary> = emptyMap(),
) {
    queueMetadataJob?.cancel()
    queueMetadataGeneration++
    val resolvedOrigin = if (queue.isEmpty()) PlaybackQueueOrigin.NONE else origin
    updatePlayerUiState { state ->
        state.copy(
            playbackQueue = queue,
            queueOrigin = resolvedOrigin,
            queueVideoSummaries = collectKnownQueueSummaries(
                queueIds = queue,
                existingSummaries = state.queueVideoSummaries + initialSummaries,
                videoDetail = state.videoDetail,
                recommendVideos = state.recommendVideos,
            ),
            isQueueMetadataLoading = false,
        )
    }
    if (uiState.value.isQueueSheetVisible) refreshQueueMetadata()
}

/** 構築済みの [PlaybackQueueLaunchPlan] を適用して開始動画を即座に再生する。 */
fun PlayerViewModel.playQueueWithPlan(plan: PlaybackQueueLaunchPlan, context: Context? = null) {
    setPlaybackQueue(
        queue = plan.queueIds,
        origin = plan.origin,
        initialSummaries = plan.initialSummaries,
    )
    playQueueVideo(plan.startVideoId, context)
}

fun PlayerViewModel.toggleQueueSheet(visible: Boolean) {
    updatePlayerUiState { it.copy(isQueueSheetVisible = visible) }
    if (visible) refreshQueueMetadata()
}

fun PlayerViewModel.refreshQueueMetadata() {
    queueMetadataJob?.cancel()
    val generation = ++queueMetadataGeneration
    val state = uiState.value
    val queue = state.playbackQueue
    val initialKnown = collectKnownQueueSummaries(
        queueIds = queue,
        existingSummaries = state.queueVideoSummaries,
        videoDetail = state.videoDetail,
        recommendVideos = state.recommendVideos,
    )
    if (initialKnown != state.queueVideoSummaries) {
        updatePlayerUiState { it.copy(queueVideoSummaries = initialKnown) }
    }
    val missingIds = findMissingQueueVideoIds(queue, initialKnown)
    if (missingIds.isEmpty()) {
        updatePlayerUiState { it.copy(isQueueMetadataLoading = false) }
        return
    }

    queueMetadataJob = scope.launch {
        updatePlayerUiState { it.copy(isQueueMetadataLoading = true) }
        try {
            val offlineMap = resolveOfflineQueueSummaries(missingIds)
            if (generation != queueMetadataGeneration) return@launch
            if (offlineMap.isNotEmpty()) {
                updatePlayerUiState { current ->
                    mergeQueueSummariesIfGenerationMatches(current, generation, queueMetadataGeneration, offlineMap)
                }
            }
            val remaining = missingIds.filter { it !in offlineMap }
            if (remaining.isNotEmpty()) {
                videoRepository.getVideoSummaries(remaining).onSuccess { fetched ->
                    if (generation != queueMetadataGeneration) return@launch
                    if (fetched.isNotEmpty()) {
                        val fetchedMap = fetched.associateBy { it.contentId }
                        updatePlayerUiState { current ->
                            mergeQueueSummariesIfGenerationMatches(current, generation, queueMetadataGeneration, fetchedMap)
                        }
                    }
                }
            }
        } finally {
            if (generation == queueMetadataGeneration) {
                updatePlayerUiState { it.copy(isQueueMetadataLoading = false) }
            }
        }
    }
}

private suspend fun PlayerViewModel.resolveOfflineQueueSummaries(videoIds: List<String>): Map<String, VideoSummary> {
    val manager = offlineDownloadManager ?: return emptyMap()
    return withContext(Dispatchers.IO) {
        val resolved = LinkedHashMap<String, VideoSummary>()
        videoIds.forEach { id ->
            manager.getDownload(id)?.let { item -> resolved[id] = item.toQueueSummary() }
        }
        resolved
    }
}

private fun DownloadedVideoItem.toQueueSummary(): VideoSummary = VideoSummary(
    contentId = videoId,
    title = title,
    viewCounter = 0,
    commentCounter = 0,
    likeCounter = 0,
    mylistCounter = 0,
    lengthSeconds = (durationMs / 1000L).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
    thumbnailUrl = thumbnailUrl,
    startTime = "",
    ownerName = ownerName,
)

fun PlayerViewModel.playPreviousInQueue(context: Context? = null) {
    val currentId = uiState.value.resolvedCurrentVideoId
    val prevId = resolveQueueNavigation(uiState.value.playbackQueue, currentId).previousVideoId ?: return
    playQueueVideo(prevId, context)
}

fun PlayerViewModel.playNextInQueue(context: Context? = null) {
    val currentId = uiState.value.resolvedCurrentVideoId
    val nextId = resolveQueueNavigation(uiState.value.playbackQueue, currentId).nextVideoId ?: return
    playQueueVideo(nextId, context)
}

fun PlayerViewModel.playQueueVideo(videoId: String, context: Context? = null) {
    if (videoId.isBlank()) return
    cancelNextVideoCountdown()
    playVideo(videoId, context, queueMode = PlaybackStartQueueMode.KEEP_EXISTING)
}

fun PlayerViewModel.moveQueueItem(fromIndex: Int, toIndex: Int) {
    val current = uiState.value.playbackQueue
    val updated = movePlaybackQueueItem(current, fromIndex, toIndex)
    if (updated != current) {
        updatePlayerUiState { it.copy(playbackQueue = updated) }
    }
}

fun PlayerViewModel.moveQueueItemToNext(index: Int) {
    val currentId = uiState.value.resolvedCurrentVideoId
    val current = uiState.value.playbackQueue
    val updated = moveQueueItemToPlayNext(current, index, currentId)
    if (updated != current) {
        updatePlayerUiState { it.copy(playbackQueue = updated) }
    }
}

fun PlayerViewModel.removeQueueItem(index: Int) {
    val currentId = uiState.value.resolvedCurrentVideoId
    val current = uiState.value.playbackQueue
    val updated = removePlaybackQueueItem(current, index, currentId)
    if (updated != current) {
        updatePlayerUiState { state ->
            state.copy(
                playbackQueue = updated,
                queueVideoSummaries = collectKnownQueueSummaries(
                    queueIds = updated,
                    existingSummaries = state.queueVideoSummaries,
                    videoDetail = state.videoDetail,
                    recommendVideos = state.recommendVideos,
                ),
            )
        }
    }
}

fun PlayerViewModel.clearPlaybackQueue() {
    queueMetadataJob?.cancel()
    queueMetadataGeneration++
    updatePlayerUiState {
        it.copy(
            playbackQueue = emptyList(),
            queueOrigin = PlaybackQueueOrigin.NONE,
            queueVideoSummaries = emptyMap(),
            isQueueMetadataLoading = false,
        )
    }
}

internal enum class QueueActionResult { ADDED, START_NOW, UNCHANGED, INVALID }

/** キューへの追加と再生の開始要求を区別し、再生エンジンの引き渡しは呼び出し元に任せる。 */
internal fun PlayerViewModel.queueVideo(videoId: String, playNext: Boolean): QueueActionResult {
    val state = uiState.value
    val currentId = activeVideoId.takeIf { state.isLoading || state.errorMessage == null }
        ?: state.videoDetail?.id.takeIf { state.errorMessage == null }
    val result = decideQueueAction(currentId, state.playbackQueue, videoId, playNext)
    if (result.first == QueueActionResult.ADDED || result.first == QueueActionResult.START_NOW) {
        val nextOrigin = if (result.first == QueueActionResult.START_NOW ||
            state.queueOrigin == PlaybackQueueOrigin.NONE ||
            state.queueOrigin == PlaybackQueueOrigin.COLLECTION_AUTO
        ) {
            PlaybackQueueOrigin.MANUAL
        } else {
            state.queueOrigin
        }
        setPlaybackQueue(result.second, origin = nextOrigin)
    }
    return result.first
}
