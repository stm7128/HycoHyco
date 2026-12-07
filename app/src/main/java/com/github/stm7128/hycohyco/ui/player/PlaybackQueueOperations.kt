package com.github.stm7128.hycohyco.ui.player

/**
 * 動画再生キュー（`PlayerUiState.playbackQueue`）への「次に再生」挿入・「末尾へ追加」を担う純粋関数群。
 */
internal fun insertPlayNextInQueue(
    currentVideoId: String?,
    currentQueue: List<String>,
    targetVideoId: String,
): List<String> {
    if (targetVideoId.isBlank()) return currentQueue
    if (currentVideoId.isNullOrBlank()) return listOf(targetVideoId)
    if (targetVideoId == currentVideoId) return currentQueue

    val filtered = currentQueue.filter { it != targetVideoId }
    val currentIndex = filtered.indexOf(currentVideoId)
    if (currentIndex < 0) {
        return listOf(currentVideoId, targetVideoId) + filtered
    }
    return buildList(filtered.size + 1) {
        filtered.forEachIndexed { index, id ->
            add(id)
            if (index == currentIndex) {
                add(targetVideoId)
            }
        }
    }
}

/**
 * 再生キューの末尾へ [targetVideoId] を追加する純粋関数（重複時は末尾へ移動、再生中動画とは重複させない）。
 */
internal fun appendToPlaybackQueue(
    currentVideoId: String?,
    currentQueue: List<String>,
    targetVideoId: String,
): List<String> {
    if (targetVideoId.isBlank()) return currentQueue
    if (currentVideoId.isNullOrBlank()) return listOf(targetVideoId)
    if (targetVideoId == currentVideoId) return currentQueue

    val filtered = currentQueue.filter { it != targetVideoId }
    return if (currentVideoId in filtered) {
        filtered + targetVideoId
    } else {
        listOf(currentVideoId) + filtered + targetVideoId
    }
}

internal fun decideQueueAction(
    currentId: String?,
    currentQueue: List<String>,
    videoId: String,
    playNext: Boolean
): Pair<QueueActionResult, List<String>> {
    if (videoId.isBlank() || videoId.startsWith("ss", ignoreCase = true)) {
        return QueueActionResult.INVALID to currentQueue
    }
    if (currentId.isNullOrBlank()) return QueueActionResult.START_NOW to listOf(videoId)
    val updated = if (playNext) {
        insertPlayNextInQueue(currentId, currentQueue, videoId)
    } else {
        appendToPlaybackQueue(currentId, currentQueue, videoId)
    }
    return if (updated == currentQueue) QueueActionResult.UNCHANGED to currentQueue
    else QueueActionResult.ADDED to updated
}
