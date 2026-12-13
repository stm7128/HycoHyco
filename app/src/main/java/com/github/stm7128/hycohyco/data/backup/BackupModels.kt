package com.github.stm7128.hycohyco.data.backup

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
)

@Serializable
data class BackupThemeDto(
    val themeMode: String = "HYPER_OS",
    val darkThemeConfig: String = "FOLLOW_SYSTEM",
    val isDynamicColor: Boolean = true,
    val isAmoledBlack: Boolean = false,
    val isBlurEnabled: Boolean = true,
    val defaultHomeMode: String? = null,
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
)

@Serializable
data class BackupNgDto(
    val hide184Comments: Boolean = false,
    val minScoreThreshold: Int = -1000,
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
)

@Serializable
data class BackupSearchHistoryDto(
    val keyword: String = "",
    val isPinned: Boolean = false,
    val searchedAt: Long = 0L,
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
    val playlists: Boolean = true,
    val watchHistory: Boolean = true,
    val searchHistory: Boolean = true,
) {
    val hasPreferenceSections: Boolean
        get() = themeSettings || playerSettings || danmakuSettings || ngConfig

    val hasLibrarySections: Boolean
        get() = playlists || watchHistory || searchHistory

    val hasAnySelected: Boolean
        get() = hasPreferenceSections || hasLibrarySections

    fun intersect(other: BackupImportSections): BackupImportSections = BackupImportSections(
        themeSettings = themeSettings && other.themeSettings,
        playerSettings = playerSettings && other.playerSettings,
        danmakuSettings = danmakuSettings && other.danmakuSettings,
        ngConfig = ngConfig && other.ngConfig,
        playlists = playlists && other.playlists,
        watchHistory = watchHistory && other.watchHistory,
        searchHistory = searchHistory && other.searchHistory,
    )

    companion object {
        val NONE = BackupImportSections(
            themeSettings = false,
            playerSettings = false,
            danmakuSettings = false,
            ngConfig = false,
            playlists = false,
            watchHistory = false,
            searchHistory = false,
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
    val excludedItemCount: Int = 0,
    val adjustedFieldCount: Int = 0,
    val exclusionReasons: List<String> = emptyList(),
    val presentSections: BackupImportSections = BackupImportSections(),
    internal val preparedPayload: Any? = null,
)

/**
 * 確認ダイアログに表示する変更／維持対象・マージ方針・復元件数・除外/補正内容メッセージを生成する
 */
fun buildBackupImportConfirmMessage(
    preview: BackupImportPreview,
    selectedSections: BackupImportSections = preview.presentSections,
): String = buildString {
    val effective = preview.presentSections.intersect(selectedSections)
    val updatedLabels = buildList {
        if (effective.themeSettings) add("テーマ設定（上書き）")
        if (effective.playerSettings) add("プレイヤー設定（上書き）")
        if (effective.danmakuSettings) add("弾幕設定（上書き）")
        if (effective.ngConfig) add("NG設定 ${preview.ngWordCount} 件（上書き）")
        if (effective.playlists) add("プレイリスト ${preview.playlistCount} 件（統合）")
        if (effective.watchHistory) add("視聴履歴 ${preview.watchHistoryCount} 件（統合）")
        if (effective.searchHistory) add("検索履歴 ${preview.searchHistoryCount} 件（統合）")
    }
    val preservedLabels = buildList {
        if (!effective.themeSettings) add("テーマ設定")
        if (!effective.playerSettings) add("プレイヤー設定")
        if (!effective.danmakuSettings) add("弾幕設定")
        if (!effective.ngConfig) add("NG設定")
        if (!effective.playlists) add("プレイリスト")
        if (!effective.watchHistory) add("視聴履歴")
        if (!effective.searchHistory) add("検索履歴")
    }

    appendLine("選択したバックアップファイルを復元します。")
    if (updatedLabels.isNotEmpty()) {
        appendLine("・変更・統合対象: ${updatedLabels.joinToString(" / ")}")
    } else {
        appendLine("・変更・統合対象: なし（1つ以上選択してください）")
    }
    if (preservedLabels.isNotEmpty()) {
        appendLine("・維持対象: ${preservedLabels.joinToString(" / ")}")
    }
    if (preview.excludedItemCount > 0 || preview.adjustedFieldCount > 0) {
        appendLine()
        append("事前の除外・補正: 除外 ${preview.excludedItemCount} 件 / 補正 ${preview.adjustedFieldCount} 件")
        if (preview.exclusionReasons.isNotEmpty()) {
            append(" (${preview.exclusionReasons.joinToString("/")})")
        }
    }
}
