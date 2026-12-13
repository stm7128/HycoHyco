package com.github.stm7128.hycohyco.data.download

import com.github.stm7128.hycohyco.domain.model.DownloadEnqueueResult
import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem
import com.github.stm7128.hycohyco.domain.model.VideoSummary

data class BatchEnqueueResult(
    val enqueuedCount: Int,
    val skippedCount: Int,
    val failedCount: Int = 0,
    val cancelledOrSupersededCount: Int = 0,
)

internal fun filterEnqueueableVideos(
    videos: List<VideoSummary>,
    existingDownloads: List<DownloadedVideoItem>
): List<VideoSummary> {
    val encounteredIds = existingDownloads.filter { it.status != DownloadStatus.FAILED }
        .mapTo(HashSet()) { it.videoId }
    return videos.filter { it.contentId.isNotBlank() && encounteredIds.add(it.contentId) && !it.isShort }
}

/** 一括保存の予約結果を「予約成功」「重複スキップ」「失敗」に仕分ける集計器 */
internal class BatchEnqueueAccumulator(initialSkipped: Int) {
    var skippedCount: Int = initialSkipped
        private set
    var failedCount: Int = 0
        private set
    val reservedReservations = LinkedHashMap<String, String>()
    val reservedIds: List<String>
        get() = reservedReservations.keys.toList()

    fun record(videoId: String, result: DownloadEnqueueResult, reservationId: String) {
        when (result) {
            is DownloadEnqueueResult.Enqueued -> reservedReservations[videoId] = reservationId
            is DownloadEnqueueResult.AlreadyRegistered -> skippedCount++
            is DownloadEnqueueResult.DeletingInProgress,
            is DownloadEnqueueResult.ServiceStartFailed,
            is DownloadEnqueueResult.Failed -> failedCount++
        }
    }
}
