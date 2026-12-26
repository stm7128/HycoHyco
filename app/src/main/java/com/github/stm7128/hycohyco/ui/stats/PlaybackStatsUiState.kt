package com.github.stm7128.hycohyco.ui.stats

import com.github.stm7128.hycohyco.domain.model.PlaybackStatsAnalyticsBuilder
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsDashboardData
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsEntrySummary
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsPeriodKind
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsRankingSort
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsVideoMeta
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.model.WatchHistoryContentType
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem

/** 視聴統計画面・入口カード向けの UI 状態。 */
data class PlaybackStatsUiState(
    val entrySummary: PlaybackStatsEntrySummary = PlaybackStatsEntrySummary(
        monthWatchDurationMs = 0L,
        monthVideoCount = 0,
        recent14DaysDurationMs = List(PlaybackStatsAnalyticsBuilder.ENTRY_RECENT_DAYS) { 0L },
        hasAnyRecord = false,
    ),
    val isEntryLoading: Boolean = false,
    val selectedKind: PlaybackStatsPeriodKind = PlaybackStatsPeriodKind.MONTH,
    val periodOffset: Int = 0,
    val rankingSort: PlaybackStatsRankingSort = PlaybackStatsRankingSort.DURATION,
    val isLoading: Boolean = false,
    val hasAnyRecord: Boolean = false,
    val dashboardData: PlaybackStatsDashboardData? = null,
    val isEnrichingMetadata: Boolean = false,
    val metadataEnrichmentFailed: Boolean = false,
    val errorMessage: String? = null,
)

/**
 * 視聴統計 DB → ローカル履歴 → セッションキャッシュの優先順で動画メタデータを非破壊マージする。
 */
internal fun mergePlaybackStatsMetas(
    videoIds: List<String>,
    stored: Map<String, PlaybackStatsVideoMeta>,
    historyById: Map<String, WatchHistoryItem>,
    sessionCache: Map<String, PlaybackStatsVideoMeta>,
): Map<String, PlaybackStatsVideoMeta> {
    val result = LinkedHashMap<String, PlaybackStatsVideoMeta>(videoIds.size)
    videoIds.forEach { id ->
        val dbMeta = stored[id]
        val historyMeta = historyById[id]?.toPlaybackStatsMeta()
        val cachedMeta = sessionCache[id]
        val merged = listOfNotNull(dbMeta, historyMeta, cachedMeta)
            .reduceOrNull { acc, next -> mergePlaybackStatsVideoMeta(acc, next) }
        if (merged != null) result[id] = merged
    }
    return result
}

/** 優先側 (`primary`) の非空・正値を保持しつつ欠損項目を `fallback` で補完する。 */
internal fun mergePlaybackStatsVideoMeta(
    primary: PlaybackStatsVideoMeta,
    fallback: PlaybackStatsVideoMeta?,
): PlaybackStatsVideoMeta {
    if (fallback == null) return primary
    val contentType = when {
        primary.contentType.equals("short", ignoreCase = true) ||
            fallback.contentType.equals("short", ignoreCase = true) -> "short"
        else -> primary.contentType.ifBlank { fallback.contentType }.ifBlank { "long" }
    }
    return PlaybackStatsVideoMeta(
        videoId = primary.videoId.ifBlank { fallback.videoId },
        title = primary.title.ifBlank { fallback.title },
        thumbnailUrl = primary.thumbnailUrl.ifBlank { fallback.thumbnailUrl },
        ownerId = if (primary.ownerId > 0L) primary.ownerId else fallback.ownerId,
        ownerName = primary.ownerName.ifBlank { fallback.ownerName },
        genre = primary.genre.ifBlank { fallback.genre },
        tags = primary.tags.ifEmpty { fallback.tags },
        contentType = contentType,
        durationSec = if (primary.durationSec > 0L) primary.durationSec else fallback.durationSec,
        updatedAt = maxOf(primary.updatedAt, fallback.updatedAt),
    )
}

internal fun WatchHistoryItem.toPlaybackStatsMeta(): PlaybackStatsVideoMeta = PlaybackStatsVideoMeta(
    videoId = videoId,
    title = title,
    thumbnailUrl = thumbnailUrl,
    ownerId = ownerId.toLongOrNull()?.coerceAtLeast(0L) ?: 0L,
    ownerName = ownerName,
    contentType = if (contentType == WatchHistoryContentType.SHORT || videoId.startsWith("ss", ignoreCase = true)) {
        "short"
    } else {
        "long"
    },
    durationSec = (durationMs / 1000L).coerceAtLeast(0L),
)

internal fun VideoSummary.toPlaybackStatsMeta(): PlaybackStatsVideoMeta = PlaybackStatsVideoMeta(
    videoId = contentId,
    title = title,
    thumbnailUrl = shortThumbnailUrl.ifBlank { thumbnailUrl },
    ownerId = ownerId.toLongOrNull()?.coerceAtLeast(0L) ?: 0L,
    ownerName = ownerName,
    genre = genre,
    tags = tags,
    contentType = if (isShort) "short" else "long",
    durationSec = lengthSeconds.toLong().coerceAtLeast(0L),
)
