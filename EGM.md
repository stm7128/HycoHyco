# HycoHyco Blueprint

## System Overview
HycoHyco (`com.github.stm7128.hycohyco`) is a native Jetpack Compose + Media3 (ExoPlayer) + Ktor Android client for Niconico (`minSdk = 26`, `compileSdk = 36`, `targetSdk = 36`). The architecture follows Clean Architecture and Unidirectional Data Flow across `domain`, `data`, `player`, `ui`, `di`, and `util` packages under `:app`, featuring a dual HyperOS (`miuix`) / Material You (`material3`) design system, a zero-allocation 120fps danmaku Canvas engine, HLS/AES-128 offline playback caching, foreground background playback with PiP and HyperOS Super Island metadata, and a Glance home-screen widget.

## Subdirectories & System Boundaries
- `.github` / `doc` / `gradle` — Repository-level CI workflows, design/API documentation (`doc/`), and Gradle version catalog (`gradle/libs.versions.toml`) / wrapper (outside `:app` source).
- `app`: [./app/EGM.md](./app/EGM.md) — Android application Gradle module (`com.github.stm7128.hycohyco`) wrapping `app/src/main/java` source packages:
  - `di`: [./app/src/main/java/com/github/stm7128/hycohyco/di/EGM.md](./app/src/main/java/com/github/stm7128/hycohyco/di/EGM.md) — Koin singletons (`appModule`) and ViewModel graph (`viewModelModule`).
  - `domain`: [./app/src/main/java/com/github/stm7128/hycohyco/domain/EGM.md](./app/src/main/java/com/github/stm7128/hycohyco/domain/EGM.md) — Pure Kotlin models, comment command/URL parsers, NG filter, repository interfaces, and `OfflinePlaybackResolver`.
  - `data`: [./app/src/main/java/com/github/stm7128/hycohyco/data/EGM.md](./app/src/main/java/com/github/stm7128/hycohyco/data/EGM.md) — Ktor/OkHttp Niconico API clients, `@Serializable` DTOs, Preferences DataStore, SQLite `hycohyco_library.db`, SAF JSON backup, HLS offline downloader, and repository implementations.
  - `player`: [./app/src/main/java/com/github/stm7128/hycohyco/player/EGM.md](./app/src/main/java/com/github/stm7128/hycohyco/player/EGM.md) — `NicoPlaybackManager` (ExoPlayer), `SleepTimerManager`, 120fps danmaku renderer, gesture HUD/box, and `HycoPlaybackService`.
  - `ui`: [./app/src/main/java/com/github/stm7128/hycohyco/ui/EGM.md](./app/src/main/java/com/github/stm7128/hycohyco/ui/EGM.md) — `MainActivity`, `MainViewModel`, `HycoTheme`, and Compose feature packages (`home`, `search`, `library`, `player`, `shorts`, `user`, `series`, `settings`, `setup`, `widget`, `main`, `common`, `designsystem`).
  - `util`: [./app/src/main/java/com/github/stm7128/hycohyco/util/EGM.md](./app/src/main/java/com/github/stm7128/hycohyco/util/EGM.md) — `NetworkHelper` Wi-Fi/Ethernet connectivity check.

## Global Invariants
- Dependency direction largely targets `domain`: `data` implements `domain/repository` without UI/Compose dependencies and `di` wires implementations, while `player` references `ui` in `HycoPlaybackService` (`MainActivity`, `HycoWidgetUpdater`) and `ui` consumes `domain`, `player`, and specific `data` helpers (`PlayerPreferencesDataSource`, `NgPreferencesDataSource`, `OfflineDownloadManager`, `BackupManager`, `HycoHttpClientProvider`).
- `HycoHttpClientProvider` maintains one shared `OkHttpClient` and Ktor `HttpClient`; `WatchDataCache` coalesces concurrent Watch v3 fetches over a 15,000 ms TTL.
- Standard `ExoPlayer` surface attachment is mutually exclusive (`isSurfaceActive`) across `VideoPlayerSurface` and `FloatingMiniPlayer`, while `ShortPageContent` binds `PlayerView` only when `isCurrentSettled && uiState.errorMessage == null`; standard video playback and `ShortsViewModel` overlay playback are mutually exclusive.
- Ephemeral WebView authentication in `NicoWebLoginView` loads `https://account.nicovideo.jp/login?site=niconico` (without blocking navigation redirects in `WebViewClient`), scans Niconico domain cookies (`account.nicovideo.jp`, `nicovideo.jp`, `www.nicovideo.jp`, `nvapi.nicovideo.jp`, and `currentUrl`), and destroys WebView + clears cookies immediately after extracting `user_session`.
- Every Kotlin file under `app/src/main/java` must remain within 300 lines.

## Global Side Effects
- HTTPS network requests to Niconico Web APIs (`watch`, `domand`, `nvcomment`, `snapshot`, `nvapi`, `api.cas.nicovideo.jp`, `api.feed.nicovideo.jp`, `dic`) and HLS CDNs.
- Local persistence to Jetpack DataStore (`"hycohyco_preferences"`), SQLite (`hycohyco_library.db`), SAF document streams (JSON backup), and app download directories (`video.mp4`, `audio.m4a`, `.m3u8`, `comments.json`, `thumbnail.jpg`).
- Android platform side effects: `HycoPlaybackService` (`MEDIA_PLAYBACK` FGS, channel `hyco_playback_channel`), `OfflineDownloadService` (`DATA_SYNC` FGS, channel `hyco_download_channel`), HyperOS Super Island extras (`miui.focus.param.media`), PiP mode transitions, `View.keepScreenOn`, Activity orientation/brightness/volume mutations, and Glance widget DataStore updates.

## System Verification
- Run: `./gradlew :app:assembleDebug`
