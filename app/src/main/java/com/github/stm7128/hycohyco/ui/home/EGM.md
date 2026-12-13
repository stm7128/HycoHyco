# ui/home

## Overview
Implements the main Home screen of HycoHyco, presenting four video discovery feeds (`RECOMMEND`, `RANKING`, `FOLLOW`, `SHORTS`) with pull-to-refresh, ranking genre/term filtering, direct video ID playback, and asynchronous metadata enrichment for follow timeline items.

## Interface
- `[HomeViewModel.kt:HomeRankingUiState]` - Sealed UI state (`Loading`, `Success`, `Error`) for the genre ranking tab.
- `[HomeSessionOperations.kt]` - `AccountSessionTracker` によるセッション監視・切替時フィードリセット・フォロータイムライン詳細補完（`enrichFollowFeedInternal`）拡張。
- `[HomeViewModel.kt:HomeViewModel]` - ViewModel exposing `homeMode`, `selectedGenre`, `selectedTerm`, `uiState`, `isRankingRefreshing`, `isUserLoggedIn`, `recommendFeed`, `isRecommendLoading`, `recommendError`, `followFeed`, `isFollowLoading`, `followError`, `shortsFeed`, `isShortsLoading`, `shortsError`, and actions `selectHomeMode`, `selectGenre`, `selectTerm`, `refresh`, `loadRecommendFeed`, `loadShortsFeed`, `loadFollowFeed`（注入可能な `scope` 統一）。
- `[HomeScreen.kt:HomeScreen]` - Root home composable switching between `HomeMode` tabs and providing direct video ID playback input under `HomeMode.RANKING`.
- `[HomeRecommendFeedView.kt:HomeRecommendFeedView]` - Recommended videos feed with horizontal recommended tag chips and per-item reason tag badges.
- `[HomeFollowFeedView.kt:HomeFollowFeedView]` - Logged-in follow timeline feed (or login prompt when unauthenticated).
- `[HomeFollowFeedView.kt:HomeRefreshButton]` - `internal` shared header refresh button displaying a spinner during loading.
- `[HomeShortsFeedView.kt:HomeShortsFeedView]` - 2-column 9:16 vertical grid feed for recommended Nico Shorts（`HomeShortGridCard` に長押し＋右上丸ケバブボタン `⋮` を搭載し、再生数バッジを左上に配置）.
- Subdirectories: None.

## Invariants
- `[HomeViewModel.kt:HomeViewModel.init]` - Reads `themeRepository?.themeSettings?.first()?.defaultHomeMode` (defaulting to `HomeMode.RANKING`) before dispatching the first feed request, preventing unnecessary ranking fetches when another default tab is configured.
- `[HomeViewModel.kt:HomeViewModel.selectGenre]` / `[HomeViewModel.kt:HomeViewModel.selectTerm]` - Skip network reloads when the requested genre/term is already selected and `uiState` is `HomeRankingUiState.Success`.
- `[HomeViewModel.kt:HomeViewModel.loadRanking]` / `[HomeViewModel.kt:HomeViewModel.loadRecommendFeed]` / `[HomeViewModel.kt:HomeViewModel.loadShortsFeed]` / `[HomeViewModel.kt:HomeViewModel.loadFollowFeed]` - Cancel any prior in-flight `Job` (`rankingJob`, `recommendJob`, `shortsJob`, `followJob`) before launching a new fetch; `[HomeViewModel.kt:HomeViewModel.enrichFollowFeed]` similarly cancels `enrichJob`.
- `[HomeViewModel.kt:HomeViewModel.enrichFollowFeed]` - Requests `videoRepository.getVideoSummaries` only for items with `viewCounter <= 0` absent from `videoSummaryCache`, and `[HomeViewModel.kt:HomeViewModel.mergeFollowSummary]` preserves non-blank, non-`ID:` owner names.
- `[HomeFollowFeedView.kt:HomeFollowFeedView]` - Gates timeline rendering behind `isUserLoggedIn`; when false, renders an actionable login prompt (`LocalLoginLauncher`) instead of feed items.
- `[HomeScreen.kt]` / `[HomeRecommendFeedView.kt]` / `[HomeFollowFeedView.kt]` / `[HomeShortsFeedView.kt]` - 進捗表示・テキストボタン・配色のすべてに `HycoProgressIndicator`・`HycoTextButton`・`HycoTheme.colors` を使用する（Stage 1 隔離準拠）。
- `[HomeRecommendFeedView.kt:HomeRecommendFeedView]` / `[HomeFollowFeedView.kt:HomeFollowFeedView]` - Route clicks on short items (`video.isShort`) to `onOpenShort` with the filtered short queue and regular videos to `onPlayVideo`.

## Side Effects
- `[HomeViewModel.kt:HomeViewModel]` - Collects `themeRepository?.themeSettings` once and observes `sessionTracker.state` continuously in `scope`（セッション切替時は `recommendFeed` / おすすめタグ / `followFeed` / `shortsFeed` と進行中 Job を即座にクリアしてから必要に応じ再取得し、推奨取得に失敗しても旧アカウントの結果を残さない）。
- `[HomeViewModel.kt:HomeViewModel]` - Executes network requests via `videoRepository` (`getHomeRecommendFeed`, `getRecommendedShorts`, `getGenreRanking`, `getVideoSummaries` with `SessionRequestGuard`) and `cloudLibraryRepository` (`getFollowFeed`).
- `[HomeViewModel.kt:HomeViewModel.videoSummaryCache]` - Populates an in-memory `[BoundedSummaryCache]` (`maxEntries = 500` LRU, cleared on session switch), mutates `MutableStateFlow` states, and writes logs via `[SafeLog.kt:safeLogD]` / `[SafeLog.kt:safeLogE]`.

## Verification
- Run: `./gradlew :app:assembleDebug`
