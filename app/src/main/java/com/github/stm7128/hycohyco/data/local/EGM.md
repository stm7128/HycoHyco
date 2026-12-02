# local

## Overview
Jetpack DataStore（Preferences）を用いたログインセッション・NG設定・プレイヤー/弾幕設定・テーマ設定の永続化データソース群を提供するパッケージ。ローカル SQLite データベース層（`./db/EGM.md`）をサブディレクトリに持つ。

## Interface
- `[AuthPreferencesDataSource.kt:AuthPreferencesDataSource]`: `userSession: Flow<UserSession>`, `saveSession()`, `clearSession()` を提供する。
- `[NgPreferencesDataSource.kt:NgPreferencesDataSource]`: `ngConfig: Flow<CommentNgConfig>`, `saveNgConfig()`, `addNgUserId()`, `addNgWord()` を提供する。
- `[PlayerPreferencesDataSource.kt:PlayerPreferencesDataSource]`: `gestureMode`, `autoplayEnabled`, `doubleTapSeekSeconds`, `useNicovideoGay`, `defaultQualityWifi`, `defaultQualityCellular`, `coexistAudio`, `autoEnterPip`, `showShortsBottomTab`, `isResumePlaybackEnabled`, `danmakuSettings` の各 `Flow` および対応する `set*()` メソッドを提供する。
- `[ThemePreferencesDataSource.kt:ThemePreferencesDataSource]`: `themeSettings: Flow<ThemeSettings>`, `setThemeMode()`, `setDarkThemeConfig()`, `setDynamicColor()`, `setAmoledBlack()`, `setBlurEnabled()`, `setFirstLaunchCompleted()`, `setDefaultHomeMode()` を提供する。
- [db](./db/EGM.md): ローカル SQLite データベース（`hycohyco_library.db`）のスキーマ定義・マイグレーション・DAO・バックアップ一括インポートを提供するサブパッケージ。

## Invariants
- `[AuthPreferencesDataSource.kt:userSession]`, `[NgPreferencesDataSource.kt:ngConfig]`, `[PlayerPreferencesDataSource.kt:safeData]`, `[ThemePreferencesDataSource.kt:themeSettings]`: DataStore 読み出し時に `IOException` が発生した場合は `emptyPreferences()` を流して既定値へフォールバックし、それ以外の例外は再スローする。
- `[NgPreferencesDataSource.kt:ngConfig]`: 既定の `minScoreThreshold` は `-1000`、`hide184Comments` は `false` とし、不正な正規表現文字列は `runCatching { Regex(pattern) }.getOrNull()` でスキップする。`addNgUserId()` / `addNgWord()` は空白文字列を無視する。
- `[PlayerPreferencesDataSource.kt:danmakuSettings]`, `[PlayerPreferencesDataSource.kt:setDanmakuSettings]`: 読み書き双方で `alpha` を `0.1f..1.0f`、`scale` と `speedScale` を `0.5f..2.0f` にクランプする。全設定 Flow は `distinctUntilChanged()` を適用する。
- `[PlayerPreferencesDataSource.kt:PlayerPreferencesDataSource]`: 初期値は `autoplayEnabled = true`, `doubleTapSeekSeconds = 10`, `useNicovideoGay = false`, `defaultQualityWifi = AUTO`, `defaultQualityCellular = P360`, `coexistAudio = false`, `autoEnterPip = true`, `showShortsBottomTab = true`, `isResumePlaybackEnabled = true`。
- `[ThemePreferencesDataSource.kt:themeSettings]`: 未設定または未知の Enum 名に対して `AppThemeMode.HYPER_OS` および `DarkThemeConfig.FOLLOW_SYSTEM` へフォールバックし、`isDynamicColor` / `isBlurEnabled` の既定値は `true`、`isAmoledBlack` / `isFirstLaunchCompleted` の既定値は `false` とする。

## Side Effects
- `[AuthPreferencesDataSource.kt:AuthPreferencesDataSource]`, `[NgPreferencesDataSource.kt:NgPreferencesDataSource]`, `[PlayerPreferencesDataSource.kt:PlayerPreferencesDataSource]`, `[ThemePreferencesDataSource.kt:ThemePreferencesDataSource]`: `dataStore.edit` により端末ローカルの Preferences DataStore ファイルへ設定値を永続化・削除する。

## Verification
- Run: `./gradlew :app:assembleDebug`
