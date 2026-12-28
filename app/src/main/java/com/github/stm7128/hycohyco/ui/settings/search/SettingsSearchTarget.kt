package com.github.stm7128.hycohyco.ui.settings.search

/**
 * 設定画面の14カテゴリ（通常表示順）。
 */
enum class SettingsCategoryId(val title: String) {
    ACCOUNT("ニコニコアカウント"),
    THEME("外観・テーマ設定"),
    HOME("ホーム画面設定"),
    PLAYER("プレイヤー操作・再生設定"),
    QUALITY("デフォルト画質設定"),
    DANMAKU("弾幕・コメント表示設定"),
    NG_FILTER("コメント NG フィルター"),
    SHARE("共有設定"),
    WATCH_HISTORY_SYNC("視聴履歴の同期"),
    BACKUP("データ管理・バックアップ"),
    STORAGE("ストレージ"),
    APP_INFO("アプリ情報"),
    UPDATE("アップデート"),
    SUPPORT("サポート・フィードバック"),
}

/**
 * 検索および自動スクロール移動先の安定設定項目 ID（基本62項目）。
 * 列挙順を保存値や座標計算へ使ってはならない。
 */
enum class SettingId {
    // 1. ニコニコアカウント (2)
    ACCOUNT_CARD,
    PLAYBACK_STATS,

    // 2. 外観・テーマ設定 (5)
    THEME_MODE,
    DYNAMIC_COLOR,
    DARK_THEME_CONFIG,
    AMOLED_BLACK,
    CHROME_BLUR,

    // 3. ホーム画面設定 (3)
    HOME_TAB_LAYOUT,
    DEFAULT_HOME_MODE,
    SHOW_SHORTS_BOTTOM_TAB,

    // 4. プレイヤー操作・再生設定 (6)
    GESTURE_MODE,
    DOUBLE_TAP_SEEK_SECONDS,
    AUTOPLAY_ENABLED,
    RESUME_PLAYBACK_ENABLED,
    AUTO_ENTER_PIP,
    COEXIST_AUDIO,

    // 5. デフォルト画質設定 (2)
    DEFAULT_QUALITY_WIFI,
    DEFAULT_QUALITY_CELLULAR,

    // 6. 弾幕・コメント表示設定 (9)
    DANMAKU_ENABLED,
    DANMAKU_ALPHA,
    DANMAKU_FONT_SCALE,
    DANMAKU_SPEED_SCALE,
    DANMAKU_AREA_MODE,
    DANMAKU_MAX_VISIBLE_COMMENTS,
    DANMAKU_SHOW_FIXED_COMMENTS,
    DANMAKU_FONT,
    DANMAKU_PREVIEW,

    // 7. コメント NG フィルター (4)
    NG_HIDE_184,
    NG_SCORE_LEVEL,
    NG_WORDS,
    NG_USER_IDS,

    // 8. 共有設定 (1)
    USE_NICOVIDEO_GAY,

    // 9. 視聴履歴の同期 (6)
    WATCH_HISTORY_SYNC_NOW,
    WATCH_HISTORY_AUTO_SYNC_INTERVAL,
    WATCH_HISTORY_SYNC_WIFI_ONLY,
    WATCH_HISTORY_LAST_SYNC_AT,
    WATCH_HISTORY_SAVED_RESULT,
    WATCH_HISTORY_CLEAR_IMPORTED,

    // 10. データ管理・バックアップ (6)
    BACKUP_EXPORT,
    BACKUP_IMPORT,
    BACKUP_AUTO_FOLDER,
    BACKUP_AUTO_INTERVAL,
    BACKUP_AUTO_GENERATIONS,
    BACKUP_AUTO_RUN_NOW,

    // 11. ストレージ (3)
    STORAGE_OFFLINE_DOWNLOADS,
    STORAGE_TEMPORARY_CACHE,
    STORAGE_CLEAR_CACHE,

    // 12. アプリ情報 (4)
    APP_INFO_NAME,
    APP_INFO_VERSION,
    APP_INFO_DESIGN_SYSTEM,
    APP_INFO_CRASH_DIAGNOSTICS,

    // 13. アップデート (5)
    UPDATE_AUTO_CHECK,
    UPDATE_CHECK_INTERVAL,
    UPDATE_INSTALL_METHOD,
    UPDATE_CHECK_NOW,
    UPDATE_CHANGELOG,

    // 14. サポート・フィードバック (6)
    SUPPORT_OPERATION_GUIDE,
    SUPPORT_BUG_REPORT,
    SUPPORT_FEATURE_REQUEST,
    SUPPORT_COPY_DIAGNOSTICS,
    SUPPORT_OPEN_ISSUES,
    SUPPORT_GITHUB_REPOSITORY,
}

/**
 * 項目の表示・有効条件。
 */
enum class SettingCondition {
    NONE,
    MATERIAL_YOU_DYNAMIC_COLOR,
    MATERIAL_YOU_AMOLED,
    HYPER_OS_BLUR,
    WATCH_HISTORY_SYNC_LOGIN_REQUIRED,
    UPDATE_AUTO_CHECK_ENABLED,
}

/**
 * 検索結果から移動する際の型安全な安定ターゲット。
 */
sealed interface SettingsSearchTarget {
    val anchorKey: String

    data class Category(val id: SettingsCategoryId) : SettingsSearchTarget {
        override val anchorKey: String get() = "category:${id.name}"
    }

    data class Item(val id: SettingId) : SettingsSearchTarget {
        override val anchorKey: String get() = "item:${id.name}"
    }
}

/**
 * 静的公開文言のみで構成される設定検索カタログの1項目。
 */
data class SettingsSearchEntry(
    val id: SettingId,
    val categoryId: SettingsCategoryId,
    val title: String,
    val aliases: List<String> = emptyList(),
    val condition: SettingCondition = SettingCondition.NONE,
    val orderIndex: Int = 0,
) {
    val categoryTitle: String get() = categoryId.title
}
