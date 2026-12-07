# ui/common/video

## Overview
複数画面（ホーム・検索・ライブラリ・ユーザー・シリーズ・プレイヤー・ショート）で共有するドメイン結合済み動画 UI コンポーネント群（動画カード・ソート選択・タグチップ／タグ操作ダイアログ）を提供するパッケージ。Stage 1B で `ui/designsystem/` から分離された。

## Interface
- `[VideoItemCard.kt:VideoItemCard]` - 16:9 サムネイル・再生時間バッジ・視聴進捗バー・投稿者名・4大指標・右上ケバブボタン（`⋮`）・長押しメニュー起動（`contextActions`, `hideWatchLaterAction`, `showActionMenu`）を備えた統一動画一覧カード。
- `[VideoItemActionContract.kt:VideoItemStandardAction]`, `[VideoItemActionContract.kt:VideoCardContextAction]`, `[VideoItemActionContract.kt:VideoItemActionRequest]`, `[VideoItemActionContract.kt:VideoItemActionDispatcher]`, `[VideoItemActionContract.kt:LocalVideoItemActionDispatcher]`, `[VideoItemActionContract.kt:resolveStandardVideoActions]` - 動画カード共通アクションシートの契約と表示判定純粋関数（ショート動画は `ADD_TO_PLAYLIST`・`PLAY_NEXT`・`ADD_TO_QUEUE`・`DOWNLOAD_OFFLINE` を除外）。
- `[VideoItemActionSheet.kt:VideoItemActionSheet]` - 動画ミニプレビューヘッダー・標準アクション一覧・画面固有破壊的アクションを描画する `HycoModalBottomSheet` ベース共通アクションシート。
- `[VideoSortSelector.kt:VideoSortBar]`, `[VideoSortSelector.kt:VideoSortBottomSheet]` - `VideoSortOrder` 配列を切り替えるソートバーおよび常駐 `HycoModalBottomSheet` ソート選択シート。
- `[VideoTagChipGroup.kt:VideoTagChipGroup]` - 折り返し表示対応の動画タグチップ群（ロック鍵・R-18・大百科「百」バッジ・タグ追加ボタン）。
- `[VideoTagDialogs.kt:VideoTagActionDialog]`, `[VideoTagDialogs.kt:AddVideoTagDialog]` - `HycoAlertDialog` ベースのタグ操作メニュー（検索・大百科・削除確認）および新規タグ追加ダイアログ。

## Invariants
- `[VideoItemCard.kt:VideoItemCard]`・`[VideoItemActionSheet.kt:VideoItemActionSheet]`・`[VideoSortSelector.kt]`・`[VideoTagChipGroup.kt]`・`[VideoTagDialogs.kt]` は `ui/designsystem/components` の `Hyco*` ラッパーおよび `HycoTheme.colors` のみを使用し、`miuix` および Stage 1 禁止 Material 3 API へ直接依存しない。
- `[VideoItemCard.kt:VideoItemCard]` は `showActionMenu && LocalVideoItemActionDispatcher.current != null` のとき自動的に右上 `⋮` ボタンと長押し（Haptic 付き）を有効化する。
- `[VideoTagChipGroup.kt:VideoTagChipGroup]` は大百科ボタン／タグ長押し時に共通の `[ExternalWebLink.kt:openExternalWebLink]` で URL を検証して外部ブラウザを起動する。
- `[VideoTagChipGroup.kt:VideoTagChipGroup]` は `tags.isEmpty() && !isEditable` の場合何も描画せず、`[VideoTagDialogs.kt:VideoTagActionDialog]` は `isEditable && !tag.isLocked` 時のみ削除を許可する。

## Side Effects
- `[VideoTagChipGroup.kt:VideoTagChipGroup]` は大百科ボタン／タグ長押し時に `openExternalWebLink`（`https://dic.nicovideo.jp/a/...`）で外部ブラウザを起動する。

## Verification
- Run: `./gradlew :app:testDebugUnitTest :app:assembleDebug`
- Run: `python .github/scripts/check_designsystem_quarantine.py`
