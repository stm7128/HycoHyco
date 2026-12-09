package com.github.stm7128.hycohyco.data.download

import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem
import com.github.stm7128.hycohyco.domain.model.VideoSummary

data class BatchEnqueueResult(val enqueuedCount: Int, val skippedCount: Int, val failedCount: Int = 0)

internal fun filterEnqueueableVideos(
    videos: List<VideoSummary>,
    existingDownloads: List<DownloadedVideoItem>
): List<VideoSummary> {
    val encounteredIds = existingDownloads.filter { it.status != DownloadStatus.FAILED }
        .mapTo(HashSet()) { it.videoId }
    return videos.filter { it.contentId.isNotBlank() && encounteredIds.add(it.contentId) && !it.isShort }
}
