# ui

## Overview
Presentation root package hosting Android Activity entry point (`MainActivity`), shared app-level state (`MainViewModel`, `ThemeUiState`), PiP composition state (`LocalIsInPipMode`), and all Jetpack Compose UI subpackages spanning themes, navigation shell, discovery feeds, search, library, video player, Shorts, user/series sheets, settings, and Glance home-screen widgets.

## Interface
- `MainActivity.kt:LocalIsInPipMode` — `staticCompositionLocalOf { false }` exposing current Picture-in-Picture mode state to child Composables.
- `MainActivity.kt:MainActivity` — `ComponentActivity` host configuring edge-to-edge rendering, 再生・保存導線向けの機能別説明付き `POST_NOTIFICATIONS` permission checks (`LocalNotificationPermissionRequester`, 起動直後要求は廃止), Deep Link / `ACTION_SEND` intent parsing via `NicoUrlParser`, first-launch vs main shell switching under `HycoTheme`, API `< 31` `onUserLeaveHint` 経路と API 31+ `PipAutoEnterCoordinator` (`LocalPipSourceRectReporter` 供給) による自動 PiP 制御, and PiP dismissal cleanup.
- `MainViewModel.kt:ThemeUiState` — Sealed UI state (`Loading`, `Success(settings: ThemeSettings)`).
- `MainViewModel.kt:MainViewModel` — Shared `ViewModel` managing `uiState: StateFlow<ThemeUiState>`, `selectedTab: StateFlow<MainTab>`, `openedUserId`, `openedMylistId`, `openedSeriesId`, `gestureMode`, `showShortsBottomTab`, and asynchronous `ThemeRepository` / `PlayerPreferencesDataSource` updates.
- `./common/EGM.md` — 共有 URL 生成・クリップボード・`HycoUrlShareSheet`・`HycoAsyncImage`、および `./common/video/EGM.md`（動画共通 UI 部品）。
- `./designsystem/EGM.md` — デュアルデザインシステム（`HycoTheme`, `HycoDarkThemeScope`, `HycoColorScheme`, `./designsystem/components/EGM.md`）。
- `./home/EGM.md` — Home feeds (`RECOMMEND`, `RANKING`, `FOLLOW`, `SHORTS`).
- `./library/EGM.md` — Local watch history, playlists, offline downloads, and authenticated Niconico cloud histories/mylists.
- `./main/EGM.md` — Main navigation scaffold (`MainShellScreen`), top bar, and overlay hosts.
- `./player/EGM.md` — Full video player, responsive panes, fullscreen side panel, floating mini-player, danmaku heatmap seek bars, and playback/comment/playlist sheets.
- `./search/EGM.md` — Video/tag/short/user search, sort selector, and direct ID/URL jump card.
- `./series/EGM.md` — Standalone `SeriesDetailSheet` bottom sheet.
- `./settings/EGM.md` — Account login (ephemeral WebView / cookie import), theme, player, danmaku, NG, quality, and JSON backup settings.
- `./setup/EGM.md` — First-launch `ThemeSetupScreen`.
- `./shorts/EGM.md` — Full-screen `VerticalPager` Niconico Shorts viewer (`ShortsPagerScreen`, `ShortsViewModel`).
- `./user/EGM.md` — Creator profile `UserDetailSheet` with uploaded videos, series/mylists, and followee/follower tabs.
- `./widget/EGM.md` — Glance `HycoPlayerWidget`, `HycoWidgetUpdater`, and `HycoWidgetPlaybackAction` (`ActionCallback`).

## Invariants
- `MainActivity.kt:MainActivity` は API 31+ で `PipAutoEnterCoordinator`（`LocalPipSourceRectReporter` を供給）に OS 側の自動 PiP パラメータ同期を集約し、`onUserLeaveHint` 内の `PipHelper.enterPip` 呼び出しを `Build.VERSION.SDK_INT < Build.VERSION_CODES.S` に限定して二重発火を防止する。両経路とも `PipHelper.shouldAutoEnterPip(...)`（`shortsViewModel.uiState.value.isActiveOverlay` 時は無効、`playbackManager.exoPlayer.isPlaying`・`pState.isAutoEnterPip`・`EXPANDED`/`MINI` 時に有効）を共通使用する。
- `MainActivity.kt:MainActivity.onStop` preserves background playback when screen is off (`!(powerManager?.isInteractive ?: true)`) and calls `handlePipDismissed()` (guarded by `isPipDismissed`) when PiP was dismissed while screen stays interactive.
- `MainActivity.kt:MainActivity.handleIncomingIntent` enforces mutual exclusion between standard video and Shorts (`shortsViewModel.closeOverlay()` before `playerViewModel.playVideo(...)`, and `playerViewModel.closePlayer()` before `shortsViewModel.openShortById(...)`).
- `MainViewModel.kt:MainViewModel.init` automatically resets `_selectedTab` from `MainTab.SHORTS` back to `MainTab.HOME` whenever `showShortsBottomTab` becomes `false`.
- `MainViewModel.kt:MainViewModel.openUserPage`, `openMylist`, and `openSeries` ignore non-positive IDs (`<= 0L`).

## Side Effects
- `MainActivity.kt:MainActivity` invokes `enableEdgeToEdge()`, 再生開始・オフライン保存導線でのみ `[NotificationPermissionCoordinator]` 経由で `Manifest.permission.POST_NOTIFICATIONS`（API 33+）の説明ダイアログ・権限要求を発行（拒否後も閲覧継続可能）, stops `HycoPlaybackService` in `handlePipDismissed()` (service startup is handled by `NicoPlaybackManager` and `PlayerViewModel`), and mutates Picture-in-Picture state via `PipHelper.enterPip(this)`（API `< 31`／手動 PiP）および `PipAutoEnterCoordinator`（API 31+ `setPictureInPictureParams`）。
- `MainViewModel.kt:MainViewModel` persists theme and gesture preferences to `ThemeRepository` and `PlayerPreferencesDataSource` in `viewModelScope`.

## Verification
- Run: `./gradlew :app:assembleDebug`
