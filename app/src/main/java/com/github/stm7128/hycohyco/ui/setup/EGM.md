# ui/setup

## Overview
First-launch onboarding screen allowing users to choose between HyperOS and Material You visual styles with a live themed preview card.

## Interface
- `[ThemeSetupScreen.kt:ThemeSetupScreen]` - Full-screen onboarding composable accepting `ThemeSettings`, `onSelectThemeMode`, and `onConfirm` callbacks.

## Invariants
- `[ThemeSetupScreen.kt:ThemeSetupScreen]` renders its live preview (`LiveThemePreview`) using `HycoCard` synchronized to `themeSettings.themeMode` and delegates all state updates via `onSelectThemeMode` and `onConfirm`.

## Side Effects
- None

## Verification
- Run: `./gradlew :app:assembleDebug`
