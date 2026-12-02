# ui/main

## Overview
Main application shell orchestrating bottom-tab navigation, the top bar, standard/fullscreen/mini/PiP player overlays, Shorts overlays, and deep-link detail sheets for users, mylists, and series.

## Interface
- `[MainTab.kt:MainTab]` - Enum defining top-level tabs (`HOME`, `SHORTS`, `SEARCH`, `LIBRARY`, `SETTINGS`) with Japanese titles and `HycoNavIcon` pairs.
- `[MainShellTopBar.kt:MainShellTopBar]` - Top app bar displaying the app icon + `"HycoHyco"` on `MainTab.HOME` and `selectedTab.title` on other tabs.
- `[MainShellScreen.kt:MainShellScreen]` - Top-level shell `@Composable` hosting tab screens, fullscreen/orientation synchronization, `BackHandler`s, and overlay coordinators.
- `[MainShellAuxiliaryOverlays.kt:MainShellAuxiliaryOverlays]` - Internal overlay coordinator for `ShortsPagerScreen` overlay mode, `UserDetailSheet`, `MylistDetailSheet`, and `SeriesDetailSheet`.
- `[MainShellPlayerOverlays.kt:MainShellPlayerOverlays]` - Internal overlay coordinator for `PlayerSheetContent` (expanded/PiP), `FloatingMiniPlayer`, and `PlayerPredictiveBackHandler`.

## Invariants
- `[MainShellScreen.kt:MainShellScreen]` enforces mutually exclusive playback between the standard player and Shorts: entering `MainTab.SHORTS` or opening a Short calls `playerViewModel.closePlayer()`, while playing a standard video closes Shorts overlays/playback and navigates away from `MainTab.SHORTS` to `MainTab.HOME`.
- `[MainShellScreen.kt:MainShellScreen]` hides `HycoScaffold` when `isInPip || isFullscreen`, hides `MainShellTopBar` on `MainTab.SHORTS`, and clears `isFullscreen` whenever `playerUiState.displayMode != PlayerDisplayMode.EXPANDED`.
- `[MainShellScreen.kt:MainShellScreen]` excludes `MainTab.SHORTS` from `visibleTabs` and redirects `MainTab.SHORTS` to `MainTab.HOME` when `showShortsBottomTab` is `false`.
- `[MainShellPlayerOverlays.kt:MainShellPlayerOverlays]` enables `PlayerPredictiveBackHandler` only when `!isFullscreen && !isInPip && playerUiState.displayMode == PlayerDisplayMode.EXPANDED`.

## Side Effects
- `[MainShellScreen.kt:MainShellScreen]` mutates the host `Activity` `requestedOrientation` (`SCREEN_ORIENTATION_SENSOR_LANDSCAPE` vs `SCREEN_ORIENTATION_UNSPECIFIED`) and hides/shows system bars via `WindowCompat.getInsetsController`.
- `[MainShellScreen.kt:MainShellScreen]` and `[MainShellPlayerOverlays.kt:MainShellPlayerOverlays]` invoke playback/search state mutations on `PlayerViewModel`, `ShortsViewModel`, and `SearchViewModel`, and call `PipHelper.enterPip(activity)`.

## Verification
- Run: `./gradlew :app:assembleDebug`
