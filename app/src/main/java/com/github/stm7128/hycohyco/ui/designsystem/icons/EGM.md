# ui/designsystem/icons

## Overview
アプリ全域向けの統合セマンティックアイコンレジストリ（`HycoIcons`）および、`ui/designsystem/` 内に隔離された Miuix / Material アイコンマッピングを提供するパッケージ。機能画面から `Icons.Default.*` や `MiuixIcons.*` を直接参照せずにデュアルテーマのアイコンを切り替える。

## Interface
- `[HycoIcons.kt:HycoIcons]` - ナビゲーション、操作・UI・状態、認証・ファイル・端末・設定、ユーザー・評価・ライブラリ・時間、プレイヤー・コメント・メディアのセマンティック `ImageVector` プロパティ群を公開する `@Composable @ReadOnlyComposable` レジストリ。
- `[HycoMiuixIconMap.kt:HycoMiuixIconMap]` - `internal object`。`AppThemeMode.HYPER_OS` モード時に利用する `MiuixIcons`（`top.yukonga.miuix.kmp.icon.extended.*`）収録分のマッピング定義。
- `[HycoMaterialIconMap.kt:HycoMaterialIconMap]` - `internal object`。Material You モード時および `MiuixIcons` 未収録アイコンのフォールバック用 `Icons.Default.*` / `Icons.AutoMirrored.Filled.*` マッピング定義。

## Invariants
- `[HycoIcons.kt:HycoIcons.pick]` - `LocalAppThemeMode.current == AppThemeMode.HYPER_OS` のとき `HycoMiuixIconMap` のアイコンを返し、それ以外および `MiuixIcons` 未収録項目では `HycoMaterialIconMap` を返す。
- `[HycoMaterialIconMap.kt:HycoMaterialIconMap]` - Material You 側では Filled トーンへ統一し、`chatBubbleOutline` は `Icons.AutoMirrored.Filled.Comment`、`deleteOutline` は `Icons.Default.Delete` に揃えて同義エイリアスの視覚差異をなくす。
- 隔離規約: `MiuixIcons` および `androidx.compose.material.icons.*` の参照は `ui/designsystem/` 内（本パッケージ）に限定し、機能側 UI への逆依存を持たない。

## Side Effects
- None

## Verification
- Run: `python .github/scripts/check_designsystem_quarantine.py`
- Run: `./gradlew :app:testDebugUnitTest :app:assembleDebug`
