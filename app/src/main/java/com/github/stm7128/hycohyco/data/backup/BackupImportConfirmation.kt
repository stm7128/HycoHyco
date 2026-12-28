package com.github.stm7128.hycohyco.data.backup

/**
 * バックアップ復元確認画面と確認テキスト生成で共有するセクション種別定義
 */
enum class BackupImportSectionKind(
    val label: String,
    val applyModeLabel: String,
    val compactModeLabel: String,
    val dividerAfter: Boolean = false,
) {
    THEME_SETTINGS("テーマ設定", "上書き", "上書き"),
    PLAYER_SETTINGS("プレイヤー設定", "上書き", "上書き"),
    DANMAKU_SETTINGS("弾幕設定", "上書き", "上書き"),
    NG_CONFIG("NG設定", "上書き", "上書き"),
    WATCHED_TAGS("ウォッチタグ", "上書き", "上書き", dividerAfter = true),
    PLAYLISTS("プレイリスト", "統合・同ID上書き", "統合"),
    WATCH_HISTORY("視聴履歴", "統合・同ID上書き", "統合"),
    SEARCH_HISTORY("検索履歴", "統合", "統合"),
    PLAYBACK_STATS("再生統計", "統合・大きい値を保持", "統合");

    fun isEnabledIn(sections: BackupImportSections): Boolean = when (this) {
        THEME_SETTINGS -> sections.themeSettings
        PLAYER_SETTINGS -> sections.playerSettings
        DANMAKU_SETTINGS -> sections.danmakuSettings
        NG_CONFIG -> sections.ngConfig
        WATCHED_TAGS -> sections.watchedTags
        PLAYLISTS -> sections.playlists
        WATCH_HISTORY -> sections.watchHistory
        SEARCH_HISTORY -> sections.searchHistory
        PLAYBACK_STATS -> sections.playbackStats
    }

    fun withSelectedIn(sections: BackupImportSections, selected: Boolean): BackupImportSections = when (this) {
        THEME_SETTINGS -> sections.copy(themeSettings = selected)
        PLAYER_SETTINGS -> sections.copy(playerSettings = selected)
        DANMAKU_SETTINGS -> sections.copy(danmakuSettings = selected)
        NG_CONFIG -> sections.copy(ngConfig = selected)
        WATCHED_TAGS -> sections.copy(watchedTags = selected)
        PLAYLISTS -> sections.copy(playlists = selected)
        WATCH_HISTORY -> sections.copy(watchHistory = selected)
        SEARCH_HISTORY -> sections.copy(searchHistory = selected)
        PLAYBACK_STATS -> sections.copy(playbackStats = selected)
    }

    fun countDetail(preview: BackupImportPreview): String? = when (this) {
        THEME_SETTINGS, PLAYER_SETTINGS, DANMAKU_SETTINGS -> null
        NG_CONFIG -> "NG項目 ${preview.ngWordCount} 件"
        WATCHED_TAGS -> "${preview.watchedTagCount} 件"
        PLAYLISTS -> "${preview.playlistCount} 件"
        WATCH_HISTORY -> "${preview.watchHistoryCount} 件"
        SEARCH_HISTORY -> "${preview.searchHistoryCount} 件"
        PLAYBACK_STATS -> "${preview.playbackStatsCount} 件"
    }
}

/**
 * 確認ダイアログとテキストサマリーの双方が参照するセクション別行表示モデル
 */
data class BackupImportConfirmRow(
    val kind: BackupImportSectionKind,
    val title: String,
    val detail: String,
    val countDetail: String?,
    val present: Boolean,
    val checked: Boolean,
) {
    val isActive: Boolean get() = present && checked
}

/**
 * バックアップ確認ダイアログ・テキスト双方向けの全 9 セクション行モデルを構築する
 */
fun buildBackupImportConfirmRows(
    preview: BackupImportPreview,
    selectedSections: BackupImportSections = preview.presentSections,
): List<BackupImportConfirmRow> = BackupImportSectionKind.entries.map { kind ->
    val present = kind.isEnabledIn(preview.presentSections)
    val checked = present && kind.isEnabledIn(selectedSections)
    val countText = kind.countDetail(preview)
    val detail = if (!present) {
        "未含有（維持）"
    } else {
        countText ?: "ファイルに含有"
    }
    BackupImportConfirmRow(
        kind = kind,
        title = "${kind.label}（${kind.applyModeLabel}）",
        detail = detail,
        countDetail = if (present) countText else null,
        present = present,
        checked = checked,
    )
}

/**
 * 選択中セクションだけを対象とした事前除外・補正注記文字列を返す（該当なし時は null）
 */
fun buildBackupImportValidationNotice(
    preview: BackupImportPreview,
    selectedSections: BackupImportSections = preview.presentSections,
): String? {
    val report = preview.validationReportFor(selectedSections)
    if (report.excludedItemCount <= 0 && report.adjustedFieldCount <= 0) return null
    val reasonText = if (report.exclusionReasons.isNotEmpty()) {
        " (${report.exclusionReasons.joinToString("/")})"
    } else {
        ""
    }
    return "事前の除外・補正: 除外 ${report.excludedItemCount} 件 / 補正 ${report.adjustedFieldCount} 件$reasonText"
}

/**
 * 確認画面行モデルから変更／維持対象・件数・除外/補正内容のテキストサマリーを生成する
 */
fun buildBackupImportConfirmMessage(
    preview: BackupImportPreview,
    selectedSections: BackupImportSections = preview.presentSections,
): String = buildString {
    val rows = buildBackupImportConfirmRows(preview, selectedSections)
    val updatedLabels = rows.filter { it.isActive }.map { row ->
        val countPart = row.countDetail?.let { " $it" }.orEmpty()
        "${row.kind.label}$countPart（${row.kind.compactModeLabel}）"
    }
    val preservedLabels = rows.filterNot { it.isActive }.map { it.kind.label }

    appendLine("選択したバックアップファイルを復元します。")
    if (updatedLabels.isNotEmpty()) {
        appendLine("・変更・統合対象: ${updatedLabels.joinToString(" / ")}")
    } else {
        appendLine("・変更・統合対象: なし（1つ以上選択してください）")
    }
    if (preservedLabels.isNotEmpty()) {
        appendLine("・維持対象: ${preservedLabels.joinToString(" / ")}")
    }
    buildBackupImportValidationNotice(preview, selectedSections)?.let { notice ->
        appendLine()
        append(notice)
    }
}

/** 有効な NG 登録総件数（NGワード・NGユーザーID・コンパイル済みNG正規表現の合計）を算出する */
fun countValidNgEntries(ngConfig: BackupNgDto, validRegexCount: Int): Int =
    ngConfig.ngWords.size + ngConfig.ngUserIds.size + validRegexCount

/** 事前検証済みペイロードから確認ダイアログおよび復元実行と共通のプレビューモデルを構築する */
internal fun buildBackupImportPreview(prepared: PreparedBackupPayload): BackupImportPreview {
    val root = prepared.root
    val previewReport = prepared.sectionReports.aggregateFor(prepared.presentSections)
    return BackupImportPreview(
        playlistCount = root.playlists.size,
        watchHistoryCount = root.watchHistory.size,
        searchHistoryCount = root.searchHistory.size,
        playbackStatsCount = root.playbackStats.size,
        watchedTagCount = root.watchedTags.size,
        ngWordCount = countValidNgEntries(root.ngConfig, prepared.compiledNgRegexes.size),
        excludedItemCount = previewReport.excludedItemCount,
        adjustedFieldCount = previewReport.adjustedFieldCount,
        exclusionReasons = previewReport.exclusionReasons,
        presentSections = prepared.presentSections,
        sectionReports = prepared.sectionReports,
        preparedPayload = prepared,
    )
}
