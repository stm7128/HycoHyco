# ui/user

## Overview
Creator/user profile modal sheet package supporting user info display, clickable HTML descriptions, paginated uploaded videos, series/mylist drill-down views, and followee/follower navigation stacks.

## Interface
- `[UserDetailSheet.kt:UserDetailSheet]` - `HycoModalBottomSheet`（必須 `visible: Boolean` 常駐契約）＋`HycoTabRow(scrollable = true)` により 6 タブ（動画・ショート・シリーズ・マイリスト・フォロー中・フォロワー）・ドリルダウン・`onShortClick`（キュー引き継ぎ）・`HycoAnimatedOverlaySlot` 経由の共有シートを統合。
- `[UserDetailState.kt:UserDetailState]`, `[UserDetailState.kt:rememberUserDetailState]` - `CloudLibraryRepository` バックエンドの状態・ページネーション保持クラス（通常動画・ショート並列読込＆追加読込対応）。
- `[UserHeaderSection.kt:UserHeaderSection]` - アイコン・ニックネーム・ID・フォロー数・`DescriptionLinkParser(..., linkColor = HycoTheme.colors.primary)` 折りたたみ概要文・常駐 `HycoUrlShareSheet` を備えるプロフィールヘッダー。
- `[UserItemDetailView.kt:UserItemDetailView]` - `HycoProgressIndicator`・`HycoTheme.colors` によるシリーズ／マイリスト内動画ドリルダウン一覧（`onVideoItemClick` 対応）。
- `[UserRelationshipTab.kt:UserFolloweesTab]`, `[UserRelationshipTab.kt:UserFollowersTab]`, `[UserRelationshipTab.kt:UserRelationshipUsersTab]` - `HycoCard(contentPadding = PaddingValues(12.dp))` を用いる無限スクロールフォロー中／フォロワー一覧。
- `[UserTabViews.kt:UserVideosTab]`, `[UserTabViews.kt:UserSeriesTab]`, `[UserTabViews.kt:UserMylistsTab]` - `HycoCard(contentPadding = PaddingValues(12.dp))`・`HycoProgressIndicator`・`HycoTheme.colors` による投稿動画／ショート（リスト表示・`onVideoItemClick` 対応）／シリーズ／公開マイリストタブ。

## Invariants
- `[UserDetailSheet.kt:UserDetailSheet]` は `HycoModalBottomSheet` コンテンツ内に `BackHandler(enabled = visible && (hasDrillDown || canPopStack))` を配置し、シート全体が閉じる前にシリーズ／マイリスト詳細や `userStack` を 1 階層ずつ戻す（再帰モーダル抑止）。
- `[UserDetailState.kt:UserDetailState]` は `loadInitial()` でプロフィール・投稿動画 1 ページ目・ショート 1 ページ目・シリーズ・公開マイリストを並列取得し、フォロー中/フォロワーのみ `ensureFolloweesLoaded()` / `ensureFollowersLoaded()` で遅延読込する。また `videos` / `shorts` / `followees` / `followers` の追加読込時は `contentId` / `id` で重複除外し、前回の `detailJob` を `selectSeries` / `selectMylist` 時にキャンセルする。
- `[UserRelationshipTab.kt:UserRelationshipUsersTab]` および `[UserTabViews.kt:UserVideosTab]` は末尾から 3 件以内（`lastVisible >= total - 3`）到達時に `hasMore && !isLoadingMore` なら `onLoadMore()` を発火する。

## Side Effects
- `[UserDetailState.kt:UserDetailState]` は `CloudLibraryRepository`（`getOwnerProfile`, `getOwnerVideos`, `getOwnerShorts`, `getOwnerSeries`, `getOwnerPublicMylists`, `getFollowingUsers`, `getFollowers`, `getSeriesVideos`, `getMylistVideos`）経由で非同期通信を実行する。
- `[UserDetailSheet.kt:UserDetailSheet]` and `[UserHeaderSection.kt:UserHeaderSection]` open external links via `LocalUriHandler.openUri` and launch `HycoUrlShareSheet` for sharing/clipboard actions.

## Verification
- Run: `./gradlew :app:assembleDebug`
