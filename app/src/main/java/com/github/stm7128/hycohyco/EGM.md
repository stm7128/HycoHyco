# hycohyco

## Overview
Android アプリケーション `HycoHyco`（パッケージルート `com.github.stm7128.hycohyco`）のエントリーポイント `[HycoHycoApp.kt:HycoHycoApp]` を配置し、Clean Architecture 全レイヤー（`di`, `data`, `domain`, `player`, `ui`, `util`）を統括するパッケージ。

## Interface
- `[HycoHycoApp.kt:HycoHycoApp]`: `Application` サブクラス。`onCreate()` で `SafeLogConfig` を初期化し、Koin 起動前に `CrashDiagnosticsRuntime.install(this)` で最小クラッシュ診断ハンドラを登録した上で、`appModule`, `playbackModule`, `viewModelModule`, `watchHistorySyncModule` を用いて Koin を起動し、セッション切替時の診断記録破棄監視・`HycoWidgetUpdater.startObserving(...)`・`OfflineDownloadManager.recoverInterruptedDownloadsAsync()`・`DanmakuFontRegistry.initializeAsync(...)` を開始し、`applicationIoScope` 上で `danmakuFontStorage.cleanupTempFiles()` および `autoBackupScheduler.syncSchedule(autoBackupPrefs.settingsStrict.first())` を実行する。
- `./di/EGM.md`: Koin シングルトン（`appModule`, `playbackModule`）および ViewModel（`viewModelModule`）定義。
- `./data/EGM.md`: ニコニコ API クライアント、`@Serializable` DTO、DataStore・SQLite 永続化、SAF バックアップ、オフライン DL、Repository 実装群。
- `./domain/EGM.md`: 純粋 Kotlin ドメインモデル、NG フィルタ、コマンドパーサー、Repository 契約、セッションガード、オフライン解決 UseCase、URL・日時ユーティリティ。
- `./player/EGM.md`: Media3 ExoPlayer 再生管理、動画切替 `Transitioning` ガード、キュー連携、スリープタイマー、弾幕エンジン、ジェスチャー HUD、Foreground `MediaSessionService`。
- `./ui/EGM.md`: `MainActivity`、`MainViewModel`、デュアルデザインシステム（HyperOS / Material You）、メインナビゲーション、各画面／プレイヤー／ショート／設定／Glance ウィジェット。
- `./util/EGM.md`: ネットワーク判定、安全ログ出力、WebView Cookie 消去ヘルパー。

## Invariants
- `[HycoHycoApp.kt:HycoHycoApp.onCreate]`: プロセス起動時に 1 回だけ `Level.ERROR` ロガー付きで Koin（`appModule`, `playbackModule`, `viewModelModule`, `watchHistorySyncModule`）を起動する。クラッシュ診断ストア固有の初期化失敗は `UnavailableCrashDiagnosticsStore` へ隔離してアプリ起動を妨げず、無関係な Koin 定義不備は握り潰さない。
- レイヤー境界は `domain` を中心とし、`data` は `ui/Compose` に依存せず `domain/repository` を実装する。`di` が具象を結合し、`player` は `domain` に依存（`HycoPlaybackService` は通知遷移先としてのみ `MainActivity` を参照）、`ui` が `domain`・`player`・必要な `data` ヘルパー（設定 DataStore / `OfflineDownloadManager` / `BackupManager`）を調停する。

## Side Effects
- `[HycoHycoApp.kt:HycoHycoApp.onCreate]`: グローバル Koin DI コンテナ初期化、単一ワーカー Glance ウィジェット同期開始、起動時オフラインダウンロード復旧、弾幕互換フォントの非同期初期化・一時ファイル清掃、および `autoBackupPrefs.settingsStrict` に基づく `WorkManagerAutoBackupScheduler.syncSchedule`（`hyco_auto_backup_periodic`）を実行する。

## Verification
- Run: `./gradlew :app:assembleDebug`
