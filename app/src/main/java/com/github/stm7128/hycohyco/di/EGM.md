# di

## Overview
Provides Koin dependency-injection module definitions that wire all data sources, SQLite helpers, HTTP clients, repositories, media managers, and ViewModels across the application.

## Interface
- `AppModule.kt:appModule` — Koin `module` defining application-wide singletons (`DataStore<Preferences>`, `ThemePreferencesDataSource`, `NgPreferencesDataSource`, `PlayerPreferencesDataSource`, `AppUpdatePreferencesDataSource`, `AuthPreferencesDataSource`, `HycoDatabaseHelper`, `BackupManager`, `DownloadDao`, `OkHttpClient`, Ktor `HttpClient`, `OfflineDownloader`, `OfflineDownloadManager`, `OfflinePlaybackResolver`, all `Nico*ApiClient` instances, `GitHubReleaseApiClient`, `AppUpdateController`, `NicoPlaybackManager`, `SleepTimerManager`, and repository bindings for `DownloadRepository`, `LibraryRepository`, `ThemeRepository`, `InteractionRepository`, `AuthRepository`, `CloudLibraryRepository`, `VideoRepository`, `AppUpdateRepository`).
- `ViewModelModule.kt:viewModelModule` — Koin `module` defining `viewModel` factories for `MainViewModel`, `PlayerViewModel`, `SearchViewModel`, `HomeViewModel`, `LibraryViewModel`, and `ShortsViewModel`.

## Invariants
- `AppModule.kt:PREFERENCES_NAME` binds a single `Context.dataStore` (`"hycohyco_preferences"`) instance across all preference data sources.
- `AppModule.kt:appModule` provides a single shared `OkHttpClient` (`HycoHttpClientProvider.sharedOkHttpClient`) and Ktor `HttpClient` (`HycoHttpClientProvider.sharedKtorClient`) reused by all API clients and `OfflineDownloader`.
- `AppModule.kt:appModule` assigns `manager.sleepTimerManager = timer` upon constructing the `SleepTimerManager` singleton so playback management holds a back-reference without circular constructor dependencies.
- `ViewModelModule.kt:viewModelModule` uses `getOrNull()` for optional dependencies on `PlayerViewModel` (`cloudLibraryRepository`, `sleepTimerManager`) and `ShortsViewModel` (`cloudLibraryRepository`, `offlineDownloadManager`).

## Side Effects
- Initializing `appModule` creates/accesses the Jetpack DataStore file `"hycohyco_preferences"` and initializes `HycoDatabaseHelper` and `ExoPlayer` (via `NicoPlaybackManager`) on injection.

## Verification
- Run: `./gradlew :app:assembleDebug`
