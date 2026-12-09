package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.DownloadType
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem

internal enum class DownloadFilterType(val label: String) {
    ALL("すべて"),
    VIDEO_ONLY("動画+弾幕"),
    AUDIO_ONLY("音声+弾幕"),
    IN_PROGRESS_OR_FAILED("進行・失敗")
}

internal fun filterDownloadedVideos(
    items: List<DownloadedVideoItem>,
    query: String,
    filterType: DownloadFilterType
): List<DownloadedVideoItem> {
    val keyword = query.trim()
    return items.filter { item ->
        val matchesType = when (filterType) {
            DownloadFilterType.ALL -> true
            DownloadFilterType.VIDEO_ONLY -> item.downloadType == DownloadType.VIDEO_AND_DANMAKU
            DownloadFilterType.AUDIO_ONLY -> item.downloadType == DownloadType.AUDIO_ONLY_AND_DANMAKU
            DownloadFilterType.IN_PROGRESS_OR_FAILED -> item.status in IN_PROGRESS_OR_FAILED_STATUSES
        }
        matchesType && (
            keyword.isEmpty() ||
                item.title.contains(keyword, ignoreCase = true) ||
                item.ownerName.contains(keyword, ignoreCase = true) ||
                item.videoId.contains(keyword, ignoreCase = true)
            )
    }
}

private val IN_PROGRESS_OR_FAILED_STATUSES = setOf(DownloadStatus.QUEUED, DownloadStatus.DOWNLOADING, DownloadStatus.FAILED)
