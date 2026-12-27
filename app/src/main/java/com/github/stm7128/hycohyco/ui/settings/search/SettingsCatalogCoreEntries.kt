package com.github.stm7128.hycohyco.ui.settings.search

/**
 * 設定カタログ前半（カテゴリ 1〜8: アカウント〜共有設定）の定義。
 */
internal val settingsCoreCatalogEntries: List<SettingsSearchEntry> = listOf(
    // 1. ニコニコアカウント
    catalogEntry(
        id = SettingId.ACCOUNT_CARD,
        category = SettingsCategoryId.ACCOUNT,
        title = "アカウント",
        aliases = listOf("認証", "ログイン", "ログアウト", "プロフィール", "プレミアム", "Cookie", "クッキー"),
    ),
    catalogEntry(
        id = SettingId.PLAYBACK_STATS,
        category = SettingsCategoryId.ACCOUNT,
        title = "視聴統計・振り返り",
        aliases = listOf("統計", "ランキング", "振り返り", "視聴時間", "ジャンル", "タグ", "時間帯"),
    ),

    // 2. 外観・テーマ設定
    catalogEntry(
        id = SettingId.THEME_MODE,
        category = SettingsCategoryId.THEME,
        title = "HyperOS デザイン",
        aliases = listOf("Miuix", "Material You", "デザイン", "テーマ切替", "スタイル", "外観"),
    ),
    catalogEntry(
        id = SettingId.DYNAMIC_COLOR,
        category = SettingsCategoryId.THEME,
        title = "Dynamic Color (壁紙連動 Monet)",
        aliases = listOf("Monet", "壁紙", "ダイナミックカラー", "Material You", "色", "カラー"),
        condition = SettingCondition.MATERIAL_YOU_DYNAMIC_COLOR,
    ),
    catalogEntry(
        id = SettingId.DARK_THEME_CONFIG,
        category = SettingsCategoryId.THEME,
        title = "ダークモード",
        aliases = listOf("ライトテーマ", "システム設定", "外観", "暗い", "明るい"),
    ),
    catalogEntry(
        id = SettingId.AMOLED_BLACK,
        category = SettingsCategoryId.THEME,
        title = "AMOLED ピュアブラック",
        aliases = listOf("黒", "漆黒", "有機EL", "OLED", "真っ黒", "Material You"),
        condition = SettingCondition.MATERIAL_YOU_AMOLED,
    ),
    catalogEntry(
        id = SettingId.CHROME_BLUR,
        category = SettingsCategoryId.THEME,
        title = "クロームのすりガラス効果 (Blur)",
        aliases = listOf("ぼかし", "Blur", "ブラー", "半透明", "透過", "すりガラス", "HyperOS"),
        condition = SettingCondition.HYPER_OS_BLUR,
    ),

    // 3. ホーム画面設定
    catalogEntry(
        id = SettingId.HOME_TAB_LAYOUT,
        category = SettingsCategoryId.HOME,
        title = "ホームのタブを編集",
        aliases = listOf(
            "並べ替え", "並び替え", "非表示", "ホームタブ", "タブ編集",
            "表示切り替え", "タブ順", "おすすめ", "ランキング", "フォロー新着", "ショート",
        ),
    ),
    catalogEntry(
        id = SettingId.DEFAULT_HOME_MODE,
        category = SettingsCategoryId.HOME,
        title = "起動時の表示タブ",
        aliases = listOf("初期画面", "デフォルトタブ", "ホーム", "最初", "起動タブ"),
    ),
    catalogEntry(
        id = SettingId.SHOW_SHORTS_BOTTOM_TAB,
        category = SettingsCategoryId.HOME,
        title = "ボトムバーに「ショート」タブを表示",
        aliases = listOf("ショート", "ボトムバー", "ナビゲーションバー", "短い動画", "タブ表示"),
    ),

    // 4. プレイヤー操作・再生設定
    catalogEntry(
        id = SettingId.GESTURE_MODE,
        category = SettingsCategoryId.PLAYER,
        title = "スライド操作（音量・輝度）",
        aliases = listOf("音量", "輝度", "明るさ", "ジェスチャー", "スワイプ"),
    ),
    catalogEntry(
        id = SettingId.DOUBLE_TAP_SEEK_SECONDS,
        category = SettingsCategoryId.PLAYER,
        title = "ダブルタップのスキップ秒数",
        aliases = listOf("シーク", "早送り", "巻き戻し", "スキップ", "秒数", "ダブルタップ"),
    ),
    catalogEntry(
        id = SettingId.AUTOPLAY_ENABLED,
        category = SettingsCategoryId.PLAYER,
        title = "次の動画を自動再生",
        aliases = listOf("連続再生", "オートプレイ", "シリーズ", "自動再生"),
    ),
    catalogEntry(
        id = SettingId.RESUME_PLAYBACK_ENABLED,
        category = SettingsCategoryId.PLAYER,
        title = "前回の続きから再生",
        aliases = listOf("レジューム", "再開", "続きから", "再生位置"),
    ),
    catalogEntry(
        id = SettingId.AUTO_ENTER_PIP,
        category = SettingsCategoryId.PLAYER,
        title = "ホーム移動時に自動でPiP小窓化",
        aliases = listOf("小窓", "ピクチャーインピクチャー", "PiP", "バックグラウンド", "スーパー島"),
    ),
    catalogEntry(
        id = SettingId.COEXIST_AUDIO,
        category = SettingsCategoryId.PLAYER,
        title = "他アプリの音と同時再生",
        aliases = listOf("音声共存", "オーディオフォーカス", "バックグラウンド", "音楽", "ゲーム"),
    ),

    // 5. デフォルト画質設定
    catalogEntry(
        id = SettingId.DEFAULT_QUALITY_WIFI,
        category = SettingsCategoryId.QUALITY,
        title = "Wi-Fi 接続時の画質",
        aliases = listOf("wifi", "無線", "解像度", "画質", "最高画質"),
    ),
    catalogEntry(
        id = SettingId.DEFAULT_QUALITY_CELLULAR,
        category = SettingsCategoryId.QUALITY,
        title = "モバイルデータ通信時の画質",
        aliases = listOf("携帯回線", "通信量", "ギガ", "4G", "5G", "解像度", "画質", "モバイル"),
    ),

    // 6. 弾幕・コメント表示設定
    catalogEntry(
        id = SettingId.DANMAKU_ENABLED,
        category = SettingsCategoryId.DANMAKU,
        title = "動画上に弾幕を表示",
        aliases = listOf("コメント表示", "弾幕ON/OFF", "オーバーレイ", "コメント"),
    ),
    catalogEntry(
        id = SettingId.DANMAKU_ALPHA,
        category = SettingsCategoryId.DANMAKU,
        title = "弾幕の不透明度",
        aliases = listOf("透明度", "透け", "濃さ", "アルファ"),
    ),
    catalogEntry(
        id = SettingId.DANMAKU_FONT_SCALE,
        category = SettingsCategoryId.DANMAKU,
        title = "弾幕の文字サイズ",
        aliases = listOf("大きさ", "フォントサイズ", "文字の大きさ"),
    ),
    catalogEntry(
        id = SettingId.DANMAKU_SPEED_SCALE,
        category = SettingsCategoryId.DANMAKU,
        title = "流れる速度",
        aliases = listOf("速さ", "スピード", "弾幕速度"),
    ),
    catalogEntry(
        id = SettingId.DANMAKU_AREA_MODE,
        category = SettingsCategoryId.DANMAKU,
        title = "表示領域",
        aliases = listOf("範囲", "エリア", "字幕", "重ならない"),
    ),
    catalogEntry(
        id = SettingId.DANMAKU_MAX_VISIBLE_COMMENTS,
        category = SettingsCategoryId.DANMAKU,
        title = "同時表示数の上限",
        aliases = listOf("密度", "最大数", "重い", "制限", "上限", "同時表示"),
    ),
    catalogEntry(
        id = SettingId.DANMAKU_SHOW_FIXED_COMMENTS,
        category = SettingsCategoryId.DANMAKU,
        title = "固定コメント (上・下) を表示",
        aliases = listOf("ue", "shita", "固定", "字幕", "上", "下"),
    ),
    catalogEntry(
        id = SettingId.DANMAKU_FONT,
        category = SettingsCategoryId.DANMAKU,
        title = "コメントフォント（互換性）",
        aliases = listOf("フォント", "Noto", "明朝", "CA", "職人コメント", "互換性", "カスタムフォント", "ゴシック"),
    ),
    catalogEntry(
        id = SettingId.DANMAKU_PREVIEW,
        category = SettingsCategoryId.DANMAKU,
        title = "コメントアート・弾幕プレビュー",
        aliases = listOf("CA", "コメントアート", "プレビュー", "表示テスト", "弾幕テスト", "コマンド"),
    ),

    // 7. コメント NG フィルター
    catalogEntry(
        id = SettingId.NG_HIDE_184,
        category = SettingsCategoryId.NG_FILTER,
        title = "184 (匿名) コメントを非表示",
        aliases = listOf("184", "匿名", "いやよ", "NG"),
    ),
    catalogEntry(
        id = SettingId.NG_SCORE_LEVEL,
        category = SettingsCategoryId.NG_FILTER,
        title = "荒らし対策（NG共有レベル）",
        aliases = listOf("NG共有", "スコア", "荒らし", "低評価", "閾値", "NG"),
    ),
    catalogEntry(
        id = SettingId.NG_WORDS,
        category = SettingsCategoryId.NG_FILTER,
        title = "NG ワード",
        aliases = listOf("ミュート", "ブロック", "禁止ワード", "正規表現", "ワード", "NG"),
    ),
    catalogEntry(
        id = SettingId.NG_USER_IDS,
        category = SettingsCategoryId.NG_FILTER,
        title = "NG ユーザー ID",
        aliases = listOf("ブロック", "ミュート", "NGユーザー", "投稿者", "ユーザーID", "NG"),
    ),

    // 8. 共有設定
    catalogEntry(
        id = SettingId.USE_NICOVIDEO_GAY,
        category = SettingsCategoryId.SHARE,
        title = "共有URLを nicovideo.gay に置換",
        aliases = listOf("リンク", "nicovideo.gay", "Discord", "Twitter", "X", "埋め込み", "シェア"),
    ),
)

internal fun catalogEntry(
    id: SettingId,
    category: SettingsCategoryId,
    title: String,
    aliases: List<String>,
    condition: SettingCondition = SettingCondition.NONE,
): SettingsSearchEntry = SettingsSearchEntry(
    id = id,
    categoryId = category,
    title = title,
    aliases = aliases,
    condition = condition,
)
