# ui/designsystem

## Overview
アプリ唯一の `top.yukonga.miuix.kmp`（`0.9.4`）および隔離対象 Material 3 API 許可境界（Anti-Corruption Layer）。統合セマンティックカラートークン（`HycoColorScheme`）、ライブテーマ切替ルート `HycoTheme`、および全画面用局所ダークスコープ `HycoDarkThemeScope` を提供する。

## Interface
- `[HycoColorScheme.kt:HycoColorScheme]` - セマンティックカラーデータクラス（`primary`, `background`, `onBackground`, `onBackgroundVariant`, `surface`, `onSurface`, `onSurfaceVariant`, `surfaceContainer`, `outline`, `error`, `overVideoScrim`, `overVideoContent`, `overVideoMutedContent`, `nicoruAccent`, `warningAccent`, `ownerAccent`）。
- `[HycoColorScheme.kt:LocalHycoColors]` / `[HycoColorScheme.kt:HycoTheme]` - アクティブな `HycoTheme.colors`・`HycoTheme.typography` アクセサ。
- `[HycoTypography.kt:HycoTypography]` / `[HycoTypography.kt:LocalHycoTypography]` / `[HycoTypography.kt:mapHycoRoleToMiuixSlot]` - HyperOS (`MiuixTheme.textStyles`) と Material You (`MaterialTheme.typography`) を橋渡しする 11 ロール統合タイポグラフィトークン。
- `[HycoTheme.kt:LocalAppThemeMode]` / `[HycoTheme.kt:LocalThemeSettings]` / `[HycoTheme.kt:LocalIsDarkTheme]` - `AppThemeMode`（既定 `HYPER_OS`）・`ThemeSettings`・ダークテーマ有無を提供する `staticCompositionLocalOf`。
- `[HycoTheme.kt:HycoTheme]` / `[HycoTheme.kt:ApplyHycoMaterialTheme]` / `[HycoTheme.kt:rememberInitialSplashBackgroundColor]` / `[HycoThemeSchemes.kt]` - `MiuixTheme` と `MaterialExpressiveTheme`（HyperOS 時 `MaterialTheme`）を単一ツリーでホストするルートラッパー（`createMiuixLightColors`, `createMiuixDarkColors`, `resolveM3BaseScheme`, `createHycoColorScheme`, `createEffectiveM3Scheme`, `createHycoWidgetColorProviders` を分離管理）。
- `[HycoDarkThemeScope.kt:HycoDarkThemeScope]` - `LocalThemeSettings` を引き継いで `enabled` 時のみダーク配色を局所上書きし、システムバー外観（`isAppearanceLightStatusBars / NavigationBars`）を一時同期・復帰する単一ツリースコープ。
- `./components/EGM.md` - デュアルテーマ共通 UI コンポーネント／基本プリミティブ／単一ウィンドウオーバーレイホスト群（`HycoOverlayHost` / `rememberHasOtherActiveOverlay`, `HycoScaffold`, `HycoModalBottomSheet`（任意の `overlayTag` 自己識別対応）, `HycoAlertDialog`, `HycoDatePickerDialog`, `HycoTabRow`, `HycoProgress`, `HycoSlider`, `HycoButton`, `HycoCard`, `HycoInputs`, `HycoText`, `HycoIcon`, `HycoIconButton`, `HycoDivider`, `HycoSurface`）。
- [./icons/EGM.md](./icons/EGM.md) - アプリ全域向け統合アイコンレジストリ（`HycoIcons`）および隔離された Miuix / Material アイコンマッピング（`HycoMiuixIconMap` / `HycoMaterialIconMap`）。

## Invariants
- `[HycoTheme.kt:HycoTheme]`・`[HycoDarkThemeScope.kt:HycoDarkThemeScope]` はテーマや全画面切替時に単一コンポジション構造を維持し、配下の `PlayerView`・`DanmakuCanvas`・画面状態・スクロール位置を破棄しない。
- `[HycoTheme.kt:HycoTheme]` は `isHyperOs == true` のとき Monet Dynamic Color を無効化し、`effectiveM3Scheme` を `hycoColorScheme`（全13ロール含む）へ整合させて M3 既定紫の露出を防ぐ。HyperOS 塗りボタン背景（`HyperOsFilledButtonBlue` / `HyperOsFilledButtonDestructiveRed`）および明暗エラー文字色（`HyperOsLightErrorRed` / `HyperOsDarkErrorRed`）は通常文字 WCAG AA 4.5:1 以上を満たす値を保つ。
- `ui/designsystem/` 内から `data/`・`player/`・他 `ui/*` パッケージへの逆依存を一切禁止する（CI で自動検査）。

## Side Effects
- `[HycoTheme.kt:HycoTheme]` はルート側でのみ（`!view.isInEditMode` 時）ホスト `Activity` の `WindowInsetsControllerCompat`（`isAppearanceLightStatusBars` / `isAppearanceLightNavigationBars`）を更新する。

## Verification
- Run: `./gradlew :app:testDebugUnitTest :app:assembleDebug`
- Run: `python .github/scripts/check_designsystem_quarantine.py`
