# ui/designsystem

## Overview
Root dual-design-system package providing unified semantic color tokens and the live-switching `HycoTheme` wrapper bridging HyperOS (`MiuixTheme`) and Material You (`MaterialTheme`).

## Interface
- `[HycoColorScheme.kt:HycoColorScheme]` - Semantic color data class (`primary`, `background`, `onBackground`, `onBackgroundVariant`, `surface`, `onSurface`, `onSurfaceVariant`, `surfaceContainer`, `outline`, `error`).
- `[HycoColorScheme.kt:LocalHycoColors]` - `staticCompositionLocalOf` supplying the active `HycoColorScheme`.
- `[HycoColorScheme.kt:HycoTheme]` - Object accessor exposing `HycoTheme.colors`.
- `[HycoTheme.kt:LocalAppThemeMode]` - `staticCompositionLocalOf` supplying the active `AppThemeMode` (defaults to `AppThemeMode.HYPER_OS`).
- `[HycoTheme.kt:HycoTheme]` - Root `@Composable` wrapper configuring `MiuixTheme`, `MaterialTheme`, `LocalAppThemeMode`, `LocalHycoColors`, and content color locals from `ThemeSettings`.
- `./components/EGM.md` - Dual-theme UI component library (`HycoScaffold`, `HycoCard`, `HycoControls`, `HycoInputs`, `HycoNavigation`, `HycoAsyncImage`, `VideoItemCard`, etc.).

## Invariants
- `[HycoTheme.kt:HycoTheme]` wraps both `MiuixTheme` and `MaterialTheme` in a single stable composition tree so switching `AppThemeMode` or dark/AMOLED settings preserves child screen state and scroll positions.
- `[HycoTheme.kt:HycoTheme]` respects `themeSettings.effectiveDynamicColor` (keeping Monet dynamic color disabled in HyperOS mode) and aligns `effectiveM3Scheme` with `hycoColorScheme` when `isHyperOs` is `true` so Material 3 components do not render default purple accents.
- `[HycoTheme.kt:HycoTheme]` provides both `LocalContentColor` and `MiuixLocalContentColor` with `hycoColorScheme.onBackground`.

## Side Effects
- `[HycoTheme.kt:HycoTheme]` runs a `SideEffect` (when `!view.isInEditMode`) updating the host `Activity` window's `WindowInsetsControllerCompat` (`isAppearanceLightStatusBars` and `isAppearanceLightNavigationBars` set to `!isDark`).

## Verification
- Run: `./gradlew :app:assembleDebug`
