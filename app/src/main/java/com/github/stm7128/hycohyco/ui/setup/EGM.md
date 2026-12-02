# ui/setup

## Overview
First-launch onboarding screen allowing users to choose between HyperOS and Material You visual styles with a live themed preview card.

## Interface
- `[ThemeSetupScreen.kt:ThemeSetupScreen]` - Full-screen onboarding composable accepting `ThemeSettings`, `onSelectThemeMode`, and `onConfirm` callbacks.

## Invariants
- `[ThemeSetupScreen.kt:ThemeSetupScreen]` は `HycoCard`・`HycoButton`・`HycoTextButton`・`HycoTheme.colors` のみを使用して `themeSettings.themeMode` に連動したライブプレビュー（`LiveThemePreview`）を描画し、状態更新をすべて `onSelectThemeMode` と `onConfirm` へ委譲する。

## Side Effects
- None

## Verification
- Run: `./gradlew :app:assembleDebug`
