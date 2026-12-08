package com.github.stm7128.hycohyco.ui.player

import android.content.Context
import androidx.lifecycle.viewModelScope
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * [PlayerViewModel] の再生キュー操作（シート開閉・スキップ・並び替え・削除・メタデータ解決）拡張。
 */
fun PlayerViewModel.setPlaybackQueue(queue: List<String>) {
    updatePlayerUiState { state ->
        state.copy(
            playbackQueue = queue,
            queueVideoSummaries = collectKnownQueueSummaries(
                queueIds = queue,
                existingSummaries = state.queueVideoSummaries,
                videoDetail = state.videoDetail,
                recommendVideos = state.recommendVideos,
            ),
        )
    }
    if (uiState.value.isQueueSheetVisible) refreshQueueMetadata()
}

fun PlayerViewModel.toggleQueueSheet(visible: Boolean) {
    updatePlayerUiState { it.copy(isQueueSheetVisible = visible) }
    if (visible) refreshQueueMetadata()
}

fun PlayerViewModel.refreshQueueMetadata() {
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
    if (missingIds.isEmpty()) return

    queueMetadataJob?.cancel()
    queueMetadataJob = viewModelScope.launch {
        updatePlayerUiState { it.copy(isQueueMetadataLoading = true) }
        try {
            val offlineMap = resolveOfflineQueueSummaries(missingIds)
            if (offlineMap.isNotEmpty()) {
                updatePlayerUiState { current ->
                    current.copy(
                        queueVideoSummaries = collectKnownQueueSummaries(
                            queueIds = current.playbackQueue,
                            existingSummaries = current.queueVideoSummaries + offlineMap,
                            videoDetail = current.videoDetail,
                            recommendVideos = current.recommendVideos,
                        )
                    )
                }
            }
            val remaining = missingIds.filter { it !in offlineMap }
            if (remaining.isNotEmpty()) {
                videoRepository.getVideoSummaries(remaining).onSuccess { fetched ->
                    if (fetched.isNotEmpty()) {
                        val fetchedMap = fetched.associateBy { it.contentId }
                        updatePlayerUiState { current ->
                            current.copy(
                                queueVideoSummaries = collectKnownQueueSummaries(
                                    queueIds = current.playbackQueue,
                                    existingSummaries = current.queueVideoSummaries + fetchedMap,
                                    videoDetail = current.videoDetail,
                                    recommendVideos = current.recommendVideos,
                                )
                            )
                        }
                    }
                }
            }
        } finally {
            updatePlayerUiState { it.copy(isQueueMetadataLoading = false) }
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
    val currentId = activeVideoId ?: uiState.value.videoDetail?.id
    val prevId = resolveQueueNavigation(uiState.value.playbackQueue, currentId).previousVideoId ?: return
    playQueueVideo(prevId, context)
}

fun PlayerViewModel.playNextInQueue(context: Context? = null) {
    val currentId = activeVideoId ?: uiState.value.videoDetail?.id
    val nextId = resolveQueueNavigation(uiState.value.playbackQueue, currentId).nextVideoId ?: return
    playQueueVideo(nextId, context)
}

fun PlayerViewModel.playQueueVideo(videoId: String, context: Context? = null) {
    if (videoId.isBlank()) return
    cancelNextVideoCountdown()
    playVideo(videoId, context)
}

fun PlayerViewModel.moveQueueItem(fromIndex: Int, toIndex: Int) {
    val current = uiState.value.playbackQueue
    val updated = movePlaybackQueueItem(current, fromIndex, toIndex)
    if (updated != current) {
        updatePlayerUiState { it.copy(playbackQueue = updated) }
    }
}

fun PlayerViewModel.moveQueueItemToNext(index: Int) {
    val currentId = activeVideoId ?: uiState.value.videoDetail?.id
    val current = uiState.value.playbackQueue
    val updated = moveQueueItemToPlayNext(current, index, currentId)
    if (updated != current) {
        updatePlayerUiState { it.copy(playbackQueue = updated) }
    }
}

fun PlayerViewModel.removeQueueItem(index: Int) {
    val currentId = activeVideoId ?: uiState.value.videoDetail?.id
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
    updatePlayerUiState {
        it.copy(playbackQueue = emptyList(), queueVideoSummaries = emptyMap(), isQueueMetadataLoading = false)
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
        setPlaybackQueue(result.second)
    }
    return result.first
}
