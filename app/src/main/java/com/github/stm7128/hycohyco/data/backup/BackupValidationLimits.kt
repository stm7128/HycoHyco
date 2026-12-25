package com.github.stm7128.hycohyco.data.backup

import com.github.stm7128.hycohyco.data.api.isHostInDomain
import com.github.stm7128.hycohyco.data.api.parseHttpsUrl
import com.github.stm7128.hycohyco.domain.model.SearchHistoryItem
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject

/** バックアップ検証で使う上限値と、項目単位の検証ヘルパー。 */

internal const val MAX_BACKUP_BYTES = 16 * 1024 * 1024
internal const val MAX_BACKUP_RECORDS = 50_000
internal const val MAX_BACKUP_NG_ENTRIES = 2_000
internal const val MAX_BACKUP_THUMBNAIL_URL_LENGTH = 2_048
internal const val MAX_BACKUP_TITLE_LENGTH = 2_048
internal const val MAX_BACKUP_OWNER_LENGTH = 512
internal const val MAX_BACKUP_ID_LENGTH = 256
internal const val MAX_BACKUP_SEARCH_LENGTH = 2_048
internal const val MAX_BACKUP_NG_WORD_LENGTH = 512
internal const val MAX_BACKUP_NG_USER_ID_LENGTH = 256
internal const val MIN_BACKUP_DOUBLE_TAP_SEEK_SECONDS = 5
internal const val MAX_BACKUP_DOUBLE_TAP_SEEK_SECONDS = 60
internal const val MIN_BACKUP_NG_SCORE_THRESHOLD = -1_000_000
internal const val MAX_BACKUP_NG_SCORE_THRESHOLD = 1_000_000
internal const val MAX_BACKUP_HOME_TAB_ITEMS = 64
internal const val MAX_BACKUP_HOME_TAB_ID_LENGTH = 64

internal fun validateBackupThemeTabFields(theme: BackupThemeDto) {
    theme.homeTabOrder?.let { order ->
        require(order.size <= MAX_BACKUP_HOME_TAB_ITEMS) { "ホームタブ順序の項目数が上限を超えています" }
        require(order.all { it.length <= MAX_BACKUP_HOME_TAB_ID_LENGTH }) { "ホームタブ識別子が長すぎます" }
    }
    theme.hiddenHomeTabs?.let { hidden ->
        require(hidden.size <= MAX_BACKUP_HOME_TAB_ITEMS) { "非表示ホームタブの項目数が上限を超えています" }
        require(hidden.all { it.length <= MAX_BACKUP_HOME_TAB_ID_LENGTH }) { "非表示ホームタブ識別子が長すぎます" }
    }
}

// 動画長・再生位置の上限（7日）。通常の動画を切り捨てない広い範囲にする
internal const val MAX_BACKUP_DURATION_MS = 7L * 24 * 60 * 60 * 1_000

// タイムスタンプの上限（2100-01-01T00:00:00Z）
private const val MAX_BACKUP_TIMESTAMP_MS = 4_102_444_800_000L

internal fun validatedTimestamp(value: Long): Long = value.coerceIn(0L, MAX_BACKUP_TIMESTAMP_MS)

/** サムネイル URL は許可ドメイン配下の HTTPS（443番ポートのみ）だけを保持する。 */
internal fun validatedThumbnailUrl(value: String): String {
    if (value.isEmpty()) return value
    if (value.length > MAX_BACKUP_THUMBNAIL_URL_LENGTH) return ""
    val url = parseHttpsUrl(value) ?: return ""
    return value.takeIf {
        url.port == 443 && (isHostInDomain(url.host, "nicovideo.jp") || isHostInDomain(url.host, "nimg.jp"))
    } ?: ""
}

internal fun JsonObject.hasBackupSection(key: String): Boolean {
    val element = this[key] ?: return false
    return element !is JsonNull
}

internal fun encodeBackupForExport(
    json: Json,
    root: BackupRootDto,
    searchHistory: List<SearchHistoryItem>,
): ByteArray = encodeBackupForExportWithReport(json, root, searchHistory).first

internal fun encodeBackupForExportWithReport(
    json: Json,
    root: BackupRootDto,
    searchHistory: List<SearchHistoryItem>,
): Pair<ByteArray, PreparedBackupPayload> {
    val search = searchHistory.map { item ->
        BackupSearchHistoryDto(keyword = item.keyword, isPinned = item.isPinned, searchedAt = item.searchedAt)
    }
    return encodeValidatedBackupForExport(json, root.copy(searchHistory = search))
}
