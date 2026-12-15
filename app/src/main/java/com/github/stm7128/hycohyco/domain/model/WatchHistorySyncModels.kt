package com.github.stm7128.hycohyco.domain.model

/**
 * アカウント別に端末へ取り込んだクラウド視聴履歴レコード。
 */
data class ImportedWatchHistoryRecord(
    val accountId: Long,
    val videoId: String,
    val title: String,
    val thumbnailUrl: String,
    val durationMs: Long,
    val lastPositionMs: Long,
    val hasPlaybackPosition: Boolean,
    val lastWatchedAt: Long,
    val ownerName: String = "",
    val ownerId: String = "",
    val contentType: WatchHistoryContentType = WatchHistoryContentType.UNKNOWN,
    val viewCounter: Int = 0,
    val commentCounter: Int = 0,
    val likeCounter: Int = 0,
    val mylistCounter: Int = 0,
    val importedAt: Long = 0L,
)

/**
 * 視聴履歴の自動同期間隔。
 */
enum class WatchHistorySyncInterval(val label: String) {
    OFF("オフ"),
    ON_LAUNCH("アプリ起動時"),
    EVERY_1H("1時間ごと"),
    EVERY_6H("6時間ごと"),
    EVERY_12H("12時間ごと"),
    EVERY_24H("24時間ごと");

    companion object {
        fun fromName(raw: String?): WatchHistorySyncInterval =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: OFF
    }
}

/**
 * 直近の視聴履歴同期結果ステータス。
 */
enum class WatchHistorySyncStatus {
    NEVER,
    SUCCESS,
    PARTIAL,
    FAILED,
    CANCELLED;

    companion object {
        fun fromName(raw: String?): WatchHistorySyncStatus =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: NEVER
    }
}

/**
 * アカウント別の視聴履歴同期状態・設定。
 */
data class WatchHistorySyncState(
    val accountId: Long,
    val lastSyncSuccessAt: Long = 0L,
    val lastSyncedViewedAt: Long = 0L,
    val lastSyncStatus: WatchHistorySyncStatus = WatchHistorySyncStatus.NEVER,
    val lastSyncMessage: String = "",
    val lastSyncAddedCount: Int = 0,
    val lastSyncUpdatedCount: Int = 0,
    val lastSyncUnchangedCount: Int = 0,
    val lastSyncExcludedCount: Int = 0,
    val autoSyncInterval: WatchHistorySyncInterval = WatchHistorySyncInterval.OFF,
    val wifiOnly: Boolean = true,
    val initialImportCompleted: Boolean = false,
    val clearCutoffAt: Long = 0L,
)

/**
 * 視聴履歴同期の起動契機。
 */
enum class WatchHistorySyncTrigger {
    MANUAL_IMPORT,
    MANUAL_SYNC,
    ON_LAUNCH,
    PERIODIC,
}

/**
 * 実行中の視聴履歴同期の進捗状態。
 */
data class WatchHistorySyncProgress(
    val isRunning: Boolean = false,
    val trigger: WatchHistorySyncTrigger? = null,
    val pagesFetched: Int = 0,
    val itemsReceived: Int = 0,
    val accountId: Long? = null,
    val sessionGeneration: Long? = null,
    val runId: Long? = null,
)

/**
 * 視聴履歴同期の停止・失敗理由（Worker 再試行判定および UI 表示用）。
 */
enum class WatchHistorySyncFailureReason {
    ALREADY_RUNNING,
    WIFI_REQUIRED,
    AUTH_REQUIRED,
    RATE_LIMITED,
    TRANSIENT_ERROR,
    INVALID_RESPONSE_OR_CURSOR,
    LIMIT_REACHED,
    CONDITION_INVALIDATED,
    SESSION_MISMATCH,
    CANCELLED_BY_USER,
}

/**
 * 視聴履歴同期の実行結果サマリ。
 */
data class WatchHistorySyncSummary(
    val status: WatchHistorySyncStatus,
    val addedCount: Int = 0,
    val updatedCount: Int = 0,
    val unchangedCount: Int = 0,
    val excludedCount: Int = 0,
    val duplicateCount: Int = 0,
    val suppressedByTombstoneCount: Int = 0,
    val message: String = "",
    val requiresRelogin: Boolean = false,
    val retryAfterSeconds: Long? = null,
    val failureReason: WatchHistorySyncFailureReason? = null,
)
