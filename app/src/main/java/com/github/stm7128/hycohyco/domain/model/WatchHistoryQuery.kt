package com.github.stm7128.hycohyco.domain.model

import java.time.LocalDate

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

enum class WatchHistoryTypeFilter(val label: String) {
    ALL("すべて"),
    LONG("通常動画"),
    SHORT("ショート"),
}

enum class WatchHistoryProgressFilter(val label: String) {
    ALL("すべて"),
    IN_PROGRESS("視聴途中"),
    COMPLETED("視聴完了"),
}

enum class WatchHistoryDownloadFilter(val label: String) {
    ALL("すべて"),
    DOWNLOADED_ONLY("ダウンロード済みのみ"),
}

enum class WatchHistoryDateFilter(val label: String) {
    ALL("すべて"),
    TODAY("今日"),
    LAST_7_DAYS("過去7日"),
    LAST_30_DAYS("過去30日"),
    CUSTOM_RANGE("期間指定"),
}

enum class WatchHistoryOriginFilter(val label: String) {
    ALL("すべて"),
    LOCAL("端末"),
    CLOUD_IMPORTED("クラウドから取り込み"),
}

/**
 * 端末視聴履歴の検索・絞り込み・並び替え条件。
 */
data class WatchHistoryQuery(
    val searchText: String = "",
    val sortOrder: WatchHistorySortOrder = WatchHistorySortOrder.WATCHED_AT_DESC,
    val typeFilter: WatchHistoryTypeFilter = WatchHistoryTypeFilter.ALL,
    val progressFilter: WatchHistoryProgressFilter = WatchHistoryProgressFilter.ALL,
    val downloadFilter: WatchHistoryDownloadFilter = WatchHistoryDownloadFilter.ALL,
    val dateFilter: WatchHistoryDateFilter = WatchHistoryDateFilter.ALL,
    val customStartDate: LocalDate? = null,
    val customEndDate: LocalDate? = null,
    val originFilter: WatchHistoryOriginFilter = WatchHistoryOriginFilter.ALL,
) {
    val hasSearchText: Boolean get() = searchText.isNotBlank()

    val activeFilterCount: Int
        get() = listOf(
            typeFilter != WatchHistoryTypeFilter.ALL,
            progressFilter != WatchHistoryProgressFilter.ALL,
            downloadFilter != WatchHistoryDownloadFilter.ALL,
            dateFilter != WatchHistoryDateFilter.ALL,
            originFilter != WatchHistoryOriginFilter.ALL,
        ).count { it }

    val isFiltering: Boolean
        get() = hasSearchText || activeFilterCount > 0
}
