# ui/home

## Overview
Implements the main Home screen of HycoHyco, presenting five video discovery feeds (`RECOMMEND`, `RANKING`, `FOLLOW`, `SHORTS`, `TAG_WATCH`) with pull-to-refresh, ranking genre/term filtering, tag watch management/pagination, direct video ID playback, and asynchronous metadata enrichment for follow timeline items.

## Interface
- `[HomeViewModel.kt:HomeRankingUiState]` - Sealed UI state (`Loading`, `Success`, `Error`) for the genre ranking tab.
- `[HomeTabsUiState.kt:HomeTabsUiState]`, `[HomeTabsUiState.kt:resolveHomeTabLayoutTransition]`, `[HomeTabsUiState.kt:observeHomeTabLayoutInternal]` - ホーム上部タブの表示対象列・選択中 ID・配置準備状態をまとめる UI 状態と、設定監視・初回確定/変更遷移・フィード起動制御拡張。
- `[HomeSessionOperations.kt]` - `AccountSessionTracker` によるセッション監視・切替時フィードリセット・フォロータイムライン詳細補完（`enrichFollowFeedInternal`）拡張。
- `[HomeViewModel.kt:HomeViewModel]` - ViewModel exposing `tabsUiState`, `homeMode`, `selectedGenre`, `selectedTerm`, `uiState`, `isRankingRefreshing`, `isUserLoggedIn`, `recommendFeed`, `isRecommendLoading`, `recommendError`, `followFeed`, `isFollowLoading`, `followError`, `shortsFeed`, `isShortsLoading`, `shortsError`, `tagWatchUiState`, and actions `selectHomeMode`, `selectGenre`, `selectTerm`, `refresh`, `retryTabLayoutObservation`, `loadRecommendFeed`, `loadShortsFeed`, `loadFollowFeed`, plus tag watch operations (`selectWatchTag`, `selectTagWatchSort`, `refreshTagWatch`, `loadNextTagWatchPage`, `addWatchedTag`, `removeWatchedTag`, `moveWatchedTag`, `clearTagWatchFeedback`)（注入可能な `scope` 統一・必須 `watchedTagPreferences` 注入対応）。
- `[HomeTabBar.kt:HomeTabBar]`, `[HomeTabBar.kt:HomeScreenTags]` - 表示タブ数に応じたタブ列表示（1件時は省略）およびタブ配置読込エラー時の再試行バナー。
- `[HomeRankingContent.kt:HomeRankingContent]` - 人気ランキングヘッダー・動画 ID 直接指定・ジャンル/期間選択・ランキング一覧コンポーザブル。
- `[HomeScreen.kt:HomeScreen]` - Root home composable resolving tab bar and feed content from `tabsUiState`.
- `[HomeRecommendFeedView.kt:HomeRecommendFeedView]` - Recommended videos feed with horizontal recommended tag chips and per-item reason tag badges.
- `[HomeFollowFeedView.kt:HomeFollowFeedView]` - Logged-in follow timeline feed (or login prompt when unauthenticated).
- `[HomeFollowFeedView.kt:HomeRefreshButton]` - `internal` shared header refresh button displaying a spinner during loading.
- `[HomeShortsFeedView.kt:HomeShortsFeedView]` - 2-column 9:16 vertical grid feed for recommended Nico Shorts（`HomeShortGridCard` に長押し＋右上丸ケバブボタン `⋮` を搭載し、再生数バッジを左上に配置）.
- `[HomeTagWatchOperations.kt]` / `[HomeTagWatchView.kt]` / `[HomeTagWatchManageSheet.kt]` - タグウォッチタブの状態管理・既存タグ検索 API（`SearchTarget.TAG_EXACT`）再利用・無限スクロール（切替時の `videos` / `hasMore` / `tagWatchOffset` クリア＆初回 `.distinctBy { it.contentId }`）・`combine` による `watchedTags` / `sortOption` 購読一本化・DataStore 書込例外捕捉（`CancellationException` 再送出＋フィードバック通知）・追加/上下並び替え/削除管理シート。
- Subdirectories: None.

## Invariants
- `[HomeViewModel.kt:HomeViewModel.init]` - 失敗を伝播する専用 `themeRepository?.homeTabLayout` を世代管理付きで継続監視し、初回設定到着前（`isLayoutReady == false`）は暫定ランキング取得や手動切替を行わない。初回失敗時は既定配置と固定エラー文言で再試行可能にし（保存処理・生例外露出なし）、再試行成功時は手動選択が無ければ保存済み起動先を適用、手動選択済みなら表示中に限り維持する。正常取得後の失敗時は直近配置と選択タブを維持し、再試行連打による多重購読を防ぎ `CancellationException` は再送出する。設定変更時は閲覧中タブが残っていれば維持して再取得せず、消えた場合のみ有効な起動先へ移る。`themeRepository == null` 構成は既定値で開始する。
- `[HomeViewModel.kt:HomeViewModel.selectGenre]` / `[HomeViewModel.kt:HomeViewModel.selectTerm]` - Skip network reloads when the requested genre/term is already selected and `uiState` is `HomeRankingUiState.Success`.
- `[HomeViewModel.kt:HomeViewModel.loadRanking]` / `[HomeViewModel.kt:HomeViewModel.loadRecommendFeed]` / `[HomeViewModel.kt:HomeViewModel.loadShortsFeed]` / `[HomeViewModel.kt:HomeViewModel.loadFollowFeed]` - Cancel any prior in-flight `Job` (`rankingJob`, `recommendJob`, `shortsJob`, `followJob`) before launching a new fetch; `[HomeViewModel.kt:HomeViewModel.enrichFollowFeed]` similarly cancels `enrichJob`.
- `[HomeViewModel.kt:HomeViewModel.enrichFollowFeed]` - Requests `videoRepository.getVideoSummaries` only for items with `viewCounter <= 0` absent from `videoSummaryCache`, and `[HomeViewModel.kt:HomeViewModel.mergeFollowSummary]` preserves non-blank, non-`ID:` owner names.
- `[HomeFollowFeedView.kt:HomeFollowFeedView]` - Gates timeline rendering behind `isUserLoggedIn`; when false, renders an actionable login prompt (`LocalLoginLauncher`) instead of feed items.
- `[HomeScreen.kt]` / `[HomeTabBar.kt]` / `[HomeRankingContent.kt]` / `[HomeRecommendFeedView.kt]` / `[HomeFollowFeedView.kt]` / `[HomeShortsFeedView.kt]` - 進捗表示・テキストボタン・配色のすべてに `HycoProgressIndicator`・`HycoTextButton`・`HycoTheme.colors` を使用する（Stage 4 隔離準拠）。
- `[HomeRecommendFeedView.kt:HomeRecommendFeedView]` / `[HomeFollowFeedView.kt:HomeFollowFeedView]` - Route clicks on short items (`video.isShort`) to `onOpenShort` with the filtered short queue and regular videos to `onPlayVideo`.

## Side Effects
- `[HomeViewModel.kt:HomeViewModel]` - `themeRepository?.themeSettings` の `homeTabLayout` 変更を継続監視し、`sessionTracker.state` と協調してセッション切替時は非表示分を含め `recommendFeed` / おすすめタグ / `followFeed` / `shortsFeed` と進行中 Job を即座にクリアしてから必要に応じ再取得する（ランキングのジャンル・期間条件は保持し、推奨取得に失敗しても旧アカウントの結果を残さない）。
- `[HomeViewModel.kt:HomeViewModel]` - Executes network requests via `videoRepository` (`getHomeRecommendFeed`, `getRecommendedShorts`, `getGenreRanking`, `getVideoSummaries` with `SessionRequestGuard`) and `cloudLibraryRepository` (`getFollowFeed`).
- `[HomeViewModel.kt:HomeViewModel.videoSummaryCache]` - Populates an in-memory `[BoundedSummaryCache]` (`maxEntries = 500` LRU, cleared on session switch), mutates `MutableStateFlow` states, and writes logs via `[SafeLog.kt:safeLogD]` / `[SafeLog.kt:safeLogE]`.
- `[HomeViewModel.kt:HomeViewModel]` - `watchedTagPreferences` の `watchedTags` / `sortOption` を `combine` で一本化購読し、タグ切替・並び替え切替時の再取得と追加／削除／並び替え／並び順保存を行う（書込例外は `CancellationException` を再送出した上でフィードバック表示へ変換）。

## Verification
- Run: `./gradlew :app:assembleDebug`
