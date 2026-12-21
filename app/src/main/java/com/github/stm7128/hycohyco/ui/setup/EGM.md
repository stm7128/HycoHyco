# ui/setup

## Overview
First-launch onboarding screen allowing users to choose between HyperOS and Material You visual styles with a live themed preview card.

## Interface
- `[FirstLaunchHost.kt:ThemeStartupGate]` - 起動時の `Loading` / `LoadError` / 初回 / メイン画面の切替ゲート。正常取得後の監視中断時は画面を置き換えずに `ThemeObservationRetryBanner` を上端へ表示する。
- `[FirstLaunchHost.kt:FirstLaunchHost]` - 初回画面配下だけに草稿テーマを適用し、既存の `HomeTabEditorViewModel` / `HomeTabEditorOverlay` を接続するライブプレビュー境界（離脱時に `forceResetOnDispose()` を実行）。
- `[FirstLaunchScreen.kt:FirstLaunchScreen]` - `HycoOverlayHost` 配下にテーマ選択画面と任意入口（ホームタブ編集・操作ガイド）・`OperationGuideSheet` を構成する初回画面。
- `[ThemeObservationRetryBanner.kt:ThemeObservationRetryBanner]` - 正常取得後のテーマ監視中断時に現在の画面・草稿を保持したまま手動再試行を提供する非破壊バナー。
- `[ThemeSetupLoadErrorScreen.kt:ThemeSetupLoadErrorScreen]` - 初回設定読込失敗時の再試行専用画面。
- `[ThemeSetupScreen.kt:ThemeSetupScreen]` - Full-screen onboarding composable accepting `ThemeSettings`, `isSaving`, `saveError`, `onSelectThemeMode`, and `onConfirm` callbacks.

## Invariants
- `[ThemeSetupScreen.kt:ThemeSetupScreen]` は `HycoCard`・`HycoButton`・`HycoTextButton`・`HycoTheme.colors` のみを使用して `themeSettings.themeMode` に連動したライブプレビュー（`LiveThemePreview`）を描画し、状態更新をすべて `onSelectThemeMode` と `onConfirm` へ委譲する。保存中は選択・開始操作を無効化する。
- `[FirstLaunchHost.kt:FirstLaunchHost]` は未確定の `draftThemeMode` を初回画面配下に限定し、メイン画面へ漏らさない。
- `[ThemeSetupLoadErrorScreen.kt:ThemeSetupLoadErrorScreen]` は一時的な既定テーマで描画するだけで DataStore へ書き込まない。

## Side Effects
- None

## Verification
- Run: `./gradlew :app:assembleDebug`
