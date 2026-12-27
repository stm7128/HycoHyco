# ui/common/video

## Overview
複数画面（ホーム・検索・ライブラリ・ユーザー・シリーズ・プレイヤー・ショート）で共有するドメイン結合済み動画 UI コンポーネント群（動画カード・ソート選択・タグチップ／タグ操作ダイアログ）を提供するパッケージ。Stage 1B で `ui/designsystem/` から分離された。

## Interface
- `[VideoItemCard.kt:VideoItemCard]` - 16:9 サムネイル・再生時間バッジ・視聴進捗バー・投稿者名・4大指標・右上ケバブボタン（`⋮`）・長押しメニュー起動（`contextActions`, `hideWatchLaterAction`, `showActionMenu`）および一括選択モード（`isSelectionMode`, `isSelected`, `onToggleSelect`）を備えた統一動画一覧カード。
- `[VideoItemActionContract.kt:VideoItemStandardAction]`, `[VideoItemActionContract.kt:VideoCardContextAction]`, `[VideoItemActionContract.kt:VideoItemActionRequest]`, `[VideoItemActionContract.kt:VideoItemActionDispatcher]`, `[VideoItemActionContract.kt:LocalVideoItemActionDispatcher]`, `[VideoItemActionContract.kt:resolveStandardVideoActions]` - 動画カード共通アクションシートの契約と表示判定純粋関数（ショート動画は `ADD_TO_PLAYLIST`・`PLAY_NEXT`・`ADD_TO_QUEUE`・`DOWNLOAD_OFFLINE` を除外）。
- `[VideoItemActionSheet.kt:VideoItemActionSheet]` - 動画ミニプレビューヘッダー・標準アクション一覧・画面固有破壊的アクションを描画する `HycoModalBottomSheet` ベース共通アクションシート。
- `[VideoSortSelector.kt:VideoSortBar]`, `[VideoSortSelector.kt:VideoSortBottomSheet]` - `VideoSortOrder` 配列を切り替えるソートバー（`enabled` 制御・無効化時シート自動閉鎖付き）および常駐 `HycoModalBottomSheet` ソート選択シート。
- `[CollectionDetailState.kt:CollectionDetailState]`, `[CollectionDetailState.kt:rememberCollectionDetailState]`, `[CollectionDetailState.kt:CollectionSortErrorBanner]`, `[CollectionDetailState.kt:CollectionLoadErrorBox]` - マイリスト詳細・シリーズ詳細・投稿者詳細ドリルダウンで共用する世代・キャンセル・エラー保持（並び替え失敗時の直前一覧維持と再試行）状態ホルダーおよびエラー表示 UI。
- `[VideoTagChipGroup.kt:VideoTagChipGroup]` はタグチップを並べ、`[VideoTagChips.kt]` のロック鍵・大百科「百」バッジ・追加チップを使う。編集可能なときは「編集」ボタンも表示する。
- `[VideoTagDialogs.kt:VideoTagActionDialog]` / `[VideoTagDialogs.kt:TagBatchDeleteConfirmDialog]` は検索・タグウォッチ追加/解除（`LocalWatchedTagActions` 提供時）・大百科・投稿者向けロック切替・削除確認・一括削除時の対象/ロック除外数確認を表示する。`[VideoTagDialogs.kt:AddVideoTagDialog]` はタグの単発追加を受け付ける。
- `[VideoTagActions.kt:VideoTagActions]` と `[VideoTagActions.kt:VideoTagEditState]` に画面間で共有する操作と送信状態を定義する。`[VideoTagEditOperations.kt:buildBatchTagDeletePlan]` で一括削除プランを算出し、`[VideoTagEditOperations.kt:submitTagEdit]` はリポジトリを呼び出して進捗・部分成功・エラーを画面へ返す。
- `[VideoTagEditSheet.kt:VideoTagEditSheet]` は部分展開、複数行の連続追加、行単位の操作、複数選択による一括操作を提供する。

## Invariants
- このパッケージの動画カード・ソート・タグ UI は `Hyco*` ラッパーと `HycoTheme.colors` を使用し、Stage 4 隔離を維持する。
- `[VideoItemCard.kt:VideoItemCard]` は `!isSelectionMode && showActionMenu && LocalVideoItemActionDispatcher.current != null` のとき自動的に右上 `⋮` ボタンと長押し（Haptic 付き）を有効化し、`isSelectionMode == true` 中はチェックボックス選択トグルへ切り替えてアクションメニュー起動を抑止する。
- `[VideoTagChipGroup.kt:VideoTagChipGroup]` は大百科ボタン／タグ長押し時に共通の `[ExternalWebLink.kt:openExternalWebLink]` で URL を検証して外部ブラウザを起動する。
- `[VideoTagChipGroup.kt:VideoTagChipGroup]` は `tags.isEmpty() && !isEditable` の場合何も描画せず、`[VideoTagDialogs.kt:VideoTagActionDialog]` は `isEditable && !tag.isLocked` 時のみ削除を許可する。
- 編集シートは改行でタグを区切り、空行を除外してタグ名内の空白を保持する。途中失敗時は入力欄に未処理の行を残す。一括削除ではロック中タグを除外した対象件数を確認ダイアログで確認してから実行し、全ロック時は操作を無効化する（個別削除の 1 タップ導線は維持）。送信中は選択と送信操作を無効化し、確定済みのタグとスキップ件数を表示する。

## Side Effects
- `[VideoTagChipGroup.kt:VideoTagChipGroup]` は大百科ボタン／タグ長押し時に `openExternalWebLink`（`https://dic.nicovideo.jp/a/...`）で外部ブラウザを起動する。

## Verification
- Run: `./gradlew :app:testDebugUnitTest :app:assembleDebug`
- Run: `python .github/scripts/check_designsystem_quarantine.py`
