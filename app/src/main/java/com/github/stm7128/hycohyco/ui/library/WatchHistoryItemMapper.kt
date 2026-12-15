package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.model.WatchHistoryContentType
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem
import com.github.stm7128.hycohyco.domain.util.DateTimeFormatters

/**
 * 視聴履歴モデルを統一カード用の VideoSummary に変換する。
 */
fun WatchHistoryItem.toVideoSummary(): VideoSummary {
    val dateText = DateTimeFormatters.formatEpochMillisToDate(lastWatchedAt)
    val resolvedType = when (contentType) {
        WatchHistoryContentType.SHORT -> "short"
        WatchHistoryContentType.LONG -> "long"
        WatchHistoryContentType.UNKNOWN -> if (videoId.startsWith("ss", ignoreCase = true)) "short" else "long"
    }
    return VideoSummary(
        contentId = videoId,
        title = title,
        viewCounter = viewCounter,
        commentCounter = commentCounter,
        likeCounter = likeCounter,
        mylistCounter = mylistCounter,
        lengthSeconds = (durationMs / 1000).toInt(),
        thumbnailUrl = thumbnailUrl,
        startTime = dateText,
        ownerName = ownerName,
        ownerId = ownerId,
        contentType = resolvedType,
    )
}
