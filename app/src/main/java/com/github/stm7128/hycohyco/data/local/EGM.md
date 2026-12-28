# local

## Overview
Jetpack DataStore（Preferences）を用いたログインセッション・NG設定・プレイヤー/弾幕設定・テーマ設定の永続化データソース群を提供するパッケージ。ローカル SQLite データベース層（`./db/EGM.md`）をサブディレクトリに持つ。

## Interface
- `[AuthPreferencesDataSource.kt:AuthPreferencesDataSource]`: `SessionCipher` を介して暗号化専用ストア（`hycohyco_auth`）へ `userSession: Flow<UserSession>`・`saveSession()`・`clearSession()` を提供する。
- `[AuthSessionCipher.kt:SessionCipher]`, `[AuthSessionCipher.kt:SessionJsonCodec]`, `[AuthSessionCipher.kt:AndroidKeystoreSessionCipher]`: `kotlinx.serialization` JSON コーデックと Android Keystore（AES-256-GCM・`v1.<iv>.<ct>` 形式・テスト隔離用任意 `keyAlias` 指定可）で認証セッションを暗号化・復号する。
- `[AuthStoreMigration.kt:AuthStoreMigration]`: 旧一般設定 DataStore（`hycohyco_preferences`）から認証用 5 キー（`auth_*`）のみを暗号化専用ストアへ片道移行し、暗号化完了確定後に旧 5 キーのみ削除する `DataMigration<Preferences>`。
- `[NgPreferencesDataSource.kt:NgPreferencesDataSource]`: `ngConfig: Flow<CommentNgConfig>`, `saveNgConfig()`, `addNgUserId()`, `addNgWord()` を提供する。
- `[PlayerPreferencesDataSource.kt:PlayerPreferencesDataSource]`: `gestureMode`, `autoplayEnabled`, `doubleTapSeekSeconds`, `useNicovideoGay`, `defaultQualityWifi`, `defaultQualityCellular`, `coexistAudio`, `autoEnterPip`, `showShortsBottomTab`, `isResumePlaybackEnabled`, `sleepTimerCustomMinutes`, `danmakuSettings` の各 `Flow` および対応する `set*()` メソッドを提供する。
- `[DanmakuFontPreferencesDataSource.kt:DanmakuFontPreferencesDataSource]`: `config: Flow<DanmakuFontConfig>`、`setMode()`、`setCustomFileName()`、`clearCustomFileName()` を共有 `hycohyco_preferences` DataStore 上で提供する（バックアップ JSON 対象外）。
- `[DanmakuFontStorage.kt:DanmakuFontStorage]`: `filesDir/danmaku_fonts/noto/`・`custom/` の保存、SFNT マジックヘッダー＆`Typeface.createFromFile` 検証、単一/一括アトミック置換、上限 30 MB・拡張子（`.ttf`/`.otf`/`.ttc`）検証付き SAF 取込、容量集計、削除、`.tmp` 掃除を提供する。
- `[DanmakuFontDownloader.kt:DanmakuFontDownloader]`: 公式 `notofonts/noto-cjk`（`raw.githubusercontent.com` HTTPS 固定・単一ファイル上限 25 MB・`requestTimeoutMillis = INFINITE_TIMEOUT_MS` / `socketTimeoutMillis = 30_000L`）から 3 ファイルを Ktor で進捗通知付き取得し、全件検証後に一括置換する。キャンセル・失敗時は `.tmp` を削除し、`deleteNotoPackAndFallbackIfNeeded()` は `NOTO_COMPAT` 選択時に自動で `SYSTEM` へ戻す。
- `[AppUpdatePreferencesDataSource.kt:AppUpdatePreferencesDataSource]`: `auto_check_updates_enabled`・`update_check_interval`・`last_update_check_epoch_ms`・`ignored_update_tag`・`update_install_method` の `AppUpdatePreferencesState` を管理する。
- `[AutoBackupPreferencesDataSource.kt:AutoBackupPreferencesDataSource]`: `auto_backup_*` キーを共有 `hycohyco_preferences` DataStore 上で管理する（手動 JSON バックアップ対象外）。起動時の誤スケジュール解除を防ぐため `IOException` を伝播する `settingsStrict: Flow<AutoBackupSettings>` を公開する。
- `[WatchedTagPreferencesDataSource.kt:WatchedTagPreferencesDataSource]`: `watched_tags_json`（JSON 配列・最大 50 件）および `tag_watch_sort` を共有 `hycohyco_preferences` DataStore 上で提供する。
- `[ThemePreferencesDataSource.kt:ThemePreferencesDataSource]`: `themeSettings: Flow<ThemeSettings>`, `themeSettingsStrict: Flow<ThemeSettings>`, `homeTabLayout: Flow<HomeTabLayout>`, `setThemeMode()`, `setDarkThemeConfig()`, `setDynamicColor()`, `setAmoledBlack()`, `setBlurEnabled()`, `completeFirstLaunch()`, `setDefaultHomeMode()`, `loadHomeTabLayout()`, `saveHomeTabLayout()` を提供する。
- `[StorageCacheManager.kt:StorageCacheManager]`: IO 上で内部・外部の一時キャッシュ容量とオフライン保存合計を取得し、キャッシュ領域と指定のメモリキャッシュを削除する。ファイル走査時はリンクをたどらず、キャッシュルートディレクトリを保持する。
- [db](./db/EGM.md): ローカル SQLite データベース（`hycohyco_library.db`）のスキーマ定義・マイグレーション・DAO・バックアップ一括インポートを提供するサブパッケージ。

## Invariants
- `[AuthPreferencesDataSource.kt:userSession]`: DataStore 読み出し時および復号時（`GeneralSecurityException`, `ProviderException`, `SerializationException`, `IllegalArgumentException`, `IOException` 等、`CancellationException` を除くすべての例外）にクラッシュせず未ログイン状態 `UserSession()` へ安全にフォールバックする。
- `[AuthStoreMigration.kt:AuthStoreMigration]`: 一般設定を保持し、暗号化移行の書き込み確定後に `cleanUp()` で旧認証 5 キーを削除する。削除失敗は DataStore に返し、認証ストアの次回アクセスで削除だけを再試行する。移行済みマーカーで旧セッションの再取り込みを防ぐ。
- `[NgPreferencesDataSource.kt:ngConfig]`, `[PlayerPreferencesDataSource.kt:safeData]`, `[ThemePreferencesDataSource.kt:themeSettings]`: DataStore 読み出し時に `IOException` が発生した場合は `emptyPreferences()` を流して既定値へフォールバックし、それ以外の例外は再スローする。
- `[NgPreferencesDataSource.kt:ngConfig]`: 既定の `minScoreThreshold` は `-4800`（ニコニコ公式の共有 NG「中」準拠）、`hide184Comments` は `false` とし、NG正規表現は `domain/util/SafeNgRegex.kt` の共通検証を通して読み書きする。`addNgUserId()` / `addNgWord()` は空白文字列を無視する。
- `[PlayerPreferencesDataSource.kt:danmakuSettings]`, `[PlayerPreferencesDataSource.kt:setDanmakuSettings]`: 読み書き双方で `domain/model/DanmakuSettings.kt` の `normalizeDanmakuAlpha`（`0.1f..1.0f`）・`normalizeDanmakuScale` / `normalizeDanmakuSpeedScale`（`0.5f..2.0f`）でクランプする。全設定 Flow は `distinctUntilChanged()` を適用する。`ThemePreferencesDataSource` / `PlayerPreferencesDataSource` / `NgPreferencesDataSource` の `PreferencesKeys` は `internal` 公開し、バックアップ復元と単一ソースで共有する。
- `[PlayerPreferencesDataSource.kt:PlayerPreferencesDataSource]`: 初期値は `autoplayEnabled = true`, `doubleTapSeekSeconds = 10`, `useNicovideoGay = false`, `defaultQualityWifi = AUTO`, `defaultQualityCellular = P360`, `coexistAudio = false`, `autoEnterPip = true`, `showShortsBottomTab = true`, `isResumePlaybackEnabled = true`, `sleepTimerCustomMinutes = 20`（`1..180` クランプ）。
- `[ThemePreferencesDataSource.kt:themeSettings]`: 未設定または未知の Enum 名に対して `AppThemeMode.HYPER_OS` および `DarkThemeConfig.FOLLOW_SYSTEM` へフォールバックし、`isDynamicColor` / `isBlurEnabled` の既定値は `true`、`isAmoledBlack` / `isFirstLaunchCompleted` の既定値は `false` とする。ホーム上部タブ配置（`home_tab_order`, `home_tab_hidden`, `default_home_mode`）は同一スナップショットから `HomeTabLayout.resolveFromStorage` で導出し、専用 `[ThemePreferencesDataSource.kt:homeTabLayout]` と `[ThemePreferencesDataSource.kt:themeSettingsStrict]` は `IOException` を既定値で吸収せず伝播する。`completeFirstLaunch(themeMode)` は未完了時のみ `app_theme_mode` と `is_first_launch_completed = true` を単一 `edit` で保存し（他設定キーには触れず、完了済みから `false` へ戻さない）、`saveHomeTabLayout` は `expectedBaseLayout` 照合と正規化を単一 `edit` 内で実行する。

## Side Effects
- `[AuthPreferencesDataSource.kt:AuthPreferencesDataSource]`, `[AuthStoreMigration.kt:AuthStoreMigration]`, `[NgPreferencesDataSource.kt:NgPreferencesDataSource]`, `[PlayerPreferencesDataSource.kt:PlayerPreferencesDataSource]`, `[ThemePreferencesDataSource.kt:ThemePreferencesDataSource]`: `dataStore.edit` により暗号化認証 DataStore（`hycohyco_auth`）および一般設定 DataStore（`hycohyco_preferences`）へ設定・セッション値を永続化・削除する。両ストアは `backup_rules.xml` / `data_extraction_rules.xml` でバックアップと端末間転送から除外する。`[AndroidKeystoreSessionCipher]` は初回暗号化時に Android Keystore 鍵（`hycohyco_auth_session_v1`）を生成する。
- `[DanmakuFontStorage.kt:DanmakuFontStorage]`, `[DanmakuFontDownloader.kt:DanmakuFontDownloader]`, `[DanmakuFontPreferencesDataSource.kt:DanmakuFontPreferencesDataSource]`: 端末内 `filesDir/danmaku_fonts/` へのフォントファイル読み書き・削除、HTTPS 固定の公式 `notofonts/noto-cjk` ダウンロード、および `hycohyco_preferences` へのモード・カスタム表示名保存を行う。

## Verification
- Run: `./gradlew :app:assembleDebug`
