package com.github.stm7128.hycohyco.domain.model

/**
 * アプリのデザインシステム（テーマ種別）
 */
enum class AppThemeMode {
    /** Xiaomi HyperOS デザインシステム (miuix) */
    HYPER_OS,

    /** Google Material You デザインシステム (Material 3 Dynamic Color) */
    MATERIAL_YOU
}

/**
 * ダークテーマ表示設定
 */
enum class DarkThemeConfig {
    /** システム設定に従う */
    FOLLOW_SYSTEM,

    /** 常にライトテーマ */
    LIGHT,

    /** 常にダークテーマ */
    DARK
}

/**
 * アプリのテーマ設定ドメインモデル
 *
 * @property themeMode 選択中のデザインシステム
 * @property darkThemeConfig ダークテーマ設定
 * @property isDynamicColor 壁紙連動ダイナミックカラー (Monet) を有効にするか
 * @property isAmoledBlack ダークモード時に完全な漆黒 (#000000) を適用するか
 * @property isBlurEnabled HyperOS モード時にトップ・ボトムバーへ API 33+ すりガラス効果を適用するか
 * @property isFirstLaunchCompleted 初回セットアップ（テーマ選択）が完了しているか
 * @property defaultHomeMode 起動時に最初に表示するホームタブ
 * @property homeTabOrder ホーム上部タブの並び順（非表示を含む全4タブ）
 * @property hiddenHomeTabs 非表示に設定されたホーム上部タブの集合
 */
data class ThemeSettings(
    val themeMode: AppThemeMode = AppThemeMode.HYPER_OS,
    val darkThemeConfig: DarkThemeConfig = DarkThemeConfig.FOLLOW_SYSTEM,
    val isDynamicColor: Boolean = true,
    val isAmoledBlack: Boolean = false,
    val isBlurEnabled: Boolean = true,
    val isFirstLaunchCompleted: Boolean = false,
    val defaultHomeMode: HomeMode = HomeMode.RANKING,
    val homeTabOrder: List<HomeMode> = HomeTabLayout.DEFAULT_ORDER,
    val hiddenHomeTabs: Set<HomeMode> = emptySet(),
) {
    /**
     * 実際に描画へ適用される Dynamic Color の有効状態。
     * HyperOS デザイン選択時はテーマの一貫性を保つため強制的にオフとなる。
     */
    val effectiveDynamicColor: Boolean
        get() = themeMode == AppThemeMode.MATERIAL_YOU && isDynamicColor

    /**
     * 並び順・非表示集合・起動先を正規化したホーム上部タブレイアウトを返す。
     */
    val homeTabLayout: HomeTabLayout
        get() = HomeTabLayout.resolve(
            orderedModes = homeTabOrder,
            hiddenModes = hiddenHomeTabs,
            defaultHomeMode = defaultHomeMode,
        )
}
