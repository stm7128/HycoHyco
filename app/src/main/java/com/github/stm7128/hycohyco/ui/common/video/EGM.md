# ui/common/video

## Overview
複数画面（ホーム・検索・ライブラリ・ユーザー・シリーズ・プレイヤー・ショート）で共有するドメイン結合済み動画 UI コンポーネント群（動画カード・ソート選択・タグチップ／タグ操作ダイアログ）を提供するパッケージ。Stage 1B で `ui/designsystem/` から分離された。

## Interface
- `[VideoItemCard.kt:VideoItemCard]` - 16:9 サムネイル・再生時間バッジ・視聴進捗バー・投稿者名・4大指標・右端アクションを表示する統一動画一覧カード。
- `[VideoSortSelector.kt:VideoSortBar]`, `[VideoSortSelector.kt:VideoSortBottomSheet]` - `VideoSortOrder` 配列を切り替えるソートバーおよび常駐 `HycoModalBottomSheet` ソート選択シート。
- `[VideoTagChipGroup.kt:VideoTagChipGroup]` - 折り返し表示対応の動画タグチップ群（ロック鍵・R-18・大百科「百」バッジ・タグ追加ボタン）。
- `[VideoTagDialogs.kt:VideoTagActionDialog]`, `[VideoTagDialogs.kt:AddVideoTagDialog]` - `HycoAlertDialog` ベースのタグ操作メニュー（検索・大百科・削除確認）および新規タグ追加ダイアログ。

## Invariants
- `[VideoItemCard.kt:VideoItemCard]`・`[VideoSortSelector.kt]`・`[VideoTagChipGroup.kt]`・`[VideoTagDialogs.kt]` は `ui/designsystem/components` の `Hyco*` ラッパーおよび `HycoTheme.colors` のみを使用し、`miuix` および Stage 1 禁止 Material 3 API へ直接依存しない。
- `[VideoTagChipGroup.kt:VideoTagChipGroup]` は外部 URL（大百科ページ）起動直前に呼び出し元指定の `onBeforeOpenExternalUri`（通常プレイヤー時は PiP 遷移、ショート時は無操作 `{}`）を実行する。
- `[VideoTagChipGroup.kt:VideoTagChipGroup]` は `tags.isEmpty() && !isEditable` の場合何も描画せず、`[VideoTagDialogs.kt:VideoTagActionDialog]` は `isEditable && !tag.isLocked` 時のみ削除を許可する。

## Side Effects
- `[VideoTagChipGroup.kt:VideoTagChipGroup]` は大百科ボタン／タグ長押し時に `onBeforeOpenExternalUri()` を呼び出した後、`LocalUriHandler.openUri`（`https://dic.nicovideo.jp/a/...`）で外部ブラウザを起動する。

## Verification
- Run: `./gradlew :app:testDebugUnitTest :app:assembleDebug`
- Run: `python .github/scripts/check_designsystem_quarantine.py`
