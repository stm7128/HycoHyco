# ui/setup

## Overview
First-launch onboarding screen allowing users to choose between HyperOS and Material You visual styles with a live themed preview card.

## Interface
- `[FirstLaunchHost.kt:ThemeStartupGate]` - 起動時の `Loading` / `LoadError` / 初回 / メイン画面の切替ゲート。`Success` 配下を常に単一 `Column`＋`Box(weight(1f))` 構造に固定し、監視中断バナー表示・非表示時の Composition 同一性（`remember`・`DisposableEffect`・下書き・保存中 Job）を維持する。PiP 中はバナーを非表示にし、表示中は上端 Insets（ステータスバー・ディスプレイカットアウト）を消費して二重余白を防ぐ。
- `[FirstLaunchHost.kt:FirstLaunchHost]` - 初回画面配下だけに草稿テーマを適用し、既存の `HomeTabEditorViewModel` / `HomeTabEditorOverlay` を接続するライブプレビュー境界（離脱時に `forceResetOnDispose()` を実行）。
- `[FirstLaunchScreen.kt:FirstLaunchScreen]` - `HycoOverlayHost` 配下にテーマ選択画面と任意入口（ホームタブ編集・操作ガイド）・`OperationGuideSheet` を構成する初回画面。
- `[ThemeObservationRetryBanner.kt:ThemeObservationRetryBanner]` - 正常取得後のテーマ監視中断時に現在の画面・草稿を保持したまま手動再試行を提供する非破壊バナー（`statusBars`・`displayCutout` の上端/水平 Insets 対応）。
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
