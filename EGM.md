# HycoHyco Blueprint

## System Overview
HycoHyco (`com.github.stm7128.hycohyco`) は、`domain`・`data`・`player`・`ui`・`di`・`util` の Clean Architecture + Unidirectional Data Flow で構成される Jetpack Compose + Media3 (ExoPlayer) + Ktor 製のネイティブニコニコ動画 Android クライアント（`minSdk = 26`, `compileSdk = 37.1`, `targetSdk = 37`）です。HyperOS (`miuix`) と Material You (`material3`) のデュアルデザインシステム、ゼロアロケーション 120fps 弾幕 Canvas エンジン、HLS/AES-128 オフライン再生、PiP／HyperOS スーパー島連携バックグラウンド再生、Glance ホーム画面ウィジェットを備えます。

## Subdirectories & System Boundaries
- `.github` / `doc` / `gradle` — CI ワークフロー、設計・API ドキュメント（`doc/`）、および Gradle バージョンカタログ（`gradle/libs.versions.toml`）／ラッパー（`:app` ソース外）。
- `app`: [./app/EGM.md](./app/EGM.md) — Android アプリケーション Gradle モジュール（`com.github.stm7128.hycohyco`）：
  - `di`: [./app/src/main/java/com/github/stm7128/hycohyco/di/EGM.md](./app/src/main/java/com/github/stm7128/hycohyco/di/EGM.md) — Koin シングルトン（`appModule`）と ViewModel グラフ（`viewModelModule`）。
  - `domain`: [./app/src/main/java/com/github/stm7128/hycohyco/domain/EGM.md](./app/src/main/java/com/github/stm7128/hycohyco/domain/EGM.md) — 純粋 Kotlin モデル、コメントコマンド／URL パーサー、NG フィルター、Repository 契約、および `OfflinePlaybackResolver`。
  - `data`: [./app/src/main/java/com/github/stm7128/hycohyco/data/EGM.md](./app/src/main/java/com/github/stm7128/hycohyco/data/EGM.md) — Ktor/OkHttp ニコニコ API クライアント、`@Serializable` DTO、設定／暗号化認証 DataStore、SQLite `hycohyco_library.db`、SAF JSON バックアップ、HLS オフライン保存、Repository 実装。
  - `player`: [./app/src/main/java/com/github/stm7128/hycohyco/player/EGM.md](./app/src/main/java/com/github/stm7128/hycohyco/player/EGM.md) — `NicoPlaybackManager`（ExoPlayer）、`SleepTimerManager`、120fps 弾幕レンダラー、ジェスチャー HUD/Box、`HycoPlaybackService`。
  - `ui`: [./app/src/main/java/com/github/stm7128/hycohyco/ui/EGM.md](./app/src/main/java/com/github/stm7128/hycohyco/ui/EGM.md) — `MainActivity`、`MainViewModel`、`HycoTheme`、および各機能 UI パッケージ（`home`, `search`, `library`, `player`, `shorts`, `user`, `series`, `settings`, `setup`, `widget`, `main`, `common`, `designsystem`）。
  - `util`: [./app/src/main/java/com/github/stm7128/hycohyco/util/EGM.md](./app/src/main/java/com/github/stm7128/hycohyco/util/EGM.md) — `NetworkHelper`（Wi-Fi/有線判定）および `WebLoginCookies`（Cookie 消去）。

## Global Invariants
- 依存方向は原則として `domain` に向かい、`data` は UI/Compose 非依存で `domain/repository` を実装する。`player` 層内の `HycoPlaybackService` のみが通知タップ遷移先として `ui.MainActivity` を参照し、ウィジェット状態同期は `HycoHycoApp.onCreate()` が `PlaybackSnapshotStore` を購読して `HycoWidgetUpdater` を起動する。
- `HycoHttpClientProvider` が単一の `OkHttpClient` / Ktor `HttpClient` を維持し、`WatchDataCache` が 15,000 ms TTL で Watch v3 同時取得を集約する。
- `AppModule` のプロセス寿命 `single` である `NicoPlaybackManager` と `SleepTimerManager` は相互接続（`manager.sleepTimerManager = timer`）で単曲リピート終端と再生停止寿命を共有し、`PlayerViewModel.onCleared()` 時のレジューム保存は `applicationIoScope` へ委譲するベストエフォート更新とし例外時は `safeLogW` で記録してクラッシュさせない。
- 通常 `ExoPlayer` の Surface 接続は `isSurfaceActive` により `VideoPlayerSurface` と `FloatingMiniPlayer` 間で排他制御され、`ShortPageContent` は `isCurrentSettled && uiState.errorMessage == null` 時のみ `PlayerView` を接続する。通常動画と `ShortsViewModel` の再生は常に排他。
- `NicoWebLoginView` の一時 WebView 認証は `NicoWebLoginNavigation` に基づき公式サイトおよび既定の外部 ID プロバイダの既定ポート HTTPS（port 443）遷移のみを許可し、`user_session` 抽出直後および破棄時に WebView 破棄・キャッシュ削除・`clearWebLoginCookies()` を即実行する。
- `app/src/main/java` 配下のすべての `.kt` ファイルは 300 行以内を維持し、`ui/designsystem/` 外からの `miuix`・禁止 Material 3 API 直接参照は CI ステージ 4 で禁止される。

## Global Side Effects
- ニコニコ Web API（`watch`, `domand`, `nvcomment`, `snapshot`, `nvapi`, `api.cas.nicovideo.jp`, `api.feed.nicovideo.jp`, `dic`）および HLS CDN への HTTPS 通信。
- 一般設定 DataStore（`"hycohyco_preferences"`）、暗号化認証専用 DataStore（`"hycohyco_auth"`、Android Keystore AES-256-GCM・バックアップ除外）、SQLite（`hycohyco_library.db`）、SAF JSON バックアップ、アプリ内ダウンロード保存領域への永続化。
- `HycoPlaybackService`（`MEDIA_PLAYBACK` FGS）・`OfflineDownloadService`（`DATA_SYNC` FGS）・HyperOS スーパー島・PiP 遷移・`keepScreenOn`・Activity の向き／輝度／音量変更・Glance ウィジェット更新。

## System Verification
- Run: `./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease`
