package com.github.stm7128.hycohyco.domain.model

import java.text.Normalizer
import java.util.Locale

/**
 * 端末視聴履歴の並び替え順。
 */
enum class WatchHistorySortOrder(val label: String) {
    WATCHED_AT_DESC("視聴日時: 新しい順"),
    WATCHED_AT_ASC("視聴日時: 古い順"),
    TITLE_ASC("タイトル: 昇順"),
    TITLE_DESC("タイトル: 降順"),
    DURATION_DESC("動画時間: 長い順"),
    DURATION_ASC("動画時間: 短い順"),
    PROGRESS_DESC("視聴進捗: 高い順"),
    PROGRESS_ASC("視聴進捗: 低い順"),
    OWNER_ASC("投稿者名: 昇順"),
    OWNER_DESC("投稿者名: 降順"),
}

/**
 * 端末視聴履歴の検索・並び替え条件。
 */
data class WatchHistoryQuery(
    val searchText: String = "",
    val sortOrder: WatchHistorySortOrder = WatchHistorySortOrder.WATCHED_AT_DESC,
) {
    val hasSearchText: Boolean get() = searchText.isNotBlank()
}

/**
 * 端末視聴履歴の検索・並び替えを純粋 Kotlin で実行するエンジン。
 */
object WatchHistoryQueryEngine {
    private val WHITESPACE_REGEX = Regex("\\s+")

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
    ): List<WatchHistoryItem> {
        if (items.isEmpty()) return emptyList()
        val tokens = tokenizeQuery(query.searchText)
        val filtered = if (tokens.isEmpty()) {
            items
        } else {
            items.filter { item -> matchesTokens(item, tokens) }
        }
        if (filtered.size <= 1) return filtered
        return sortItems(filtered, query.sortOrder)
    }

    private fun matchesTokens(item: WatchHistoryItem, tokens: List<String>): Boolean {
        val normTitle = normalizeForSearch(item.title)
        val normOwner = normalizeForSearch(item.ownerName)
        val normId = normalizeForSearch(item.videoId)
        for (token in tokens) {
            if (token !in normTitle && token !in normOwner && token !in normId) {
                return false
            }
        }
        return true
    }

    private fun sortItems(
        items: List<WatchHistoryItem>,
        sortOrder: WatchHistorySortOrder,
    ): List<WatchHistoryItem> {
        return when (sortOrder) {
            WatchHistorySortOrder.WATCHED_AT_DESC ->
                items.sortedWith(compareByDescending<WatchHistoryItem> { it.lastWatchedAt }.thenBy { it.videoId })
            WatchHistorySortOrder.WATCHED_AT_ASC ->
                items.sortedWith(compareBy<WatchHistoryItem> { it.lastWatchedAt }.thenBy { it.videoId })
            WatchHistorySortOrder.TITLE_ASC -> {
                val keys = items.associate { it.videoId to normalizeForSearch(it.title) }
                items.sortedWith(
                    compareBy<WatchHistoryItem> { keys.getValue(it.videoId) }
                        .thenByDescending { it.lastWatchedAt }
                        .thenBy { it.videoId }
                )
            }
            WatchHistorySortOrder.TITLE_DESC -> {
                val keys = items.associate { it.videoId to normalizeForSearch(it.title) }
                items.sortedWith(
                    compareByDescending<WatchHistoryItem> { keys.getValue(it.videoId) }
                        .thenByDescending { it.lastWatchedAt }
                        .thenBy { it.videoId }
                )
            }
            WatchHistorySortOrder.DURATION_DESC ->
                items.sortedWith(
                    compareBy<WatchHistoryItem> { it.durationMs <= 0L }
                        .thenByDescending { it.durationMs }
                        .thenByDescending { it.lastWatchedAt }
                        .thenBy { it.videoId }
                )
            WatchHistorySortOrder.DURATION_ASC ->
                items.sortedWith(
                    compareBy<WatchHistoryItem> { it.durationMs <= 0L }
                        .thenBy { it.durationMs }
                        .thenByDescending { it.lastWatchedAt }
                        .thenBy { it.videoId }
                )
            WatchHistorySortOrder.PROGRESS_DESC ->
                items.sortedWith(
                    compareBy<WatchHistoryItem> { it.durationMs <= 0L }
                        .thenByDescending { if (it.durationMs > 0L) it.lastPositionMs.toDouble() / it.durationMs.toDouble() else 0.0 }
                        .thenByDescending { it.lastWatchedAt }
                        .thenBy { it.videoId }
                )
            WatchHistorySortOrder.PROGRESS_ASC ->
                items.sortedWith(
                    compareBy<WatchHistoryItem> { it.durationMs <= 0L }
                        .thenBy { if (it.durationMs > 0L) it.lastPositionMs.toDouble() / it.durationMs.toDouble() else 0.0 }
                        .thenByDescending { it.lastWatchedAt }
                        .thenBy { it.videoId }
                )
            WatchHistorySortOrder.OWNER_ASC -> {
                val keys = items.associate { it.videoId to normalizeForSearch(it.ownerName.trim()) }
                items.sortedWith(
                    compareBy<WatchHistoryItem> { keys.getValue(it.videoId).isEmpty() }
                        .thenBy { keys.getValue(it.videoId) }
                        .thenByDescending { it.lastWatchedAt }
                        .thenBy { it.videoId }
                )
            }
            WatchHistorySortOrder.OWNER_DESC -> {
                val keys = items.associate { it.videoId to normalizeForSearch(it.ownerName.trim()) }
                items.sortedWith(
                    compareBy<WatchHistoryItem> { keys.getValue(it.videoId).isEmpty() }
                        .thenByDescending { keys.getValue(it.videoId) }
                        .thenByDescending { it.lastWatchedAt }
                        .thenBy { it.videoId }
                )
            }
        }
    }
}
