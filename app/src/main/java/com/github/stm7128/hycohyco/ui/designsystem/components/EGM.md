# ui/designsystem/components

## Overview
Dual-design-system UI component library supporting both HyperOS (Miuix) and Material You (Material 3) modes, alongside shared video cards, sorting controls, tag chips/dialogs, bounce click modifiers, and an in-memory cached async image loader.

## Interface
- `[HycoAsyncImage.kt:HycoAsyncImage]` - Lightweight Ktor-backed async image composable with downsampling and `LruCache` memory caching.
- `[HycoBounceModifier.kt:hycoBounceClick]` - `Modifier` extension providing spring-animated press-scale feedback (`pressedScale` default `0.96f`).
- `[HycoCard.kt:HycoCard]` - Dual-theme card wrapper (`MiuixCard` vs Material 3 `Card`) with unified content color locals.
- `[HycoControls.kt:HycoButton]`, `[HycoControls.kt:HycoSwitch]`, `[HycoControls.kt:HycoPreferenceRow]` - Dual-theme button, toggle switch, and settings preference row.
- `[HycoInputs.kt:HycoTextField]`, `[HycoInputs.kt:HycoFilterChip]`, `[HycoInputs.kt:HycoSlider]` - Dual-theme text input, capsule/M3 filter chip, and slider.
- `[HycoNavigation.kt:HycoNavIcon]`, `[HycoNavigation.kt:HycoTopBar]`, `[HycoNavigation.kt:HycoBottomBar]`, `[HycoNavigation.kt:HycoBottomBarItem]` - Paired HyperOS/Material You icon definitions (`Home`, `Shorts`, `Search`, `Library`, `Settings`) and navigation bars.
- `[HycoPullToRefresh.kt:HycoPullToRefreshBox]` - Dual-theme pull-to-refresh container (`MiuixPullToRefresh` vs M3 `PullToRefreshBox`).
- `[HycoScaffold.kt:HycoScaffold]` - Dual-theme scaffold wrapping `MiuixScaffold` or M3 `Scaffold`.
- `[VideoItemCard.kt:VideoItemCard]` - Unified video list item card displaying 16:9 thumbnail, duration badge, optional watch progress bar, owner, stats, and optional trailing action.
- `[VideoSortSelector.kt:VideoSortBar]`, `[VideoSortSelector.kt:VideoSortBottomSheet]` - Video sort bar and modal bottom sheet backed by `VideoSortOrder`.
- `[VideoTagChipGroup.kt:VideoTagChipGroup]` - Flow-wrapping video tag chip group with lock/R-18/Nicodic (`百`) badges and add/delete triggers.
- `[VideoTagDialogs.kt:VideoTagActionDialog]`, `[VideoTagDialogs.kt:AddVideoTagDialog]` - Internal `AlertDialog`s for tag actions (search, Nicodic, delete confirmation) and adding new tags.

## Invariants
- `[HycoCard.kt:HycoCard]`, `[HycoControls.kt:HycoButton]`, `[HycoControls.kt:HycoSwitch]`, `[HycoControls.kt:HycoPreferenceRow]`, `[HycoInputs.kt:HycoTextField]`, `[HycoInputs.kt:HycoFilterChip]`, `[HycoInputs.kt:HycoSlider]`, `[HycoNavigation.kt:HycoTopBar]`, `[HycoNavigation.kt:HycoBottomBar]`, `[HycoNavigation.kt:HycoBottomBarItem]`, `[HycoPullToRefresh.kt:HycoPullToRefreshBox]`, `[HycoScaffold.kt:HycoScaffold]`, `[VideoItemCard.kt:VideoItemCard]`, and `[VideoTagChipGroup.kt:VideoTagChipGroup]` branch on `LocalAppThemeMode.current` (`AppThemeMode.HYPER_OS` vs `AppThemeMode.MATERIAL_YOU`).
- `[HycoCard.kt:HycoCard]` and `[HycoScaffold.kt:HycoScaffold]` provide both Material 3 `LocalContentColor` and Miuix `MiuixLocalContentColor` to keep foreground contrast consistent across theme modes.
- `[HycoBounceModifier.kt:hycoBounceClick]` suppresses default ripple (`indication = null`) so spring scaling does not conflict with ripple animations.
- `[HycoAsyncImage.kt:HycoAsyncImage]` caps the shared `LruCache` (`imageMemoryCache`) between 16MB and 64MB (`1/8` of `Runtime.getRuntime().maxMemory()`) and skips `Crossfade` when a cached `ImageBitmap` is already available.
- `[VideoTagChipGroup.kt:VideoTagChipGroup]` renders nothing when `tags.isEmpty() && !isEditable`; `[VideoTagDialogs.kt:VideoTagActionDialog]` restricts deletion to `isEditable && !tag.isLocked`.

## Side Effects
- `[HycoAsyncImage.kt:HycoAsyncImage]` performs network HTTP GET requests via `HycoHttpClientProvider.sharedKtorClient` on `Dispatchers.IO`, tracks concurrent loads in `inFlightRequests`, and mutates the process-wide `imageMemoryCache`.
- `[VideoTagChipGroup.kt:VideoTagChipGroup]` invokes `PipHelper.enterPip(activity)` and opens an external browser URI via `LocalUriHandler.openUri` (`https://dic.nicovideo.jp/a/...`) when `onOpenNicodic` is `null`.

## Verification
- Run: `./gradlew :app:assembleDebug`
