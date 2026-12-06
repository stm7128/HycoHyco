# ui/search

## Overview
Implements video, tag, short, and user search for HycoHyco, including local search history/popular tag discovery, URL/ID direct-jump shortcuts, 14-option sort selection, pull-to-refresh, and infinite-scroll pagination.

## Interface
- `[SearchViewModel.kt:SearchUiState]` - Sealed UI state (`Idle`, `Loading`, `Success`, `UserSuccess(users, hasMore, isLoadingMore)`, `Empty`, `Error`).
- `[SearchViewModel.kt:SearchViewModel]` - ViewModel exposing `query`, `target`, `sort`, `isShortsTagSearch`, `uiState`, `isRefreshing`, `searchHistory`, and actions `onQueryChange`, `onTargetChange`, `onSortChange`, `search`, `refresh`, `loadNextPage`, `searchTag`, `togglePinSearch`, `deleteSearchHistory`, `clearSearchHistory`.
- `[SearchScreen.kt:SearchScreen]` - 検索バー・`DirectVideoJumpCard`・`SearchTarget` チップ行・独立した右寄せ配置の並び替えバー行（`SearchSortSelectorButton`、ラベルなし・ユーザー検索時非表示）・`SearchResultsContent`・`HycoAnimatedOverlaySlot` 経由の `UserDetailSheet` を統合する検索ルート画面。
- `[DirectVideoJumpCard.kt:DirectVideoJumpCard]` - Conditional direct navigation card powered by `NicoUrlParser.parse(query)` for video, short, user, mylist, and series inputs.
- `[SearchHistorySection.kt:POPULAR_TAGS]` / `[SearchHistorySection.kt:SearchHistorySection]` - Pinned/recent search history chips and preset popular tags displayed when `SearchUiState.Idle`.
- `[SearchSortSelector.kt:SearchSortSelectorButton]` / `[SearchSortSelector.kt:SearchSortBottomSheet]` - 並び替え選択ピルと常駐 `HycoModalBottomSheet`（`visible` 契約）による `SearchSort.entries` セレクター。
- `[UserSearchViews.kt:UserSearchResultList]` / `[UserSearchViews.kt:UserSearchItemCard]` - `HycoCard(contentPadding = PaddingValues(12.dp))` と `HycoTheme.colors` を用いるユーザー検索結果一覧およびカード。一覧は動画検索と同様に末尾 3 件手前で `onLoadMore` を自動発火し、下部に `HycoProgressIndicator` / 「さらに読み込む」ボタンを表示する。
- `[SearchResultsContent.kt:SearchResultsContent]` - `internal` state dispatcher and infinite-scroll `LazyColumn`.
- Subdirectories: None.

## Invariants
- `[SearchViewModel.kt:SearchViewModel.onQueryChange]` / `[SearchViewModel.kt:SearchViewModel.onTargetChange]` - Clear `_isShortsTagSearch` to `false` on manual query edits or target tab changes; `[SearchViewModel.kt:SearchViewModel.searchTag]` sets `_isShortsTagSearch = isShorts` and switches `target` to `SearchTarget.SHORTS` or `SearchTarget.TAG_EXACT`.
- `[SearchViewModel.kt:SearchViewModel.search]` - Blank trimmed queries reset `uiState` to `SearchUiState.Idle` and `isRefreshing` to `false` without executing network requests; valid queries cancel prior `loadMoreJob` and `searchJob` and reset `currentOffset = 0`, `currentShortPage = 1`.
- `[SearchViewModel.kt:SearchViewModel.loadNextPage]` - For non-user targets, runs only when `uiState` is `SearchUiState.Success` with `hasMore == true`, `!isLoadingMore`, and non-blank query; deduplicates appended items via `.distinctBy { it.contentId }` and sets `hasMore = nextList.size >= pageSize` (`pageSize = 30`). For `SearchTarget.USER` it delegates to `loadNextUserPage`, which requires `SearchUiState.UserSuccess` with `hasMore == true`, calls `searchUsers(query, currentUserOffset)`, advances `currentUserOffset = page.nextOffset`, deduplicates via `.distinctBy { it.id }`, and keeps the existing list on failure.
- `[SearchResultsContent.kt:SearchResultsContent]` - Triggers `onLoadMore` automatically when `lastVisible >= totalItems - 3`, and routes clicks on `SearchTarget.SHORTS` or `video.isShort` to `onOpenShort`.
- `[SearchScreen.kt:SearchScreen]` - Hides `SearchSortSelectorButton` when `target == SearchTarget.USER`.
- `[DirectVideoJumpCard.kt:DirectVideoJumpCard]` - Emits no UI when `NicoUrlParser.parse(query)` returns `null`.

## Side Effects
- `[SearchViewModel.kt:SearchViewModel]` - Observes `libraryRepository.getSearchHistory()` continuously in `viewModelScope`; mutates local search history via `libraryRepository` (`recordSearch`, `togglePinSearch`, `deleteSearch`, `clearSearchHistory`).
- `[SearchViewModel.kt:SearchViewModel]` - Executes network requests via `videoRepository.searchVideos`, `videoRepository.searchShorts`, and `cloudLibraryRepository.searchUsers`, and logs pagination errors via `android.util.Log`.
- `[SearchScreen.kt:SearchScreen]` - Clears keyboard focus via `LocalFocusManager.current.clearFocus()` on search actions, history selection, and popular tag clicks.

## Verification
- Run: `./gradlew :app:testDebugUnitTest :app:assembleDebug`
