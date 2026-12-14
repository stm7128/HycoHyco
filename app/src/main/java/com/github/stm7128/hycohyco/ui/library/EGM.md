# ui/library

## Overview
Implements the Library feature of HycoHyco, unifying local device watch history, local playlists, offline downloads, and authenticated Niconico cloud resources (cloud watch history, like history, passive/active nicoru history, Watch Later, and official mylists including standalone deep-link mylist sheets).

## Interface
- `[LibraryUiState.kt:LibrarySubTab]` - Top-level tab enum (`HISTORY`, `MYLIST`, `DOWNLOADS`).
- `[LibraryUiState.kt:HistorySubTab]` - History sub-tab enum (`LOCAL`, `CLOUD_WATCH`, `CLOUD_LIKE`, `CLOUD_NICORU_PASSIVE`, `CLOUD_NICORU_ACTIVE`).
- `[LibraryUiState.kt:MylistSubTab]` - Mylist sub-tab enum (`LOCAL`, `WATCH_LATER`, `CLOUD_MYLIST`).
- `[LibraryUiState.kt:LibraryUiState]` - Immutable UI state for local/cloud history, playlists, mylists, downloads, shared `[LibrarySelectionState.kt:LibrarySelectionState]`, pagination cursors/append errors (`*LoadMoreError`), cloud list/detail errors (`watchLaterError`, `cloudMylistsError`, `cloudMylistDetailError`), per-scope 429 cooldown (`cloudRateLimitUntilMs`), deferred tab-return reload scopes (`dirtyCloudScopes`), and transient `actionMessage`.
- `[LibrarySelectionState.kt:LibrarySelectionScope]`, `[LibrarySelectionState.kt:LibrarySelectionState]` - ライブラリ共通選択状態（常に `selectedKeys ⊆ visibleKeys` を維持し、不可視化・空集合で自動終了。`isCloudSelectionScope()` でセッション切替時強制解除対象を識別）。
- `[LibrarySelectionBar.kt:LibrarySelectionBar]`, `[LibrarySelectionBar.kt:LibraryBatchActionConfirmDialog]` - ライブラリ共通の選択操作バーおよび破壊的確認ダイアログ。
- `[LibraryBatchDeleteOperations.kt]` - `enterSelectionMode`, `toggleSelectionKey`, `toggleSelectAllOrClear`, `pruneSelection`, `exitSelectionMode`, `deleteSingleDownload`, `buildSingleDownloadDeleteMessage`, `deleteSelectedDownloads`, `buildBatchDownloadDeleteMessage` 拡張。
- `[LibraryBatchConfirmController.kt]` - `BatchConfirmSnapshot`, `BatchConfirmResolution`, `resolveBatchConfirmAction`, `LibraryVerifiedBatchConfirmDialog`（8 画面共通の確定時再照合・`isBusy` 伝達・空一覧時自動閉じる）および `resolveLibraryBackDecision`（6 段階 BackHandler 優先順位）。
- `[LibrarySessionOperations.kt]` - `AccountSessionTracker` によるセッション切替監視・`switchLibrarySubTab()`・進行中クラウド Job 全キャンセル・クラウド状態リセット・`currentSessionGuard()` / `isSessionCurrent()` 拡張。
- `[LibraryViewModel.kt:LibraryViewModel]` - ViewModel managing local/offline state, metadata enrichment, and tab navigation (`selectSubTab`, `deleteDownload(target: DownloadDeleteTarget)`, `deleteHistoryItem`, `clearAllHistory`, `openPlaylistDetail`, `closePlaylistDetail`, `createPlaylist`, `deletePlaylist`, `removeVideoFromPlaylist`).すべてのコルーチン起動を注入可能な `scope` へ統一済み。
- `[LibraryCloudHistoryOperations.kt]` - `LibraryViewModel` extensions for cloud watch/like history tabs, synchronous cancellation/loading flag reset (`cancelCloudHistoryRequests`), request-generation matching (`launchCloudHistoryRequest`), batch-mutation suppression guards, and manual-retry append errors (`selectHistorySubTab`, `refreshSelectedHistoryIfCloud`, `loadHistoryTabIfNeeded`, `loadCloudWatchHistory`, `loadCloudLikeHistory`).
- `[LibraryCloudNicoruHistoryOperations.kt]` - `LibraryViewModel` extensions for passive/active nicoru history loading and owner filter (`toggleNicoruByVideoOwner`, `loadNicoruPassiveHistory`, `loadNicoruActiveHistory`).
- `[LibraryCloudMylistOperations.kt]` - `LibraryViewModel` extensions for Watch Later and cloud mylists fetch/navigation (`selectMylistSubTab`, `refreshCloudData`, `openCloudMylist`, `closeCloudMylist`, `clearActionMessage`).
- `[LibraryCloudSingleActions.kt]` - `LibraryViewModel` single-item cloud mutations & official mylist CRUD (`launchCloudSingleMutation`, `createCloudMylist`, `updateCloudMylist`, `deleteCloudMylist`, `deleteWatchLaterItem`, `deleteCloudMylistItem`, `deleteCloudWatchHistoryItem`, `clearAllCloudWatchHistory`, `unlikeHistoryVideo`, `deleteNicoruSendHistory`), unified under `CloudBatchCoordinator.mutationMutex` + `CoroutineStart.UNDISPATCHED`.
- `[LibraryScreen.kt:LibraryScreen]` - Top-level composable routing between detail views and main library sub-tabs.
- `[LibraryTabContainers.kt:HistoryContainer]` / `[LibraryTabContainers.kt:MylistContainer]` - `internal` sub-tab containers enforcing login gating for cloud tabs.
- `[WatchHistoryViews.kt:HistoryListView]` / `[WatchHistoryViews.kt:toVideoSummary]` - Local watch history list with clear-all dialog and summary mapper.
- `[CloudHistoryViews.kt:CloudWatchHistoryView]` / `[CloudHistoryViews.kt:CloudLikeHistoryView]` - Paginated cloud watch and like history views.
- `[CloudNicoruHistoryViews.kt:CloudNicoruHistoryView]` / `[CloudNicoruHistoryCard.kt:NicoruHistoryCard]` - Paginated passive/active nicoru history view and `internal` item card.
- `[CloudHistoryPagingComponents.kt]` - `internal` `CloudHistoryStateScaffold`, `shouldAutoLoadMore`, `EndlessScrollEffect`（`loadMoreError != null` で自動再要求停止）, `pagingFooterItem`（手動「再試行」表示）, `CloudEmptyErrorState`, and `CloudInlineErrorBanner`.
- `[PlaylistViews.kt:PlaylistListView]` / `[PlaylistDetailView.kt:PlaylistDetailView]` / `[PlaylistDetailView.kt:toVideoSummary]` / `[PlaylistDetailView.kt:resolveDisplayedPlaylistVideoIds]` - Local playlist management, sorting, and display-ordered sequential/shuffle playback views.
- `[PlaylistViews.kt:PlaylistRenameDialog]` を一覧と詳細で共用する。`[LocalPlaylistReorderHelper.kt:movePlaylistItem]` で位置と連番を更新し、`[LibraryViewModel.kt:LibraryViewModel.movePlaylistVideo]` が順序を即時表示して保存し、失敗時は保存済み順へ戻す。
- `[MylistEditorDialog.kt:MylistEditorDialog]` が公式マイリストの名前・説明・公開設定を編集する。`[LibraryCloudMylistOperations.kt]` は操作成功時に一覧・詳細を更新して再取得し、削除した一覧を表示中なら詳細を閉じる。
- `[BatchDownloadSheet.kt:BatchDownloadSheet]` はローカルプレイリスト・あとで見る・公式マイリストで共用する。対象件数・スキップ件数を表示し、選択した保存種別で一括予約して結果を通知する。
- `[DownloadListFilter.kt:filterDownloadedVideos]` はタイトル・投稿者・動画 ID で検索し、「ダウンロード済み」(`COMPLETED`)・保存種別または進行・失敗（`PAUSED` は既存互換のため `ALL` および種別フィルタのみ表示）で絞り込む。`[DownloadViews.kt:DownloadListView]` は空結果から条件を解除でき、ヘッダー「選択」／カード長押しから選択一括削除（解放容量表示・確定時最新対象再検証付き）を提供する。
- `[CloudLibraryViews.kt:CloudMylistListView]` / `[WatchLaterListView.kt:WatchLaterListView]` / `[CloudMylistDetailView.kt:CloudMylistDetailView]` - Cloud Watch Later (`onVideoClickWithQueue` 対応) and mylist list/detail views (`onVideoClickWithQueue` 対応) with sorting and URL sharing.
- `[MylistDetailSheet.kt:MylistDetailSheet]` - `HycoModalBottomSheet`（必須 `visible: Boolean` 常駐契約・Koin で `CloudLibraryRepository` 注入・内部 `HycoUrlShareSheet` 常駐）による単体マイリスト表示シート。
- `[DownloadViews.kt:DownloadListView]` / `[DownloadItemCard.kt:DownloadItemCard]` - 合計容量・`HycoLinearProgressIndicator`・`HycoCard(contentPadding)` を用いるオフライン保存一覧／カード。
- Subdirectories: None.

## Invariants
- 履歴全削除・いいね解除・ニコる解除の確認ダイアログ（`[WatchHistoryViews.kt]`・`[CloudHistoryViews.kt]`・`[CloudNicoruHistoryViews.kt]`）は `HycoAlertDialog`／`HycoAnimatedOverlaySlot` で常駐管理し、`[MylistDetailSheet.kt:MylistDetailSheet]` は `LaunchedEffect(mylistId, visible)` により表示時のみ再読込する。
- `[WatchHistoryViews.kt]`・`[CloudHistoryViews.kt]`・`[CloudLibraryViews.kt]`・`[CloudMylistDetailView.kt]`・`[PlaylistDetailView.kt]` の各動画カードにおける個別削除・いいね解除操作は `VideoItemCard(contextActions = ...)`（および「あとで見る」一覧の `hideWatchLaterAction = true`）経由で右上 `⋮`／長押し共通アクションシートへ統合する。
- `[LibraryViewModel.kt:LibraryViewModel.selectSubTab]` / `[LibrarySessionOperations.kt:switchLibrarySubTab]` / `[LibraryCloudHistoryOperations.kt:selectHistorySubTab]` / `[LibraryCloudMylistOperations.kt:selectMylistSubTab]` / `[LibraryCloudMylistOperations.kt:closeCloudMylist]` - Cancel active `cloudHistoryJob` or `cloudMylistJob`, advance request generations (`cloudHistoryRequestId` / `cloudMylistRequestId`), synchronously reset loading flags to prevent stale responses or hung spinners, and clear stale detail results when switching mylist details (`A -> B`).
- `[LibraryScreen.kt:LibraryScreen]` - Registers `BackHandler` via `resolveLibraryBackDecision()` respecting priority order: batch download sheet > inner dialog > active selection mode (`isBusy` consumes event without exiting) > playlist reorder mode > playlist/mylist detail > default back, and wires `DisposableEffect` cleanup + `isPlaylistReorderMode` state.
- `[LibraryTabContainers.kt:HistoryContainer]` / `[LibraryTabContainers.kt:MylistContainer]` - Render an actionable `LoginPromptBox` (`LocalLoginLauncher`) instead of cloud content when `!uiState.isUserLoggedIn`, while keeping `LOCAL` tabs accessible offline.
- `[LibraryCloudHistoryOperations.kt]` / `[LibraryCloudNicoruHistoryOperations.kt]` - Guard against concurrent loads, match `cloudHistoryRequestId` + `SessionRequestGuard` before state/finally cleanup, preserve existing items & cursor while exposing `*LoadMoreError` on append failures (`EndlessScrollEffect` stops automatic retries until manual retry), and deduplicate merged lists by `itemId`, `contentId`, or `id`.
- `[LibraryViewModel.kt:LibraryViewModel.enrichHistoryItems]` / `[LibraryViewModel.kt:LibraryViewModel.enrichPlaylistVideos]` - Only fetch summaries for items with `viewCounter <= 0` absent from `videoSummaryCache` (`[BoundedSummaryCache.kt:BoundedSummaryCache]`, LRU max 500 entries; invalidates entries on `deleteHistoryItem` / `clearAllHistory` / `removeVideoFromPlaylist`), preserving non-`ID:` owner names.
- `[LibraryViewModel.kt:LibraryViewModel]` は保存完了項目のメディアとコメントのバイト数を `allDownloads` の受信一覧から集計し、一覧と合計を同じ状態更新で反映する。
- `[WatchLaterListView.kt]`・`[CloudMylistDetailView.kt]`・`[MylistDetailSheet.kt]` は動画タップ時に表示済み（ソート後）一覧を `onVideoClickWithQueue` 経由でコレクション再生キューへ渡す。ローカルプレイリスト (`[PlaylistDetailView.kt:PlaylistDetailView]`) も「全曲再生」・個別動画タップの双方で画面表示中のソート順（`sortedSummaries`）を基準に連続再生し、手動並べ替えで保存された `orderIndex` は破壊しない。
- `[MylistDetailSheet.kt:MylistDetailSheet]` - Falls back to `repo.getMylistVideos(mylistId)` if `repo.getMylistDetail(mylistId)` fails before entering the error state.

## Side Effects
- `[LibrarySessionOperations.kt:observeAccountSession]` - セッション交代時は進行中のクラウド履歴／マイリスト／編集 Job をキャンセルし、公式マイリスト・詳細・あとで見る・4種クラウド履歴および読込済みフラグ・`cloudRateLimitUntilMs`・`dirtyCloudScopes`・クラウド側選択状態（`isBusy == true` 含む）を即座に初期化する（端末ローカル履歴・ローカルプレイリスト・オフライン保存とローカル側 `isBusy` 選択は維持）。遅延クラウド応答も `SessionRequestGuard` 一致時のみ反映する。
- `[LibraryViewModel.kt:LibraryViewModel]` - Observes `libraryRepository.getWatchHistory`, `libraryRepository.getPlaylists`, `offlineDownloadManager?.allDownloads`, and `sessionTracker.state` in `scope`; mutates local storage (`deleteWatchHistory`, `clearAllWatchHistory`, `createPlaylist`, `deletePlaylist`, `removeVideoFromPlaylist`) and deletes offline files via `offlineDownloadManager?.deleteDownload`.
- `[LibraryCloudSingleActions.kt]` / `[LibraryCloudBatchActions.kt]` - Perform optimistic UI deletions/CRUD under `CloudBatchCoordinator.mutationMutex` + `CoroutineStart.UNDISPATCHED` + `operationId` ownership, cancelling concurrent cloud loads on start, suppressing auto-paging during busy/429 cooldown, deferring off-tab reloads to `dirtyCloudScopes`, and reloading outside the Mutex unlock boundary.
- `[LibraryScreen.kt:LibraryScreen]` - Displays Android `Toast` messages from `uiState.actionMessage` and clears them via `clearActionMessage()`.
- `[MylistDetailSheet.kt:MylistDetailSheet]` - Fetches remote mylist details/videos directly via `CloudLibraryRepository`.

## Verification
- Run: `./gradlew :app:assembleDebug`
