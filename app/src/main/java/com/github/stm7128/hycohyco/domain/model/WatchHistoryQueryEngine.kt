package com.github.stm7128.hycohyco.domain.model

import java.text.Normalizer
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/**
 * 端末視聴履歴の検索・絞り込み・並び替えを純粋 Kotlin で実行するエンジン。
 */
object WatchHistoryQueryEngine {
    private val WHITESPACE_REGEX = Regex("\\s+")
    private const val COMPLETED_PROGRESS_THRESHOLD = 0.95

    fun normalizeForSearch(raw: String): String {
        if (raw.isEmpty()) return ""
        return Normalizer.normalize(raw, Normalizer.Form.NFKC).lowercase(Locale.ROOT)
    }

    fun tokenizeQuery(rawQuery: String): List<String> {
        val normalized = normalizeForSearch(rawQuery).trim()
        if (normalized.isEmpty()) return emptyList()
        return normalized.split(WHITESPACE_REGEX).filter { it.isNotEmpty() }
    }

    fun apply(
        items: List<WatchHistoryItem>,
        query: WatchHistoryQuery,
        downloadedVideoIds: Set<String> = emptySet(),
        nowEpochMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): List<WatchHistoryItem> {
        if (items.isEmpty()) return emptyList()
        val tokens = tokenizeQuery(query.searchText)
        val dateBounds = resolveDateBounds(query, nowEpochMs, zoneId)
        val filtered = items.filter { item ->
            matchesType(item, query.typeFilter) &&
                matchesProgress(item, query.progressFilter) &&
                matchesDownload(item, query.downloadFilter, downloadedVideoIds) &&
                matchesDate(item, dateBounds) &&
                matchesOrigin(item, query.originFilter) &&
                (tokens.isEmpty() || matchesTokens(item, tokens))
        }
        if (filtered.size <= 1) return filtered
        return sortItems(filtered, query.sortOrder)
    }

    private fun matchesType(item: WatchHistoryItem, filter: WatchHistoryTypeFilter): Boolean = when (filter) {
        WatchHistoryTypeFilter.ALL -> true
        WatchHistoryTypeFilter.LONG -> item.contentType == WatchHistoryContentType.LONG
        WatchHistoryTypeFilter.SHORT -> item.contentType == WatchHistoryContentType.SHORT
    }

    private fun matchesProgress(item: WatchHistoryItem, filter: WatchHistoryProgressFilter): Boolean {
        if (filter == WatchHistoryProgressFilter.ALL) return true
        if (item.durationMs <= 0L || item.lastPositionMs <= 0L) return false
        val ratio = item.lastPositionMs.toDouble() / item.durationMs.toDouble()
        return when (filter) {
            WatchHistoryProgressFilter.ALL -> true
            WatchHistoryProgressFilter.IN_PROGRESS -> ratio < COMPLETED_PROGRESS_THRESHOLD
            WatchHistoryProgressFilter.COMPLETED -> ratio >= COMPLETED_PROGRESS_THRESHOLD
        }
    }

    private fun matchesDownload(
        item: WatchHistoryItem,
        filter: WatchHistoryDownloadFilter,
        downloadedVideoIds: Set<String>,
    ): Boolean = when (filter) {
        WatchHistoryDownloadFilter.ALL -> true
        WatchHistoryDownloadFilter.DOWNLOADED_ONLY -> item.videoId in downloadedVideoIds
    }

    private fun resolveDateBounds(
        query: WatchHistoryQuery,
        nowEpochMs: Long,
        zoneId: ZoneId,
    ): Pair<Long?, Long?> {
        if (query.dateFilter == WatchHistoryDateFilter.ALL) return null to null
        val today = Instant.ofEpochMilli(nowEpochMs).atZone(zoneId).toLocalDate()
        return when (query.dateFilter) {
            WatchHistoryDateFilter.ALL -> null to null
            WatchHistoryDateFilter.TODAY -> {
                val start = today.atStartOfDay(zoneId).toInstant().toEpochMilli()
                val endExcl = today.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
                start to endExcl
            }
            WatchHistoryDateFilter.LAST_7_DAYS -> {
                val start = today.minusDays(6).atStartOfDay(zoneId).toInstant().toEpochMilli()
                val endExcl = today.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
                start to endExcl
            }
            WatchHistoryDateFilter.LAST_30_DAYS -> {
                val start = today.minusDays(29).atStartOfDay(zoneId).toInstant().toEpochMilli()
                val endExcl = today.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
                start to endExcl
            }
            WatchHistoryDateFilter.CUSTOM_RANGE -> {
                val startDate = query.customStartDate
                val endDate = query.customEndDate
                val normalizedStart = if (startDate != null && endDate != null && startDate.isAfter(endDate)) endDate else startDate
                val normalizedEnd = if (startDate != null && endDate != null && startDate.isAfter(endDate)) startDate else endDate
                val start = normalizedStart?.atStartOfDay(zoneId)?.toInstant()?.toEpochMilli()
                val endExcl = normalizedEnd?.plusDays(1)?.atStartOfDay(zoneId)?.toInstant()?.toEpochMilli()
                start to endExcl
            }
        }
    }

    private fun matchesDate(item: WatchHistoryItem, bounds: Pair<Long?, Long?>): Boolean {
        val (startIncl, endExcl) = bounds
        if (startIncl != null && item.lastWatchedAt < startIncl) return false
        if (endExcl != null && item.lastWatchedAt >= endExcl) return false
        return true
    }

    private fun matchesOrigin(item: WatchHistoryItem, filter: WatchHistoryOriginFilter): Boolean = when (filter) {
        WatchHistoryOriginFilter.ALL -> true
        WatchHistoryOriginFilter.LOCAL -> item.origin == WatchHistoryOrigin.LOCAL
        WatchHistoryOriginFilter.CLOUD_IMPORTED -> item.origin == WatchHistoryOrigin.CLOUD_IMPORTED
    }

    private fun matchesTokens(item: WatchHistoryItem, tokens: List<String>): Boolean {
        val normTitle = normalizeForSearch(item.title)
        val normOwner = normalizeForSearch(item.ownerName)
        val normId = normalizeForSearch(item.videoId)
        for (token in tokens) {
            if (token !in normTitle && token !in normOwner && token !in normId) return false
        }
        return true
    }

    private fun sortItems(
        items: List<WatchHistoryItem>,
        sortOrder: WatchHistorySortOrder,
    ): List<WatchHistoryItem> = when (sortOrder) {
        WatchHistorySortOrder.WATCHED_AT_DESC ->
            items.sortedWith(compareByDescending<WatchHistoryItem> { it.lastWatchedAt }.thenBy { it.videoId })
        WatchHistorySortOrder.WATCHED_AT_ASC ->
            items.sortedWith(compareBy<WatchHistoryItem> { it.lastWatchedAt }.thenBy { it.videoId })
        WatchHistorySortOrder.TITLE_ASC -> {
            val keys = items.associate { it.videoId to normalizeForSearch(it.title) }
            items.sortedWith(compareBy<WatchHistoryItem> { keys.getValue(it.videoId) }.thenByDescending { it.lastWatchedAt }.thenBy { it.videoId })
        }
        WatchHistorySortOrder.TITLE_DESC -> {
            val keys = items.associate { it.videoId to normalizeForSearch(it.title) }
            items.sortedWith(compareByDescending<WatchHistoryItem> { keys.getValue(it.videoId) }.thenByDescending { it.lastWatchedAt }.thenBy { it.videoId })
        }
        WatchHistorySortOrder.DURATION_DESC ->
            items.sortedWith(compareBy<WatchHistoryItem> { it.durationMs <= 0L }.thenByDescending { it.durationMs }.thenByDescending { it.lastWatchedAt }.thenBy { it.videoId })
        WatchHistorySortOrder.DURATION_ASC ->
            items.sortedWith(compareBy<WatchHistoryItem> { it.durationMs <= 0L }.thenBy { it.durationMs }.thenByDescending { it.lastWatchedAt }.thenBy { it.videoId })
        WatchHistorySortOrder.PROGRESS_DESC ->
            items.sortedWith(compareBy<WatchHistoryItem> { it.durationMs <= 0L }.thenByDescending { if (it.durationMs > 0L) it.lastPositionMs.toDouble() / it.durationMs.toDouble() else 0.0 }.thenByDescending { it.lastWatchedAt }.thenBy { it.videoId })
        WatchHistorySortOrder.PROGRESS_ASC ->
            items.sortedWith(compareBy<WatchHistoryItem> { it.durationMs <= 0L }.thenBy { if (it.durationMs > 0L) it.lastPositionMs.toDouble() / it.durationMs.toDouble() else 0.0 }.thenByDescending { it.lastWatchedAt }.thenBy { it.videoId })
        WatchHistorySortOrder.OWNER_ASC -> {
            val keys = items.associate { it.videoId to normalizeForSearch(it.ownerName.trim()) }
            items.sortedWith(compareBy<WatchHistoryItem> { keys.getValue(it.videoId).isEmpty() }.thenBy { keys.getValue(it.videoId) }.thenByDescending { it.lastWatchedAt }.thenBy { it.videoId })
        }
        WatchHistorySortOrder.OWNER_DESC -> {
            val keys = items.associate { it.videoId to normalizeForSearch(it.ownerName.trim()) }
            items.sortedWith(compareBy<WatchHistoryItem> { keys.getValue(it.videoId).isEmpty() }.thenByDescending { keys.getValue(it.videoId) }.thenByDescending { it.lastWatchedAt }.thenBy { it.videoId })
        }
    }
}
