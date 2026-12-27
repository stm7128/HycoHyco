# ui/search

## Overview
Implements video, tag, short, and user search for HycoHyco, including local search history/popular tag discovery, URL/ID direct-jump shortcuts, 14-option sort selection, pull-to-refresh, and infinite-scroll pagination.

## Interface
- `[SearchViewModel.kt:SearchUiState]` - 履歴、読込中、結果、空、初回エラーを表す。動画とユーザーの結果には、一覧を保持したまま表示する更新・次ページのエラーを含む。
- `[SearchViewModel.kt:SearchViewModel]` - ViewModel exposing `query`, `target`, `sort`, `isShortsTagSearch`, `uiState`, `isRefreshing`, `searchHistory`, and actions `onQueryChange`, `onTargetChange`, `onSortChange`, `search`, `refresh`, `loadNextPage`, `searchTag`, `togglePinSearch`, `deleteSearchHistory`, `clearSearchHistory`.
- `[SearchScreen.kt:SearchScreen]` - 検索バー・`DirectVideoJumpCard`・`SearchTarget` チップ行・タグ検索確定時のワンタップ「タグウォッチに追加／解除」チップ・独立した右寄せ配置の並び替えバー行（`SearchSortSelectorButton`、ラベルなし・ユーザー検索時非表示）・`SearchResultsContent`・`HycoAnimatedOverlaySlot` 経由の `UserDetailSheet` を統合する検索ルート画面。IME 検索確定時は `[NicoUrlParser.parseDirectSearchInput]` が単独の URL / ID と一致する場合のみ直接遷移し、複合キーワード検索は通常検索へ進める。
- `[DirectVideoJumpCard.kt:DirectVideoJumpCard]` - Conditional direct navigation card powered by `NicoUrlParser.parse(query)` for video, short, user, mylist, and series inputs.
- `[SearchHistorySection.kt:POPULAR_TAGS]` / `[SearchHistorySection.kt:SearchHistorySection]` - Pinned/recent search history chips and preset popular tags displayed when `SearchUiState.Idle`.
- `[SearchSortSelector.kt:SearchSortSelectorButton]` / `[SearchSortSelector.kt:SearchSortBottomSheet]` - 並び替え選択ピルと常駐 `HycoModalBottomSheet`（`visible` 契約）による `SearchSort.entries` セレクター。
- `[SearchFilterSupport.kt:SearchRequest]` - 確定済み検索条件と詳細絞り込み条件を保持する。`[SearchFilterSheet.kt:SearchFilterSheet]` が下書きを編集中だけ保持し、適用時に `[SearchViewModel.kt:SearchViewModel.applyFilterCriteria]` が確定する。
- `[UserSearchViews.kt:UserSearchResultList]` / `[UserSearchViews.kt:UserSearchItemCard]` - `HycoCard(contentPadding = PaddingValues(12.dp))` と `HycoTheme.colors` を用いるユーザー検索結果一覧およびカード。一覧は動画検索と同様に末尾 3 件手前で `onLoadMore` を自動発火し、下部に `HycoProgressIndicator` / 「さらに読み込む」ボタンを表示する。
- `[SearchResultsContent.kt:SearchResultsContent]` - 状態に対応した画面と無限スクロールを表示する。更新・次ページの失敗は一覧の上に表示し、再試行は失敗した操作を呼び直す。
- Subdirectories: None.

## Invariants
- `[SearchViewModel.kt:SearchViewModel.onQueryChange]` / `[SearchViewModel.kt:SearchViewModel.onTargetChange]` - Clear `_isShortsTagSearch` to `false` on manual query edits or target tab changes; `[SearchViewModel.kt:SearchViewModel.searchTag]` sets `_isShortsTagSearch = isShorts` and switches `target` to `SearchTarget.SHORTS` or `SearchTarget.TAG_EXACT`.
- `[SearchViewModel.kt:SearchViewModel.search]` - 検索語・対象・並び順・ショートのタグ検索フラグ・詳細絞り込み条件を確定し、以前の検索と追加取得をキャンセルする。空白で確定した場合は履歴に戻る。
- `[SearchViewModel.kt:SearchViewModel.loadNextPage]` / `[SearchViewModel.kt:SearchViewModel.refresh]` - 入力欄の編集内容から独立した確定済みの条件を使う。検索要求が成功した場合だけ、動画のオフセット・ショートのページ番号・ユーザーの次のオフセットを進める。追加取得は ID の重複を除き、更新・追加取得に失敗した場合は一覧とページ位置を保つ。
- `[SearchResultsContent.kt:SearchResultsContent]` - 末尾の手前 3 件で次ページを自動取得する。更新中または一覧にエラーがある場合は自動取得を抑止する。ショートのクリックは `onOpenShort` へ渡す。
- `[SearchScreen.kt:SearchScreen]` - 詳細絞り込みはキーワード・タグ検索に表示する。ユーザー検索では並び替えも非表示にする。対象を切り替えても適用済みの詳細条件は保持する。
- `[DirectVideoJumpCard.kt:DirectVideoJumpCard]` - Emits no UI when `NicoUrlParser.parse(query)` returns `null`.

## Side Effects
- `[SearchViewModel.kt:SearchViewModel]` - Observes `libraryRepository.getSearchHistory()` continuously in `viewModelScope`; mutates local search history via `libraryRepository` (`recordSearch`, `togglePinSearch`, `deleteSearch`, `clearSearchHistory`).
- `[SearchViewModel.kt:SearchViewModel]` - `videoRepository.searchVideos`、`videoRepository.searchShorts`、`cloudLibraryRepository.searchUsers` による検索結果を画面状態へ反映する。
- `[SearchScreen.kt:SearchScreen]` - Clears keyboard focus via `LocalFocusManager.current.clearFocus()` on search actions, history selection, and popular tag clicks.

## Verification
- Run: `./gradlew :app:testDebugUnitTest :app:assembleDebug`
