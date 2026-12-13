# ui/user

## Overview
Creator/user profile modal sheet package supporting user info display, clickable HTML descriptions, paginated uploaded videos, series/mylist drill-down views, and followee/follower navigation stacks.

## Interface
- `[UserDetailSheet.kt:UserDetailSheet]` - `HycoModalBottomSheet`（必須 `visible: Boolean` 常駐契約）＋`HycoTabRow(scrollable = true)` により 6 タブ（動画・ショート・シリーズ・マイリスト・フォロー中・フォロワー）・ドリルダウン・`onShortClick`（キュー引き継ぎ）・シリーズ/マイリスト詳細専用の `onCollectionVideoClick` / `LocalCollectionQueuePlayHandler` キュー連携・`HycoAnimatedOverlaySlot` 経由の共有シート・フォロー状態連携を統合。
- `[UserDetailState.kt:UserDetailState]`, `[UserDetailState.kt:rememberUserDetailState]` - `CloudLibraryRepository`・`InteractionRepository`・`AuthRepository` 連携の状態・総数・フォロー可否・ページネーション保持クラス（`followeeCount` / `videosTotalCount` / `shortsTotalCount` 直接保持）。
- `[UserDetailOperations.kt:toggleFollow]`, `[UserDetailOperations.kt:dismissFollowFeedback]`, `[UserDetailOperations.kt:loadNextUserDetailPage]` - フォロー／解除トグル処理（二重送信抑止・フォロワー数即時±1更新・エラー保持）および各タブ共通の追加ページ読込拡張関数。
- `[UserHeaderSection.kt:UserHeaderSection]` - アイコン・ニックネーム・ID・フォロー中/フォロワー数・共通 `HycoFollowButton`・フォローエラー通知・`DescriptionLinkParser(..., linkColor = HycoTheme.colors.primary)` 折りたたみ概要文・常駐 `HycoUrlShareSheet` を備えるプロフィールヘッダー。
- `[UserItemDetailView.kt:UserItemDetailView]` - `HycoProgressIndicator`・`HycoTheme.colors` によるシリーズ／マイリスト内動画ドリルダウン一覧（`onVideoItemClick` 対応）。
- `[UserRelationshipTab.kt:UserFolloweesTab]`, `[UserRelationshipTab.kt:UserFollowersTab]`, `[UserRelationshipTab.kt:UserRelationshipUsersTab]` - `HycoCard(contentPadding = PaddingValues(12.dp))` を用いる無限スクロールフォロー中／フォロワー一覧。
- `[UserTabViews.kt:UserVideosTab]`, `[UserTabViews.kt:UserSeriesTab]`, `[UserTabViews.kt:UserMylistsTab]` - `HycoCard(contentPadding = PaddingValues(12.dp))`・`HycoProgressIndicator`・`HycoTheme.colors` による投稿動画／ショート（`totalCount` 指定対応・リスト表示・`onVideoItemClick` 対応）／シリーズ／公開マイリストタブ。

## Invariants
- `[UserDetailSheet.kt:UserDetailSheet]` は `HycoModalBottomSheet` コンテンツ内に `BackHandler(enabled = visible && (hasDrillDown || canPopStack))` を配置し、シート全体が閉じる前にシリーズ／マイリスト詳細や `userStack` を 1 階層ずつ戻す（再帰モーダル抑止）。
- `[UserDetailSheet.kt:UserDetailSheet]` の通常「動画」タブタップは単発再生（`onVideoClick`）を維持し、シリーズ詳細・マイリスト詳細のドリルダウンタップのみ `onCollectionVideoClick` または `LocalCollectionQueuePlayHandler` 経由でコレクション再生キューへ渡す。
- `[UserDetailState.kt:UserDetailState]` は `loadInitial()` で自分のユーザー判定 (`isSelfUser`)・フォロー状態 (`InteractionRepository.isUserFollowed`)・プロフィール・投稿動画 1 ページ目・ショート 1 ページ目・シリーズ・公開マイリストを並列取得し、フォロー中/フォロワーのみ `ensureFolloweesLoaded()` / `ensureFollowersLoaded()` で遅延読込する。動画・ショートは `totalCount` に基づき `hasMoreVideos` / `hasMoreShorts` を判定し、追加読込時は `contentId` / `id` で重複除外する。また前回の `detailJob` を `selectSeries` / `selectMylist` 時にキャンセルする。
- `[UserRelationshipTab.kt:UserRelationshipUsersTab]` および `[UserTabViews.kt:UserVideosTab]` は末尾から 3 件以内（`lastVisible >= total - 3`）到達時に `hasMore && !isLoadingMore` なら `onLoadMore()` を発火する。

## Side Effects
- `[UserDetailState.kt:UserDetailState]`・`[UserDetailOperations.kt]` は `CloudLibraryRepository`（`getOwnerProfile`, `getOwnerVideos`, `getOwnerShorts`, `getOwnerSeries`, `getOwnerPublicMylists`, `getFollowingUsers`, `getFollowers`, `getSeriesVideos`, `getMylistVideos`）および `InteractionRepository`（`isUserFollowed`, `followUser`, `unfollowUser`）経由で非同期通信を実行する。
- `[UserDetailSheet.kt:UserDetailSheet]` and `[UserHeaderSection.kt:UserHeaderSection]` open external links via `LocalUriHandler.openUri` and launch `HycoUrlShareSheet` for sharing/clipboard actions.

## Verification
- Run: `./gradlew :app:assembleDebug`
