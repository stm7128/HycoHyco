# ui/user

## Overview
Creator/user profile modal sheet package supporting user info display, clickable HTML descriptions, paginated uploaded videos, series/mylist drill-down views, and followee/follower navigation stacks.

## Interface
- `[UserDetailSheet.kt:UserDetailSheet]` - `HycoModalBottomSheet`（必須 `visible: Boolean` 常駐契約）＋`HycoTabRow(scrollable = true)` により 5 タブ（動画・シリーズ・マイリスト・フォロー中・フォロワー）・ドリルダウン・`HycoAnimatedOverlaySlot` 経由の共有シートを統合。
- `[UserDetailState.kt:UserDetailState]`, `[UserDetailState.kt:rememberUserDetailState]` - State and pagination holder backed by `CloudLibraryRepository`.
- `[UserHeaderSection.kt:UserHeaderSection]` - アイコン・ニックネーム・ID・フォロー数・`DescriptionLinkParser(..., linkColor = HycoTheme.colors.primary)` 折りたたみ概要文・常駐 `HycoUrlShareSheet` を備えるプロフィールヘッダー。
- `[UserItemDetailView.kt:UserItemDetailView]` - `HycoProgressIndicator`・`HycoTheme.colors` によるシリーズ／マイリスト内動画ドリルダウン一覧。
- `[UserRelationshipTab.kt:UserFolloweesTab]`, `[UserRelationshipTab.kt:UserFollowersTab]`, `[UserRelationshipTab.kt:UserRelationshipUsersTab]` - `HycoCard(contentPadding = PaddingValues(12.dp))` を用いる無限スクロールフォロー中／フォロワー一覧。
- `[UserTabViews.kt:UserVideosTab]`, `[UserTabViews.kt:UserSeriesTab]`, `[UserTabViews.kt:UserMylistsTab]` - `HycoCard(contentPadding = PaddingValues(12.dp))`・`HycoProgressIndicator`・`HycoTheme.colors` による投稿動画／シリーズ／公開マイリストタブ。

## Invariants
- `[UserDetailSheet.kt:UserDetailSheet]` は `HycoModalBottomSheet` コンテンツ内に `BackHandler(enabled = visible && (hasDrillDown || canPopStack))` を配置し、シート全体が閉じる前にシリーズ／マイリスト詳細や `userStack` を 1 階層ずつ戻す（再帰モーダル抑止）。
- `[UserDetailState.kt:UserDetailState]` fetches profile, videos page 1, series, and public mylists concurrently in `loadInitial()`, lazily loads followees/followers once via `ensureFolloweesLoaded()` / `ensureFollowersLoaded()`, deduplicates paginated appends, and cancels any prior `detailJob` on `selectSeries` / `selectMylist`.
- `[UserRelationshipTab.kt:UserRelationshipUsersTab]` and `[UserTabViews.kt:UserVideosTab]` trigger `onLoadMore()` when the last visible item index reaches `total - 3` while `hasMore && !isLoadingMore`.

## Side Effects
- `[UserDetailState.kt:UserDetailState]` performs asynchronous network/repository reads via `CloudLibraryRepository` (`getOwnerProfile`, `getOwnerVideos`, `getOwnerSeries`, `getOwnerPublicMylists`, `getFollowingUsers`, `getFollowers`, `getSeriesVideos`, `getMylistVideos`).
- `[UserDetailSheet.kt:UserDetailSheet]` and `[UserHeaderSection.kt:UserHeaderSection]` open external links via `LocalUriHandler.openUri` and launch `HycoUrlShareSheet` for sharing/clipboard actions.

## Verification
- Run: `./gradlew :app:assembleDebug`
