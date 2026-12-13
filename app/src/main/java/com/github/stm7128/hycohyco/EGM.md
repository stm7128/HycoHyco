# hycohyco

## Overview
Root Kotlin application package (`com.github.stm7128.hycohyco`) housing the Android `Application` bootstrapper (`HycoHycoApp`) and rolling up all Clean Architecture layers: DI (`di`), data (`data`), pure domain (`domain`), media/danmaku/gesture engine (`player`), Jetpack Compose presentation (`ui`), and platform helpers (`util`).

## Interface
- `HycoHycoApp.kt:HycoHycoApp` — `Application` subclass initializing Koin dependency injection in `onCreate()` with `appModule` and `viewModelModule` and starting `HycoWidgetUpdater.startObserving(...)`.
- `./data/EGM.md` — Niconico API clients, `@Serializable` DTOs, DataStore & SQLite persistence, SAF JSON backup, HLS offline downloader, and repository implementations.
- `./di/EGM.md` — Koin singleton (`appModule`) and ViewModel (`viewModelModule`) wiring definitions.
- `./domain/EGM.md` — Pure Kotlin domain models, NG filter, comment command parser, repository contracts, offline playback use case, and URL/date utilities.
- `./player/EGM.md` — Media3 ExoPlayer playback manager, sleep timer, 120fps danmaku layout/canvas engine, touch gesture HUD/container, and foreground `MediaSessionService`.
- `./ui/EGM.md` — `MainActivity`, `MainViewModel`, dual HyperOS/Material You design system, navigation shell, and all feature screens/players/widgets.
- `./util/EGM.md` — Android connectivity helper (`NetworkHelper`).

## Invariants
- `HycoHycoApp.kt:HycoHycoApp.onCreate` starts Koin once at process startup using `Level.ERROR` logging and both `appModule` and `viewModelModule`.
- Architecture dependencies center on `domain`: `data` implements `domain/repository` without depending on `ui/Compose` and `di` assembles concrete implementations, while `player` depends on `domain` (with `HycoPlaybackService` referencing `ui.MainActivity` as its `sessionActivity`) and `ui` coordinates `domain`, `player`, and select `data` helpers (`PlayerPreferencesDataSource`, `NgPreferencesDataSource`, `OfflineDownloadManager`, `BackupManager`, `HycoHttpClientProvider`).

## Side Effects
- `HycoHycoApp.kt:HycoHycoApp.onCreate` initializes the global Koin DI registry bound to `HycoHycoApp` application context and starts single-collector Glance widget state synchronization.

## Verification
- Run: `./gradlew :app:assembleDebug`
