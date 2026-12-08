package com.github.stm7128.hycohyco.ui.player

import androidx.compose.runtime.Immutable
import com.github.stm7128.hycohyco.domain.model.VideoDetail
import com.github.stm7128.hycohyco.domain.model.VideoSummary

/**
 * 再生キュー一覧・編集シートおよびスキップ操作をプレイヤー階層へ引き渡すコールバック束。
 */
@Immutable
data class PlayerQueueActions(
    val onOpenQueueSheet: () -> Unit = {},
    val onCloseQueueSheet: () -> Unit = {},
    val onPlayQueueItem: (String) -> Unit = {},
    val onPlayPreviousInQueue: () -> Unit = {},
    val onPlayNextInQueue: () -> Unit = {},
    val onMoveQueueItem: (fromIndex: Int, toIndex: Int) -> Unit = { _, _ -> },
    val onMoveQueueItemToNext: (index: Int) -> Unit = {},
    val onRemoveQueueItem: (index: Int) -> Unit = {},
    val onClearQueue: () -> Unit = {},
    val onRepeatToggle: (Boolean) -> Unit = {},
)

/**
 * 再生キュー内での現在再生位置および前後スキップ可否を表す状態モデル。
 */
internal data class QueueNavigationState(
    val currentIndex: Int,
    val totalCount: Int,
    val previousVideoId: String?,
    val nextVideoId: String?,
    val remainingCount: Int,
)

/**
 * 動画再生キュー（`PlayerUiState.playbackQueue`）への「次に再生」挿入・「末尾へ追加」・
 * 並び替え・削除・スキップ判定を担う純粋関数群。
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

/**
 * 再生キュー内の [fromIndex] 番目を [toIndex] 番目へ移動する純粋関数。
 * 範囲外や同一位置の場合は元のリストをそのまま返す。
 */
internal fun movePlaybackQueueItem(
    queue: List<String>,
    fromIndex: Int,
    toIndex: Int,
): List<String> {
    if (fromIndex == toIndex) return queue
    if (fromIndex !in queue.indices || toIndex !in queue.indices) return queue
    val mutable = queue.toMutableList()
    val item = mutable.removeAt(fromIndex)
    mutable.add(toIndex, item)
    return mutable
}

/**
 * 再生キュー内の [index] 番目を削除する純粋関数。
 * 現在再生中の動画（[currentVideoId]）と一致する要素は再生位置基準を保つため削除対象外とする。
 */
internal fun removePlaybackQueueItem(
    queue: List<String>,
    index: Int,
    currentVideoId: String?,
): List<String> {
    if (index !in queue.indices) return queue
    if (!currentVideoId.isNullOrBlank() && queue[index] == currentVideoId) return queue
    val mutable = queue.toMutableList()
    mutable.removeAt(index)
    return mutable
}

/**
 * キュー内の指定位置にある動画を現在再生中動画の直後（「次に再生」）へ移動する。
 */
internal fun moveQueueItemToPlayNext(
    queue: List<String>,
    index: Int,
    currentVideoId: String?,
): List<String> {
    if (index !in queue.indices) return queue
    val targetId = queue[index]
    if (targetId == currentVideoId) return queue
    return insertPlayNextInQueue(currentVideoId, queue, targetId)
}

/**
 * 現在の再生キューと再生中動画 ID から前後のナビゲーション状態を算出する。
 */
internal fun resolveQueueNavigation(
    queue: List<String>,
    currentVideoId: String?,
): QueueNavigationState {
    val currentIndex = if (currentVideoId.isNullOrBlank()) -1 else queue.indexOf(currentVideoId)
    val previousId = if (currentIndex > 0) queue[currentIndex - 1] else null
    val nextId = if (currentIndex in 0 until queue.lastIndex) queue[currentIndex + 1] else null
    val remaining = if (currentIndex >= 0) {
        (queue.lastIndex - currentIndex).coerceAtLeast(0)
    } else {
        queue.size
    }
    return QueueNavigationState(
        currentIndex = currentIndex,
        totalCount = queue.size,
        previousVideoId = previousId,
        nextVideoId = nextId,
        remainingCount = remaining,
    )
}

/**
 * [VideoDetail] をキュー表示用の軽量な [VideoSummary] へ変換する。
 */
internal fun VideoDetail.toVideoSummary(): VideoSummary = VideoSummary(
    contentId = id,
    title = title,
    viewCounter = viewCount.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
    commentCounter = commentCount.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
    likeCounter = likeCount.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
    mylistCounter = mylistCount.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
    lengthSeconds = durationSeconds.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
    thumbnailUrl = thumbnailUrl,
    startTime = registeredAt,
    ownerName = ownerName,
    ownerId = if (ownerId > 0L) ownerId.toString() else "",
    contentType = contentType,
)

/**
 * キュー内の動画 ID 群に対し、既にメモリ上にある動画詳細・関連動画・キャッシュから既知メタデータを合成する。
 */
internal fun collectKnownQueueSummaries(
    queueIds: List<String>,
    existingSummaries: Map<String, VideoSummary>,
    videoDetail: VideoDetail?,
    recommendVideos: List<VideoSummary>,
): Map<String, VideoSummary> {
    if (queueIds.isEmpty()) return emptyMap()
    val queueSet = queueIds.toSet()
    val result = LinkedHashMap<String, VideoSummary>(queueSet.size)
    existingSummaries.forEach { (id, summary) ->
        if (id in queueSet) result[id] = summary
    }
    if (videoDetail != null && videoDetail.id in queueSet && videoDetail.id !in result) {
        result[videoDetail.id] = videoDetail.toVideoSummary()
    }
    recommendVideos.forEach { summary ->
        if (summary.contentId in queueSet && summary.contentId !in result) {
            result[summary.contentId] = summary
        }
    }
    return result
}

/**
 * キュー内のうち、まだメタデータキャッシュに存在しない動画 ID 一覧（順序保持・重複除去）を返す。
 */
internal fun findMissingQueueVideoIds(
    queueIds: List<String>,
    knownSummaries: Map<String, VideoSummary>,
): List<String> = queueIds
    .asSequence()
    .filter { it.isNotBlank() && it !in knownSummaries }
    .distinct()
    .toList()
