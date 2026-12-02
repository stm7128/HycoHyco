# ui/settings

## Overview
Settings feature UI managing Niconico account authentication (WebView login and cookie import), dual-theme and dark/AMOLED preferences, general player/home/sharing behavior, danmaku display settings, comment NG filters, default network video quality, JSON backup/restore, and app info.

## Interface
- `[SettingsScreen.kt:SettingsScreen]` - `AuthRepository`・`PlayerPreferencesDataSource`・`NgPreferencesDataSource` と常駐 `LoginSheet`・`HycoAnimatedOverlaySlot` 経由の `UserDetailSheet`・`QualitySelectorSheet`、および `HycoPreferenceSection` / `HycoArrowPreference` を配線する設定ルート画面。
- `[NicoAccountCard.kt:NicoAccountCard]` - ゲストログイン導線またはプロフィール／プレミアムバッジ・ログアウトを表示するアカウントカード（`wrapInCard` でグループカード内カスタムスロット切替対応）。
- `[LoginSheet.kt:LoginSheet]` - `HycoModalBottomSheet`（`visible: Boolean` 常駐契約）で `NicoWebLoginView`（WebView 認証）および `user_session` Cookie 手動貼付を切り替えるログインシート。
- `[NicoWebLoginView.kt:NicoWebLoginView]` - `user_session` Cookie を自動または手動トリガーで抽出する一時 WebView ラッパー。
- `[QualitySelectorSheet.kt:QualitySelectorSheet]` - `HycoModalBottomSheet`（`visible: Boolean` 常駐契約）で Wi-Fi / モバイル回線ごとの `QualityPreference` を選択するシート。
- `[SettingsThemeSection.kt:SettingsThemeSection]` - `HycoPreferenceSection`・`HycoSwitchPreference`・`HycoDropdownPreference` による `AppThemeMode` / Dynamic Color / `DarkThemeConfig` / AMOLED / クロームブラー (Blur) 設定セクション。
- `[SettingsGeneralSection.kt:SettingsGeneralSection]` - `HycoPreferenceSection`・`HycoDropdownPreference`・`HycoSwitchPreference` による初期ホームタブ・ショートタブ・ジェスチャー・スキップ秒数・再生挙動・`nicovideo.gay` 共有設定セクション。
- `[SettingsDanmakuSection.kt:SettingsDanmakuSection]` - `HycoSwitchPreference`・`HycoSliderPreference`・`HycoDropdownPreference` による弾幕設定セクション。
- `[SettingsNgFilterSection.kt:SettingsNgFilterSection]` - `HycoSwitchPreference`・`HycoDropdownPreference`・`HycoPreferenceDivider`・`NgTagEditorBlock` カスタムスロットによる NG フィルター管理セクション。
- `[SettingsBackupSection.kt:SettingsBackupSection]` - `HycoPreferenceSection(trailingAction)` と `HycoArrowPreference` による SAF JSON バックアップ入出力セクション。
- `[SettingsAppInfoSection.kt:SettingsAppInfoSection]` - `HycoInfoPreference` によるアプリ名・`PackageManager` バージョン・アクティブデザインシステム表示セクション。

## Invariants
- `[NicoWebLoginView.kt:NicoWebLoginView]` restricts WebView usage strictly to Niconico authentication (`https://account.nicovideo.jp/login?site=niconico`); upon extracting a valid `user_session` (neither blank nor `"deleted"`), it sets `hasExtracted = true`, destroys the `WebView`, and clears all cookies immediately (also enforced on `DisposableEffect` dispose).
- `[SettingsThemeSection.kt:SettingsThemeSection]` displays the Dynamic Color toggle only when `themeSettings.themeMode == AppThemeMode.MATERIAL_YOU`, displays the chrome blur toggle only when `themeSettings.themeMode == AppThemeMode.HYPER_OS` (disabled below API 33), and disables the AMOLED black switch when `themeSettings.darkThemeConfig == DarkThemeConfig.LIGHT`.
- `[SettingsNgFilterSection.kt:SettingsNgFilterSection]` trims and deduplicates NG words and NG user IDs before saving `CommentNgConfig`.
- `[SettingsDanmakuSection.kt:SettingsDanmakuSection]` stages opacity slider changes in `alphaDraft` and commits `DanmakuDisplaySettings` in `onValueChangeFinished`.

## Side Effects
- `[SettingsScreen.kt:SettingsScreen]` writes preferences asynchronously to `PlayerPreferencesDataSource` and `NgPreferencesDataSource`, and invokes `AuthRepository.logout()`.
- `[LoginSheet.kt:LoginSheet]` calls `AuthRepository.importSessionCookie` to verify and persist session credentials.
- `[NicoWebLoginView.kt:NicoWebLoginView]` loads remote authentication pages in `WebView` and mutates `android.webkit.CookieManager` (enables cookies during login and invokes `removeAllCookies(null)` on extraction/dispose).
- `[SettingsBackupSection.kt:SettingsBackupSection]` launches system SAF document pickers, reads/writes JSON files via `BackupManager.exportBackup` / `BackupManager.importBackup`, and displays `Toast` messages.
- `[SettingsAppInfoSection.kt:SettingsAppInfoSection]` queries Android `PackageManager.getPackageInfo`.

## Verification
- Run: `./gradlew :app:assembleDebug`
