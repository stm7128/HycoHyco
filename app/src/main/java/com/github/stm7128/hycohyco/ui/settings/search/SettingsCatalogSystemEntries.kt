package com.github.stm7128.hycohyco.ui.settings.search

/**
 * 設定カタログ後半（カテゴリ 9〜14: 視聴履歴の同期〜サポート）の定義。
 */
internal val settingsSystemCatalogEntries: List<SettingsSearchEntry> = listOf(
    // 9. 視聴履歴の同期
    catalogEntry(
        id = SettingId.WATCH_HISTORY_SYNC_NOW,
        category = SettingsCategoryId.WATCH_HISTORY_SYNC,
        title = "今すぐ同期",
        aliases = listOf("クラウド", "インポート", "取り込み", "同期", "手動同期"),
        condition = SettingCondition.WATCH_HISTORY_SYNC_LOGIN_REQUIRED,
    ),
    catalogEntry(
        id = SettingId.WATCH_HISTORY_AUTO_SYNC_INTERVAL,
        category = SettingsCategoryId.WATCH_HISTORY_SYNC,
        title = "自動同期・同期のタイミング",
        aliases = listOf("定期", "自動同期", "間隔", "スケジュール", "クラウド", "インポート"),
        condition = SettingCondition.WATCH_HISTORY_SYNC_LOGIN_REQUIRED,
    ),
    catalogEntry(
        id = SettingId.WATCH_HISTORY_SYNC_WIFI_ONLY,
        category = SettingsCategoryId.WATCH_HISTORY_SYNC,
        title = "Wi-Fi 接続時のみ",
        aliases = listOf("wifi", "無線", "通信量", "同期", "クラウド"),
        condition = SettingCondition.WATCH_HISTORY_SYNC_LOGIN_REQUIRED,
    ),
    catalogEntry(
        id = SettingId.WATCH_HISTORY_LAST_SYNC_AT,
        category = SettingsCategoryId.WATCH_HISTORY_SYNC,
        title = "最終成功日時",
        aliases = listOf("同期日時", "前回", "いつ", "最終同期"),
        condition = SettingCondition.WATCH_HISTORY_SYNC_LOGIN_REQUIRED,
    ),
    catalogEntry(
        id = SettingId.WATCH_HISTORY_SAVED_RESULT,
        category = SettingsCategoryId.WATCH_HISTORY_SYNC,
        title = "直近の保存済み結果",
        aliases = listOf("同期結果", "ステータス", "状態", "ログ"),
        condition = SettingCondition.WATCH_HISTORY_SYNC_LOGIN_REQUIRED,
    ),
    catalogEntry(
        id = SettingId.WATCH_HISTORY_CLEAR_IMPORTED,
        category = SettingsCategoryId.WATCH_HISTORY_SYNC,
        title = "このアカウントの取り込み履歴を削除",
        aliases = listOf("履歴削除", "取り込み削除", "クリア", "消去", "クラウド"),
        condition = SettingCondition.WATCH_HISTORY_SYNC_LOGIN_REQUIRED,
    ),

    // 10. データ管理・バックアップ
    catalogEntry(
        id = SettingId.BACKUP_EXPORT,
        category = SettingsCategoryId.BACKUP,
        title = "バックアップを書き出し (JSON)",
        aliases = listOf("JSON", "エクスポート", "保存", "引き継ぎ", "バックアップ"),
    ),
    catalogEntry(
        id = SettingId.BACKUP_IMPORT,
        category = SettingsCategoryId.BACKUP,
        title = "バックアップから復元 (JSON)",
        aliases = listOf("JSON", "インポート", "読み込み", "引き継ぎ", "リストア", "復元"),
    ),
    catalogEntry(
        id = SettingId.BACKUP_AUTO_FOLDER,
        category = SettingsCategoryId.BACKUP,
        title = "自動バックアップ保存先フォルダ",
        aliases = listOf("自動バックアップ", "フォルダ", "SAF", "保存先", "定期バックアップ"),
    ),
    catalogEntry(
        id = SettingId.BACKUP_AUTO_INTERVAL,
        category = SettingsCategoryId.BACKUP,
        title = "自動バックアップ間隔",
        aliases = listOf("自動バックアップ", "間隔", "毎日", "毎週", "定期", "スケジュール"),
    ),
    catalogEntry(
        id = SettingId.BACKUP_AUTO_GENERATIONS,
        category = SettingsCategoryId.BACKUP,
        title = "自動バックアップ保持世代数",
        aliases = listOf("自動バックアップ", "世代", "ローテーション", "件数", "保持"),
    ),
    catalogEntry(
        id = SettingId.BACKUP_AUTO_RUN_NOW,
        category = SettingsCategoryId.BACKUP,
        title = "今すぐ自動バックアップを実行",
        aliases = listOf("自動バックアップ", "今すぐ", "手動実行", "最終実行", "保存"),
    ),

    // 11. ストレージ
    catalogEntry(
        id = SettingId.STORAGE_OFFLINE_DOWNLOADS,
        category = SettingsCategoryId.STORAGE,
        title = "オフライン保存データ",
        aliases = listOf("容量", "ダウンロード", "保存容量", "使用量"),
    ),
    catalogEntry(
        id = SettingId.STORAGE_TEMPORARY_CACHE,
        category = SettingsCategoryId.STORAGE,
        title = "一時キャッシュ・メモリ",
        aliases = listOf("容量", "サムネイル", "メモリ", "一時ファイル", "キャッシュ"),
    ),
    catalogEntry(
        id = SettingId.STORAGE_CLEAR_CACHE,
        category = SettingsCategoryId.STORAGE,
        title = "キャッシュを削除",
        aliases = listOf("クリア", "削除", "掃除", "解放", "一時ファイル"),
    ),

    // 12. アプリ情報
    catalogEntry(
        id = SettingId.APP_INFO_NAME,
        category = SettingsCategoryId.APP_INFO,
        title = "アプリ名",
        aliases = listOf("HycoHyco", "ハイコハイコ", "名前"),
    ),
    catalogEntry(
        id = SettingId.APP_INFO_VERSION,
        category = SettingsCategoryId.APP_INFO,
        title = "バージョン",
        aliases = listOf("版", "バージョン情報", "リリース"),
    ),
    catalogEntry(
        id = SettingId.APP_INFO_DESIGN_SYSTEM,
        category = SettingsCategoryId.APP_INFO,
        title = "デザインシステム",
        aliases = listOf("HyperOS", "Miuix", "Material You", "Material 3", "UI"),
    ),
    catalogEntry(
        id = SettingId.APP_INFO_CRASH_DIAGNOSTICS,
        category = SettingsCategoryId.APP_INFO,
        title = "クラッシュ診断",
        aliases = listOf("クラッシュ", "診断", "例外", "エラー", "スタックトレース", "障害", "強制終了"),
    ),

    // 13. アップデート
    catalogEntry(
        id = SettingId.UPDATE_AUTO_CHECK,
        category = SettingsCategoryId.UPDATE,
        title = "起動時にアップデートを確認",
        aliases = listOf("更新", "自動更新", "自動確認", "起動時", "GitHub Releases"),
    ),
    catalogEntry(
        id = SettingId.UPDATE_CHECK_INTERVAL,
        category = SettingsCategoryId.UPDATE,
        title = "アップデート確認間隔",
        aliases = listOf("更新", "間隔", "頻度", "自動確認", "定期"),
        condition = SettingCondition.UPDATE_AUTO_CHECK_ENABLED,
    ),
    catalogEntry(
        id = SettingId.UPDATE_INSTALL_METHOD,
        category = SettingsCategoryId.UPDATE,
        title = "アップデート適用方式",
        aliases = listOf("更新", "インストーラー", "Shizuku", "Shevery", "InstallerX", "APK", "適用"),
    ),
    catalogEntry(
        id = SettingId.UPDATE_CHECK_NOW,
        category = SettingsCategoryId.UPDATE,
        title = "アップデートを確認",
        aliases = listOf("更新", "手動確認", "最新版", "チェック", "Releases"),
    ),
    catalogEntry(
        id = SettingId.UPDATE_CHANGELOG,
        category = SettingsCategoryId.UPDATE,
        title = "更新履歴を見る",
        aliases = listOf("更新履歴", "変更履歴", "changelog", "リリースノート", "Releases", "アップデート", "GitHub"),
    ),

    // 14. サポート・フィードバック
    catalogEntry(
        id = SettingId.SUPPORT_OPERATION_GUIDE,
        category = SettingsCategoryId.SUPPORT,
        title = "操作ガイド",
        aliases = listOf("使い方", "チュートリアル", "初めて", "操作方法", "ヘルプ", "ガイド", "アニメーション"),
    ),
    catalogEntry(
        id = SettingId.SUPPORT_BUG_REPORT,
        category = SettingsCategoryId.SUPPORT,
        title = "不具合を報告 (GitHub Issues)",
        aliases = listOf("バグ", "不具合", "問い合わせ", "報告", "Issues", "GitHub"),
    ),
    catalogEntry(
        id = SettingId.SUPPORT_FEATURE_REQUEST,
        category = SettingsCategoryId.SUPPORT,
        title = "機能要望・改善提案 (GitHub Issues)",
        aliases = listOf("要望", "改善", "提案", "新機能", "Issues", "GitHub"),
    ),
    catalogEntry(
        id = SettingId.SUPPORT_COPY_DIAGNOSTICS,
        category = SettingsCategoryId.SUPPORT,
        title = "報告用の環境情報をコピー",
        aliases = listOf("診断", "環境情報", "コピー", "クリップボード", "端末情報"),
    ),
    catalogEntry(
        id = SettingId.SUPPORT_OPEN_ISSUES,
        category = SettingsCategoryId.SUPPORT,
        title = "GitHub Issues 一覧を開く",
        aliases = listOf("Issues", "GitHub", "既知の不具合", "一覧", "問い合わせ"),
    ),
    catalogEntry(
        id = SettingId.SUPPORT_GITHUB_REPOSITORY,
        category = SettingsCategoryId.SUPPORT,
        title = "GitHub リポジトリを開く",
        aliases = listOf("GitHub", "リポジトリ", "ソースコード", "Releases", "repository"),
    ),
)
