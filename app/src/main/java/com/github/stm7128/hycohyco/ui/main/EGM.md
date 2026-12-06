# ui/main

## Overview
Main application shell orchestrating bottom-tab navigation, the top bar, standard/fullscreen/mini/PiP player overlays, Shorts overlays, and deep-link detail sheets for users, mylists, and series.

## Interface
- `[MainTab.kt:MainTab]` - Enum defining top-level tabs (`HOME`, `SHORTS`, `SEARCH`, `LIBRARY`, `SETTINGS`) with Japanese titles and `HycoNavIcon` pairs.
- `[MainShellTopBar.kt:MainShellTopBar]` - Top app bar displaying the app icon + `"HycoHyco"` on `MainTab.HOME` and `selectedTab.title` on other tabs.
- `[MainShellScreen.kt:MainShellScreen]` - タブ画面切替・全画面／画面向き同期・`HycoOverlayHost`（`hasActiveOverlay` 伝搬による戻る操作抑止）・`HycoDarkThemeScope(enabled = isFullscreen)` 常駐配置を統括し、`isChromeOccluded` 制御と `innerPadding` の各画面 `contentPadding` 伝搬を担う最上位シェル。
- `[MainShellOverlayHelpers.kt]` - `launchSearchTagFromShell`・`launchShortOpenFromShell`・`sanitizeSelectedTab` を提供する `internal` ヘルパー。
- `[MainShellAuxiliaryOverlays.kt:MainShellAuxiliaryOverlays]` - `ShortsPagerScreen`（オーバーレイモード＋`hasActiveOverlay` 伝搬）および `HycoAnimatedOverlaySlot` 経由の `UserDetailSheet`（`onOpenShortFromUser` 連続キュー配線付き） / `MylistDetailSheet` / `SeriesDetailSheet` 統合ホスト（PiP 時は即時閉じ抑止）。
- `[MainShellPlayerOverlays.kt:MainShellPlayerOverlays]` - `PlayerSheetContent`（展開/全画面/PiP、`onOpenShort` キュー配線付き）・`FloatingMiniPlayer`・`PlayerPredictiveBackHandler`（`!hasActiveOverlay` ガード付き）のオーバーレイホスト。
- `[MainShellVideoActionHost.kt:ProvideVideoItemActionHost]`, `[MainShellVideoActionHost.kt:MainShellVideoActionHost]` - `LocalVideoItemActionDispatcher` を供給し、`VideoItemActionSheet`・汎用 `AddToPlaylistSheet`・`HycoUrlShareSheet` および再生キュー／あとで見る／オフライン保存／投稿者遷移を単一ルートで統括するホスト。

## Invariants
- `[MainShellScreen.kt:MainShellScreen]` enforces mutually exclusive playback between the standard player and Shorts: entering `MainTab.SHORTS` or opening a Short calls `playerViewModel.closePlayer()`, while playing a standard video closes Shorts overlays/playback and navigates away from `MainTab.SHORTS` to `MainTab.HOME`.
- `[MainShellScreen.kt:MainShellScreen]` hides `HycoScaffold` when `isInPip || isFullscreen`, hides `MainShellTopBar` on `MainTab.SHORTS`, and clears `isFullscreen` whenever `playerUiState.displayMode != PlayerDisplayMode.EXPANDED`.
- `[MainShellScreen.kt:MainShellScreen]` excludes `MainTab.SHORTS` from `visibleTabs` and redirects `MainTab.SHORTS` to `MainTab.HOME` when `showShortsBottomTab` is `false`.
- `[MainShellPlayerOverlays.kt:MainShellPlayerOverlays]` enables `PlayerPredictiveBackHandler` only when `!isFullscreen && !isInPip && playerUiState.displayMode == PlayerDisplayMode.EXPANDED`.
- `[MainShellScreen.kt:MainShellScreen]` は `[MainShellVideoActionHost.kt:ProvideVideoItemActionHost]` を必ず `HycoOverlayHost` の**内側**に配置し、`MiuixPopupHost()` 描画と `LocalOverlayCount`（`hasActiveOverlay` による戻る操作抑止）を有効化した状態で全動画カードからアクションシートを起動できるようにする。

## Side Effects
- `[MainShellScreen.kt:MainShellScreen]` mutates the host `Activity` `requestedOrientation` (`SCREEN_ORIENTATION_SENSOR_LANDSCAPE` vs `SCREEN_ORIENTATION_UNSPECIFIED`) and hides/shows system bars via `WindowCompat.getInsetsController`.
- `[MainShellScreen.kt:MainShellScreen]` and `[MainShellPlayerOverlays.kt:MainShellPlayerOverlays]` invoke playback/search state mutations on `PlayerViewModel`, `ShortsViewModel`, and `SearchViewModel`, and call `PipHelper.enterPip(activity)`.

## Verification
- Run: `./gradlew :app:assembleDebug`
