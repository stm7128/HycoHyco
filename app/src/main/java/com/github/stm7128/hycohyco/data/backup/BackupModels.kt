package com.github.stm7128.hycohyco.data.backup

import com.github.stm7128.hycohyco.domain.model.PLAYBACK_STATS_UNKNOWN_HOUR
import kotlinx.serialization.Serializable

/**
 * HycoHyco 全データ一括バックアップ用ルート DTO
 */
@Serializable
data class BackupRootDto(
    /** バックアップフォーマットのバージョン */
    val version: Int = 1,
    /** エクスポート日時のミリ秒タイムスタンプ */
    val exportedAt: Long = System.currentTimeMillis(),
    /** テーマ・外観設定 */
    val themeSettings: BackupThemeDto = BackupThemeDto(),
    /** プレイヤー動作設定 */
    val playerSettings: BackupPlayerDto = BackupPlayerDto(),
    /** 弾幕表示設定 */
    val danmakuSettings: BackupDanmakuDto = BackupDanmakuDto(),
    /** コメント NG フィルター設定 */
    val ngConfig: BackupNgDto = BackupNgDto(),
    /** ローカルプレイリスト一覧 */
    val playlists: List<BackupPlaylistDto> = emptyList(),
    /** 視聴履歴一覧 */
    val watchHistory: List<BackupWatchHistoryDto> = emptyList(),
    /** 検索履歴・ピン留めタグ一覧 */
    val searchHistory: List<BackupSearchHistoryDto> = emptyList(),
    /** 日別再生統計一覧 */
    val playbackStats: List<BackupPlaybackStatsDto> = emptyList(),
    /** 視聴統計用の動画メタデータ一覧 */
    val playbackStatsVideoMeta: List<BackupPlaybackStatsVideoMetaDto> = emptyList(),
    /** タグウォッチ登録タグ一覧（旧バックアップ互換・省略可能） */
    val watchedTags: List<String> = emptyList(),
)

@Serializable
data class BackupThemeDto(
    val themeMode: String = "HYPER_OS",
    val darkThemeConfig: String = "FOLLOW_SYSTEM",
    val isDynamicColor: Boolean = true,
    val isAmoledBlack: Boolean = false,
    val isBlurEnabled: Boolean = true,
    val defaultHomeMode: String? = null,
    val homeTabOrder: List<String>? = null,
    val hiddenHomeTabs: List<String>? = null,
)

@Serializable
data class BackupPlayerDto(
    val gestureMode: String = "FULLSCREEN_ONLY",
    val isAutoplayEnabled: Boolean = true,
    val doubleTapSeekSeconds: Int = 10,
    val useNicovideoGay: Boolean = false,
    val defaultQualityWifi: String = "AUTO",
    val defaultQualityCellular: String = "P360",
    val coexistAudio: Boolean = false,
    val autoEnterPip: Boolean = true,
    val showShortsBottomTab: Boolean = true,
    val isResumePlaybackEnabled: Boolean = true,
)

@Serializable
data class BackupDanmakuDto(
    val isEnabled: Boolean = true,
    val alpha: Float = 0.90f,
    val scale: Float = 1.0f,
    val speedScale: Float = 1.0f,
    val areaMode: String = "ALL",
    val maxVisibleComments: Int = 0,
    val showFixedComments: Boolean = true,
)

@Serializable
data class BackupNgDto(
    val hide184Comments: Boolean = false,
    val minScoreThreshold: Int = -4800,
    val ngUserIds: List<String> = emptyList(),
    val ngWords: List<String> = emptyList(),
    val ngRegexPatterns: List<String> = emptyList(),
)

@Serializable
data class BackupPlaylistDto(
    val id: String = "",
    val title: String = "",
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val items: List<BackupPlaylistItemDto> = emptyList(),
)

@Serializable
data class BackupPlaylistItemDto(
    val videoId: String = "",
    val title: String = "",
    val thumbnailUrl: String = "",
    val durationMs: Long = 0L,
    val orderIndex: Int = 0,
    val addedAt: Long = 0L,
    val ownerName: String = "",
    val viewCounter: Int = 0,
    val commentCounter: Int = 0,
    val likeCounter: Int = 0,
    val mylistCounter: Int = 0,
)

@Serializable
data class BackupWatchHistoryDto(
    val videoId: String = "",
    val title: String = "",
    val thumbnailUrl: String = "",
    val durationMs: Long = 0L,
    val lastPositionMs: Long = 0L,
    val lastWatchedAt: Long = 0L,
    val ownerName: String = "",
    val viewCounter: Int = 0,
    val commentCounter: Int = 0,
    val likeCounter: Int = 0,
    val mylistCounter: Int = 0,
    val contentType: String = "UNKNOWN",
)

@Serializable
data class BackupSearchHistoryDto(
    val keyword: String = "",
    val isPinned: Boolean = false,
    val searchedAt: Long = 0L,
)

@Serializable
data class BackupPlaybackStatsDto(
    val watchDate: String = "",
    val videoId: String = "",
    val watchDurationMs: Long = 0L,
    val playCount: Int = 0,
    val watchHour: Int = PLAYBACK_STATS_UNKNOWN_HOUR,
)

/**
 * バックアップ書き出し結果サマリ
 */
data class BackupExportSummary(
    val exportedCount: Int,
    val excludedItemCount: Int = 0,
    val adjustedFieldCount: Int = 0,
    val exclusionReasons: List<String> = emptyList(),
)

/**
 * バックアップ復元結果サマリ
 */
data class BackupRestoreSummary(
    val playlistCount: Int,
    val watchHistoryCount: Int,
    val searchHistoryCount: Int,
    val ngWordCount: Int,
    val playbackStatsCount: Int = 0,
    val watchedTagCount: Int = 0,
    val excludedItemCount: Int = 0,
    val adjustedFieldCount: Int = 0,
    val exclusionReasons: List<String> = emptyList(),
    val notifyFailed: Boolean = false,
)

/**
 * バックアップ JSON に含まれるセクション、またはユーザーがインポート対象に選択したセクション群
 */
data class BackupImportSections(
    val themeSettings: Boolean = true,
    val playerSettings: Boolean = true,
    val danmakuSettings: Boolean = true,
    val ngConfig: Boolean = true,
    val watchedTags: Boolean = true,
    val playlists: Boolean = true,
    val watchHistory: Boolean = true,
    val searchHistory: Boolean = true,
    val playbackStats: Boolean = true,
) {
    val hasPreferenceSections: Boolean
        get() = themeSettings || playerSettings || danmakuSettings || ngConfig || watchedTags

    val hasLibrarySections: Boolean
        get() = playlists || watchHistory || searchHistory || playbackStats

    val hasAnySelected: Boolean
        get() = hasPreferenceSections || hasLibrarySections

    fun intersect(other: BackupImportSections): BackupImportSections = BackupImportSections(
        themeSettings = themeSettings && other.themeSettings,
        playerSettings = playerSettings && other.playerSettings,
        danmakuSettings = danmakuSettings && other.danmakuSettings,
        ngConfig = ngConfig && other.ngConfig,
        watchedTags = watchedTags && other.watchedTags,
        playlists = playlists && other.playlists,
        watchHistory = watchHistory && other.watchHistory,
        searchHistory = searchHistory && other.searchHistory,
        playbackStats = playbackStats && other.playbackStats,
    )

    companion object {
        val NONE = BackupImportSections(
            themeSettings = false,
            playerSettings = false,
            danmakuSettings = false,
            ngConfig = false,
            watchedTags = false,
            playlists = false,
            watchHistory = false,
            searchHistory = false,
            playbackStats = false,
        )
    }
}

/**
 * バックアップ検証時の除外・補正件数および理由サマリ
 */
data class BackupValidationReport(
    val excludedItemCount: Int = 0,
    val adjustedFieldCount: Int = 0,
    val exclusionReasons: List<String> = emptyList(),
)

/**
 * バックアップセクション別の検証結果保持モデル
 */
data class BackupSectionReports(
    val themeSettings: BackupValidationReport = BackupValidationReport(),
    val playerSettings: BackupValidationReport = BackupValidationReport(),
    val danmakuSettings: BackupValidationReport = BackupValidationReport(),
    val ngConfig: BackupValidationReport = BackupValidationReport(),
    val watchedTags: BackupValidationReport = BackupValidationReport(),
    val playlists: BackupValidationReport = BackupValidationReport(),
    val watchHistory: BackupValidationReport = BackupValidationReport(),
    val searchHistory: BackupValidationReport = BackupValidationReport(),
    val playbackStats: BackupValidationReport = BackupValidationReport(),
) {
    fun aggregateFor(sections: BackupImportSections): BackupValidationReport {
        val active = buildList {
            if (sections.themeSettings) add(themeSettings)
            if (sections.playerSettings) add(playerSettings)
            if (sections.danmakuSettings) add(danmakuSettings)
            if (sections.ngConfig) add(ngConfig)
            if (sections.watchedTags) add(watchedTags)
            if (sections.playlists) add(playlists)
            if (sections.watchHistory) add(watchHistory)
            if (sections.searchHistory) add(searchHistory)
            if (sections.playbackStats) add(playbackStats)
        }
        return BackupValidationReport(
            excludedItemCount = active.sumOf { it.excludedItemCount },
            adjustedFieldCount = active.sumOf { it.adjustedFieldCount },
            exclusionReasons = active.flatMap { it.exclusionReasons },
        )
    }
}

/**
 * バックアップ復元確認画面用の事前検証プレビュー
 */
data class BackupImportPreview(
    val playlistCount: Int,
    val watchHistoryCount: Int,
    val searchHistoryCount: Int,
    val ngWordCount: Int,
    val playbackStatsCount: Int = 0,
    val watchedTagCount: Int = 0,
    val excludedItemCount: Int = 0,
    val adjustedFieldCount: Int = 0,
    val exclusionReasons: List<String> = emptyList(),
    val presentSections: BackupImportSections = BackupImportSections(),
    val sectionReports: BackupSectionReports = BackupSectionReports(),
    internal val preparedPayload: Any? = null,
) {
    /** 選択中セクションのみを対象とした事前検証の除外・補正サマリを返す */
    fun validationReportFor(selectedSections: BackupImportSections): BackupValidationReport {
        val effective = presentSections.intersect(selectedSections)
        if (sectionReports == BackupSectionReports()) {
            return if (effective.hasAnySelected) {
                BackupValidationReport(excludedItemCount, adjustedFieldCount, exclusionReasons)
            } else {
                BackupValidationReport()
            }
        }
        return sectionReports.aggregateFor(effective)
    }
}
