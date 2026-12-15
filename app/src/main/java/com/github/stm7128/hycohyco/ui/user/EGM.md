# ui/user

## Overview
Creator/user profile modal sheet package supporting user info display, clickable HTML descriptions, paginated uploaded videos, series/mylist drill-down views, and followee/follower navigation stacks.

## Interface
- `[UserDetailSheet.kt:UserDetailSheet]` - `HycoModalBottomSheet`（必須 `visible: Boolean` 常駐契約）＋`HycoTabRow(scrollable = true)` により 6 タブ（動画・ショート・シリーズ・マイリスト・フォロー中・フォロワー）・ドリルダウン・`onShortClick`（`isShort` フィルタ済みキュー引き継ぎ）・シリーズ/マイリスト詳細専用の `onCollectionVideoClick` / `LocalCollectionQueuePlayHandler` キュー連携・`HycoAnimatedOverlaySlot` 経由の共有シート・`AccountSessionTracker` 監視を統合。動画・ショート別の `LazyListState` と処理済み先頭移動トリガーをタブ分岐外で保持する。
- `[UserDetailState.kt:UserDetailState]`, `[UserDetailState.kt:rememberUserDetailState]` - `CloudLibraryRepository`・`InteractionRepository`・`AuthRepository`・`AccountSessionTracker` 連携の状態・総数・フォロー可否・独立動画/ショートページング保持クラス（`videoPaging` / `shortPaging`）。
- `[UserVideoPagingState.kt:UserVideoPagingState]` - 投稿動画・ショートタブ共通のサーバー並び替え（世代管理・A→B→A 切替・連打抑止・失敗時完成一覧維持）・生件数ベースの継続判定・異常ページ未確定停止・再試行種別（`LoadMoreRetryKind`: 同一ページ再試行 / 先頭から再取得）コントローラ。異常復旧や並び替え失敗時も `canAutoLoadMore` は `false` を維持し、1ページ目成功まで異常停止状態を解除しない。
- `[UserVideoTabContent.kt:UserVideoTabContent]` - サーバー順そのままの動画一覧・常時表示 `VideoSortBar`・初回/並び替え/追加失敗の個別案内（表示0件時も追加失敗バナーを表示）・短尺および欠損行のみのページ対応末尾監視を提供する。
- `[UserDetailOperations.kt:toggleFollow]`, `[UserDetailOperations.kt:dismissFollowFeedback]`, `[UserDetailOperations.kt:loadNextUserDetailPage]` - `SessionRequestGuard` 引き渡し対応のフォロー／解除トグル処理およびフォロー系タブの追加ページ読込拡張関数。
- `[UserHeaderSection.kt:UserHeaderSection]` - アイコン・ニックネーム・ID（`registeredVersion` の `(...)` 表記および `isPremium` 取得後の「プレミアム会員／一般会員」表示付き）・フォロー中/フォロワー数・共通 `HycoFollowButton`・フォローエラー通知・`DescriptionLinkParser(..., linkColor = HycoTheme.colors.primary)` 折りたたみ概要文・常駐 `HycoUrlShareSheet` を備えるプロフィールヘッダー。
- `[UserItemDetailView.kt:UserItemDetailView]` / `[UserDetailDrillDown.kt:UserDetailDrillDownContent]` - `CollectionDetailState` 連携のシリーズ／公開マイリストドリルダウン一覧（API 返却順維持・並び替え操作なし・エラー維持/再試行・複合行キー・`isPublic` 共有制限・`onVideoItemClick` 対応）。
- `[UserRelationshipTab.kt:UserFolloweesTab]`, `[UserRelationshipTab.kt:UserFollowersTab]`, `[UserRelationshipTab.kt:UserRelationshipUsersTab]` - `HycoCard(contentPadding = PaddingValues(12.dp))` を用いる無限スクロールフォロー中／フォロワー一覧。
- `[UserTabViews.kt:UserSeriesTab]`, `[UserTabViews.kt:UserMylistsTab]` - `HycoCard(contentPadding = PaddingValues(12.dp))`・`HycoTheme.colors` によるシリーズ／公開マイリストタブ。

## Invariants
- `[UserDetailSheet.kt:UserDetailSheet]` は `HycoModalBottomSheet` コンテンツ内に `BackHandler(enabled = visible && (hasDrillDown || canPopStack))` を配置し、シート全体が閉じる前にシリーズ／マイリスト詳細や `userStack` を 1 階層ずつ戻す（再帰モーダル抑止）。またシート非表示・閉鎖・ヘッダー遷移・ユーザー切替・セッション交代時に `clearDrillDown()` / `dispose()` で進行中ジョブを破棄する。
- `[UserDetailSheet.kt:UserDetailSheet]` の通常「動画」タブタップは単発再生（`onVideoClick`）、ショートタブタップは `filter { it.isShort }` 適用後のキュー付きショート再生（`onShortClick`）を維持し、シリーズ詳細・マイリスト詳細のドリルダウンタップのみ `onCollectionVideoClick` または `LocalCollectionQueuePlayHandler` 経由でコレクション再生キューへ渡す。
- `[UserDetailState.kt:UserDetailState]` は `loadInitial()` でプロフィール／本人判定／フォロー状態（`SessionRequestGuard` 付き）／シリーズ／公開マイリストと、`videoPaging` / `shortPaging` の 1 ページ目取得を独立したジョブで並列開始する。フォロー中/フォロワーのみ `ensureFolloweesLoaded()` / `ensureFollowersLoaded()` で遅延読込する。
- `[UserRelationshipTab.kt:UserRelationshipUsersTab]` は末尾から 3 件以内、 `[UserVideoTabContent.kt:UserVideoTabContent]` は表示中タブ・現在ページ・末尾位置・空一覧時の `hasMore` を監視して `onLoadMore()` / `loadMore()` を発火する。

## Side Effects
- `[UserDetailState.kt:UserDetailState]`・`[UserDetailOperations.kt]` は `CloudLibraryRepository`（`getOwnerProfile`, `getOwnerVideos`, `getOwnerShorts`, `getOwnerSeries`, `getOwnerPublicMylists`, `getFollowingUsers`, `getFollowers`, `getVideoCollection`）および `InteractionRepository`（`isUserFollowed`, `followUser`, `unfollowUser`）経由で非同期通信を実行する。
- `[UserDetailSheet.kt:UserDetailSheet]` and `[UserHeaderSection.kt:UserHeaderSection]` open external links via `LocalUriHandler.openUri` and launch `HycoUrlShareSheet` for sharing/clipboard actions.

## Verification
- Run: `./gradlew :app:assembleDebug`
