# di

## Overview
Provides Koin dependency-injection module definitions that wire all data sources, SQLite helpers, HTTP clients, repositories, media managers, and ViewModels across the application.

## Interface
- `AppModule.kt:appModule` — シングルトン群（各 DataStore・`HycoDatabaseHelper`・`BackupManager`・`DownloadDao`・共通 HTTP クライアント・`OfflineDownloader` / `OfflineDownloadManager` / `OfflinePlaybackResolver`・各 `Nico*ApiClient`・`GitHubReleaseApiClient`・`ApkUpdateDownloader`・`ApkInstallCoordinator`・`AppUpdateController`・`PlaybackSnapshotStore`・`NicoPlaybackManager`・`PlaybackCommandDispatcher`・`SleepTimerManager` および各 Repository 実装）を定義する Koin モジュール。
- `ViewModelModule.kt:viewModelModule` — Koin `module` defining `viewModel` factories for `MainViewModel`, `PlayerViewModel`, `SearchViewModel`, `HomeViewModel`, `LibraryViewModel`, and `ShortsViewModel`.

## Invariants
- `AppModule.kt:PREFERENCES_NAME` binds a single `Context.dataStore` (`"hycohyco_preferences"`) instance across all preference data sources.
- `AppModule.kt:appModule` provides a single shared `OkHttpClient` (`HycoHttpClientProvider.sharedOkHttpClient`) and Ktor `HttpClient` (`HycoHttpClientProvider.sharedKtorClient`) reused by all API clients and `OfflineDownloader`.
- `AppModule.kt:appModule` provides `named("applicationIoScope")` (`SupervisorJob() + Dispatchers.IO`) for best-effort `onCleared` resume saves in `PlayerViewModel` after `viewModelScope` cancellation, and assigns `manager.sleepTimerManager = timer` upon constructing the process-lifetime `SleepTimerManager` singleton so playback management holds a back-reference without circular constructor dependencies.
- `ViewModelModule.kt:viewModelModule` uses `getOrNull()` for optional dependencies on `PlayerViewModel` (`cloudLibraryRepository`, `sleepTimerManager`, `onClearedSaveScope`) and `ShortsViewModel` (`cloudLibraryRepository`, `offlineDownloadManager`).

## Side Effects
- Initializing `appModule` creates/accesses the Jetpack DataStore file `"hycohyco_preferences"` and initializes `HycoDatabaseHelper` and `ExoPlayer` (via `NicoPlaybackManager`) on injection.

## Verification
- Run: `./gradlew :app:assembleDebug`
