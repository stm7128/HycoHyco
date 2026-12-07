# ui/settings

## Overview
ニコニコアカウント認証（一時 WebView ログイン／Cookie 手動入力）、デュアルテーマ・ダーク・AMOLED 設定、プレイヤー／ホーム／共有の基本挙動、弾幕表示、NG フィルター、回線別既定画質、JSON バックアップ／復元、アプリ情報を管理する設定画面 UI。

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
- `[NicoWebLoginView.kt:NicoWebLoginView]` は `https://account.nicovideo.jp/login?site=niconico` 用一時 WebView として `allowFileAccess = false`・`allowContentAccess = false` を設定し、`shouldOverrideUrlLoading` で `http`/`https` 以外の遷移を遮断する。空・`"deleted"` 以外の有効な `user_session` 抽出直後および `DisposableEffect` 破棄時は、`destroyLoginView()` により WebView 破棄・キャッシュ削除（`clearCache(true)`）・`clearWebLoginCookies()` を即座に実行し、トークンや URL の `Log.d` 出力を行わない。
- `[SettingsThemeSection.kt:SettingsThemeSection]` は `themeMode == AppThemeMode.MATERIAL_YOU` 時のみ Dynamic Color トグルを、`themeMode == AppThemeMode.HYPER_OS` 時のみクロームブラー トグル（API 33 未満は無効化）を表示し、`DarkThemeConfig.LIGHT` 時は AMOLED 黒スイッチを無効化する。
- `[SettingsNgFilterSection.kt:SettingsNgFilterSection]` は NG ワード・NG ユーザー ID をトリム＆重複排除してから `CommentNgConfig` へ保存する。
- `[SettingsDanmakuSection.kt:SettingsDanmakuSection]` は不透明度スライダー変更を `alphaDraft` に保持し、`onValueChangeFinished` で `DanmakuDisplaySettings` を確定保存する。

## Side Effects
- `[SettingsScreen.kt:SettingsScreen]` は `PlayerPreferencesDataSource`・`NgPreferencesDataSource` へ非同期保存し、`AuthRepository.logout()` を呼び出す。
- `[LoginSheet.kt:LoginSheet]` は `AuthRepository.importSessionCookie` を呼び出してセッション検証と暗号化保存を実行する。
- `[NicoWebLoginView.kt:NicoWebLoginView]` は `WebView` 上で認証ページを読み込み、`CookieManager` 有効化および抽出・破棄時の `clearWebLoginCookies()` 呼び出しを行う。
- `[SettingsBackupSection.kt:SettingsBackupSection]` は SAF ドキュメントピッカーを起動して `BackupManager.exportBackup` / `importBackup` と `Toast` 表示を行う。
- `[SettingsAppInfoSection.kt:SettingsAppInfoSection]` は `PackageManager.getPackageInfo` を参照する。

## Verification
- Run: `./gradlew :app:assembleDebug`
