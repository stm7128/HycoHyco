# di

## Overview
アプリケーション全体で使用する DataStore、SQLite ヘルパー、HTTP クライアント、Repository、メディア／ダウンロード管理、および各 ViewModel の Koin DI モジュール定義を提供するパッケージ。

## Interface
- `[AppModule.kt:appModule]`: シングルトン群（各 DataStore・`WatchedTagPreferencesDataSource`・`AutoBackupPreferencesDataSource`・`AutoBackupExecutor`・`WorkManagerAutoBackupScheduler`・`DanmakuFontPreferencesDataSource`・`DanmakuFontStorage`・`DanmakuFontDownloader`・`DanmakuFontRegistry`・`HycoDatabaseHelper`・`DownloadDao`・`PlaybackStatsDao`・`PlaybackStatsStore`・`PlaybackStatsRecorder`・`BackupManager`・`CrashDiagnosticsStore`・`CrashDiagnosticsController`・共通 HTTP クライアント・`OfflineDownloader` / `OfflineDownloadManager` / `OfflinePlaybackResolver`・各 `Nico*ApiClient`・`GitHubReleaseApiClient`・`ApkUpdateDownloader`・`ApkInstallCoordinator`・`AppUpdateController`・`PlaybackSnapshotStore`・`NicoPlaybackManager`・`PlaybackCommandDispatcher`・`SleepTimerManager`・`AccountSessionTracker` および各 Repository 実装）を定義する Koin モジュール。
- `[PlaybackModule.kt:playbackModule]`: 再生キューと `MediaSession` 連携用の `PlaybackQueueBridge` シングルトンを提供する Koin モジュール。
- `[ViewModelModule.kt:viewModelModule]`: `MainViewModel`, `PlayerViewModel`, `SearchViewModel`, `HomeViewModel`, `LibraryViewModel`, `SettingsWatchHistorySyncViewModel`, `HomeTabEditorViewModel`, `SettingsCrashDiagnosticsViewModel`, `SettingsDanmakuFontViewModel`, `ShortsViewModel`, `PlaybackStatsViewModel` の Koin `viewModel` ファクトリを定義するモジュール（`PlayerViewModel`/`ShortsViewModel` には任意の `playbackStatsRecorder` を注入）。
- `[WatchHistorySyncModule.kt:watchHistorySyncModule]`: 視聴履歴同期用の `WatchHistorySyncStateDao`・`WatchHistorySyncRepository`・`SyncWatchHistoryUseCase`・`WorkManagerWatchHistorySyncScheduler`・`WatchHistoryAutoSyncCoordinator`（`bind WatchHistorySyncSettingsController::class`）を定義するモジュール。

## Invariants
- `[AppModule.kt:PREFERENCES_NAME]`: テーマ・プレイヤー・NG 設定の各 DataStore で単一の `"hycohyco_preferences"` インスタンスを共有し、認証情報のみ暗号化専用ストアへ隔離する。
- `[AppModule.kt:appModule]`: `HycoHttpClientProvider.sharedOkHttpClient` と `sharedKtorClient` を単一インスタンスとして全 API クライアントおよび `OfflineDownloader` に共有する。
- `[AppModule.kt:appModule]`: `PlayerViewModel` の `onCleared` ベストエフォート保存向けにプロセス寿命の `named("applicationIoScope")`（`SupervisorJob() + Dispatchers.IO`）を提供し、プロセス寿命の `SleepTimerManager` シングルトン生成直後に `manager.sleepTimerManager = timer` を設定して循環依存を回避する。単一の `PlaybackStatsRecorder` を `PlaybackStatsStore` と `applicationIoScope` から生成し、`NicoPlaybackManager` と `LibraryRepositoryImpl` の双方へ同じインスタンスを注入する。
- `[ViewModelModule.kt:viewModelModule]`: `PlayerViewModel`（`cloudLibraryRepository`, `sleepTimerManager`, `onClearedSaveScope`, `playbackQueueBridge`, `playbackStatsRecorder`）および `ShortsViewModel`（`cloudLibraryRepository`, `offlineDownloadManager`, `playbackQueueBridge`, `playbackStatsRecorder`）の任意依存に `getOrNull()` または明示登録モジュールを使用する。`HomeViewModel` の `watchedTagPreferences` は必須 `get()` で注入する。

## Side Effects
- `appModule` の初期化に伴い Jetpack DataStore `"hycohyco_preferences"` / 認証用 DataStore・`HycoDatabaseHelper`・`ExoPlayer`（`NicoPlaybackManager` 経由）が生成・初期化される。

## Verification
- Run: `./gradlew :app:assembleDebug`
- JVM 検証: [KoinModulesVerificationTest](../../../../../../../test/java/com/github/stm7128/hycohyco/di/KoinModulesVerificationTest.kt)（[KoinVerificationTestFakes](../../../../../../../test/java/com/github/stm7128/hycohyco/di/KoinVerificationTestFakes.kt) のテスト用偽装を利用、`playbackModule.verify()`・全 4 モジュールの定義/寿命/副バインド検査・独立コンテナでの純 Kotlin ラムダ実解決・欠落時の負のテスト）
- Android 検証: [KoinGraphAndroidTest](../../../../../../../androidTest/java/com/github/stm7128/hycohyco/di/KoinGraphAndroidTest.kt)（実 `HycoHycoApp` 上での Android 依存シングルトン・対象 9 ViewModel 生成と `ViewModelStore.clear()`；`viewModelModule` の定義総数は `SettingsDanmakuFontViewModel` / `PlaybackStatsViewModel` を含む全 11 ViewModel）。MediaController 試験と同様に、ExoPlayer を生成する `NicoPlaybackManager` はメインスレッドで解決する。
