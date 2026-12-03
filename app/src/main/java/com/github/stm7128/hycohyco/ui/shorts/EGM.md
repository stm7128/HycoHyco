# ui/shorts

## Overview
Implements the full-screen vertical-swipe Nico Shorts player (`VerticalPager`) for HycoHyco, managing ExoPlayer session isolation per settled page, portrait danmaku rendering, 2-page lookahead prefetching, queue extension, likes/follows/comments/nicoru/tag editing, playlist saving, and offline downloads.

## Interface
- `[ShortsUiState.kt:ShortPageCache]` - Prefetch cache model holding `VideoDetail`, `VideoStreamSession`, raw comments, `DanmakuRenderItem`s, and 300,000 ms TTL (`isExpired`).
- `[ShortsUiState.kt:ShortsUiState]` - Immutable UI state for overlay mode, short queue, active detail/comments/danmaku, interaction flags, downloads map, and sheet visibility.
- `[ShortsViewModel.kt:ShortsViewModel]` - ViewModel coordinating `NicoPlaybackManager`, `pageCache`, `openShortById`, `ensureTabFeedLoaded`, `onPageSettled`, `togglePlayPause`, `seekTo`, `toggleDanmaku`, `stopShortsPlayback`, `closeOverlay`.
- `[ShortsQueueOperations.kt]` - `internal` `ShortsViewModel` extensions (`openShortByIdInternal`, `ensureTabFeedLoadedInternal`, `fetchShortPageData`, `prefetchNextShort`, `extendQueueFromSeed`, `saveHistoryIfNeeded`, `refreshOwnerFollowState`, `refreshActiveCommentsFilter`, `createPlaceholderSummary`).
- `[ShortsInteractionOperations.kt]` - `ShortsViewModel` extensions for interactions and sheets (`toggleLike`, `dismissLikeThanks`, `toggleFollowOwner`, `submitComment`, `toggleNicoru`, `toggleCommentSheet`, `toggleCommentInput`, `toggleShareSheet`, `toggleDetailSheet`, `clearFeedbackMessage`, `downloadActiveShort`, `togglePlaylistSheet`, `addToWatchLater`, `addToMylist`, `addToLocalPlaylist`, `createPlaylistAndAdd`).
- `[ShortsTagOperations.kt]` - `ShortsViewModel` tag extensions (`addTag`, `deleteTag`, and `internal` `enrichTagsWithNicodic`).
- `[ShortsPagerScreen.kt:ShortsPagerScreen]` - 全画面 `VerticalPager` 視聴画面。フレーム補間再生位置（`animPositionMs`）、`HycoProgressIndicator(overVideoContent)`、一時停止フィードバック、`!hasActiveOverlay` ガード付き `BackHandler` を統括。
- `[ShortPageContent.kt:ShortPageContent]` - `internal` per-page composable binding an isolated `TextureView`-backed `PlayerView` and `DanmakuCanvas`.
- `[ShortsOverlayControls.kt:ShortsOverlayControls]` - Overlay HUD displaying top bar, right-side action column, bottom-left metadata/base-video card, and seek bar.
- `[ShortsControlComponents.kt]` - `internal` `ShortsTopBar`、`ShortActionButton`、カスタム `Canvas`+`pointerInput` 実装の極細シークバー `ShortsBottomSeekBar`、および `formatCompactNumber`。
- `[ShortsDialogsAndSheets.kt:ShortsDialogsAndSheets]` - 詳細・コメント・コメント投稿・プレイリスト・共有・お礼・ユーザープロフィール全 7 シート／ダイアログを `HycoAnimatedOverlaySlot`／常駐 `visible` でホスト。
- `[ShortsDetailSheet.kt:ShortsDetailSheet]` - `HycoModalBottomSheet`（必須 `visible: Boolean` 常駐契約）で全文タイトル・統計・投稿者・保存カード（`contentPadding = PaddingValues(12.dp)`）・ピン留め本編動画・編集可能タグ・`DescriptionLinkParser(..., linkColor = HycoTheme.colors.primary)` を表示。
- `[ShortsCommentSheet.kt:ShortsCommentSheet]` - `HycoModalBottomSheet`（必須 `visible: Boolean` 常駐契約）でコメント一覧・タップシーク・ニコる・投稿導線を表示。
- `[ShortDetailDownloadCard.kt:ShortDetailDownloadCard]` - `internal` download status and enqueue card (`VIDEO_AND_DANMAKU` / `AUDIO_ONLY_AND_DANMAKU`).
- Subdirectories: None.

## Invariants
- `[ShortPageContent.kt:ShortPageContent]` - Binds `AndroidView` (`PlayerView`) and `DanmakuCanvas` only when `isCurrentSettled && uiState.errorMessage == null`, and resets `pv.keepScreenOn = false; pv.player = null` in `onRelease` to prevent `TextureView` blackouts/races across adjacent pager pages.
- `[ShortsViewModel.kt:ShortsViewModel.onPageSettled]` / `[ShortsViewModel.kt:ShortsViewModel.stopShortsPlayback]` - Ignore duplicate settle calls for the active `(index, contentId)`; save `prevRepeatOne` and `prevSpeed` on session start, enable single-video repeat (`setRepeatOne(true)`) during shorts playback, and restore `prevRepeatOne`/`prevSpeed` before stopping `playbackManager`.
- `[ShortsViewModel.kt:ShortsViewModel.getPageCache]` / `[ShortsViewModel.kt:ShortsViewModel.putPageCache]` - Enforce 300,000 ms TTL eviction and a 20-entry cap (evicting oldest `cachedAt`); `[ShortsQueueOperations.kt:prefetchNextShort]` deduplicates concurrent prefetches via `prefetchingIds`.
- `[ShortsQueueOperations.kt:extendQueueFromSeed]` - Serializes extension via `extendJob?.isActive == true` and deduplicates new items against existing `items` by `contentId`.
- `[ShortsInteractionOperations.kt]` / `[ShortsTagOperations.kt:mutateShortTag]` - Guard mutations via `isLikeSubmitting`, `isFollowSubmitting`, `isCommentSubmitting`, and `isTagSubmitting`; `[ShortsInteractionOperations.kt:toggleNicoru]` ignores `"temp_"` placeholder `nicoruId`s and rolls back optimistic UI state on API failure.
- `[ShortsPagerScreen.kt:ShortsPagerScreen]` - Triggers programmatic pager jumps exclusively via `uiState.scrollRequestToken` so swipe gestures do not conflict with state updates.

## Side Effects
- `[ShortsViewModel.kt:ShortsViewModel]` - Observes `playerPreferencesDataSource` (`danmakuSettings`, `useNicovideoGay`), `ngPreferencesDataSource.ngConfig`, `libraryRepository.getPlaylists()`, and `offlineDownloadManager?.allDownloads`; persists danmaku settings in `toggleDanmaku()` via `playerPreferencesDataSource.setDanmakuSettings`; controls `NicoPlaybackManager` (`prepareAndPlay`, `stop`, `togglePlayPause`, `seekTo`, `setRepeatOne`, `setPlaybackSpeed`).
- `[ShortsQueueOperations.kt]` / `[ShortsInteractionOperations.kt]` / `[ShortsTagOperations.kt]` - Execute network calls via `videoRepository`, `interactionRepository`, and `cloudLibraryRepository`; write watch progress and local playlists via `libraryRepository`; enqueue downloads via `offlineDownloadManager.enqueueDownload`.
- `[ShortsPagerScreen.kt:ShortsPagerScreen]` - Displays Android `Toast` for `uiState.feedbackMessage` and clears it via `clearFeedbackMessage()`.
- `[ShortsDetailSheet.kt:ShortsDetailSheet]` - Opens external URLs via `LocalUriHandler.current.openUri(url)`.

## Verification
- Run: `./gradlew :app:assembleDebug`
