# ui/user

## Overview
Creator/user profile modal sheet package supporting user info display, clickable HTML descriptions, paginated uploaded videos, series/mylist drill-down views, and followee/follower navigation stacks.

## Interface
- `[UserDetailSheet.kt:UserDetailSheet]` - `ModalBottomSheet` hosting user header, 5 tabs (videos, series, mylists, followees, followers), drill-down view, and `HycoUrlShareSheet`.
- `[UserDetailState.kt:UserDetailState]`, `[UserDetailState.kt:rememberUserDetailState]` - State and pagination holder backed by `CloudLibraryRepository`.
- `[UserHeaderSection.kt:UserHeaderSection]` - Profile header with avatar, nickname, ID, follower/followee counts, expandable `DescriptionLinkParser` bio, and share trigger.
- `[UserItemDetailView.kt:UserItemDetailView]` - In-sheet drill-down video list view for a selected series or mylist.
- `[UserRelationshipTab.kt:UserFolloweesTab]`, `[UserRelationshipTab.kt:UserFollowersTab]`, `[UserRelationshipTab.kt:UserRelationshipUsersTab]` - Infinite-scroll user relationship list tabs.
- `[UserTabViews.kt:UserVideosTab]`, `[UserTabViews.kt:UserSeriesTab]`, `[UserTabViews.kt:UserMylistsTab]` - Uploaded videos (with `VideoSortBar` and infinite scroll), series list, and public mylists tabs.

## Invariants
- `[UserDetailSheet.kt:UserDetailSheet]` maintains an in-sheet `userStack` and uses `BackHandler(enabled = hasDrillDown || canPopStack)` to exit series/mylist drill-down before popping `userStack`, preventing recursive modal sheets.
- `[UserDetailState.kt:UserDetailState]` fetches profile, videos page 1, series, and public mylists concurrently in `loadInitial()`, lazily loads followees/followers once via `ensureFolloweesLoaded()` / `ensureFollowersLoaded()`, deduplicates paginated appends, and cancels any prior `detailJob` on `selectSeries` / `selectMylist`.
- `[UserRelationshipTab.kt:UserRelationshipUsersTab]` and `[UserTabViews.kt:UserVideosTab]` trigger `onLoadMore()` when the last visible item index reaches `total - 3` while `hasMore && !isLoadingMore`.

## Side Effects
- `[UserDetailState.kt:UserDetailState]` performs asynchronous network/repository reads via `CloudLibraryRepository` (`getOwnerProfile`, `getOwnerVideos`, `getOwnerSeries`, `getOwnerPublicMylists`, `getFollowingUsers`, `getFollowers`, `getSeriesVideos`, `getMylistVideos`).
- `[UserDetailSheet.kt:UserDetailSheet]` and `[UserHeaderSection.kt:UserHeaderSection]` open external links via `LocalUriHandler.openUri` and launch `HycoUrlShareSheet` for sharing/clipboard actions.

## Verification
- Run: `./gradlew :app:assembleDebug`
