# Player UI (`ui/player`)

## Overview
Implements the video player presentation layer, state orchestration, layouts (expanded single-pane, wide two-pane, fullscreen with side panel, floating mini-player, and Picture-in-Picture), interactive playback controls, danmaku heatmap seek bars, comment/NG/past-log management, series autoplay, and interaction sheets/dialogs for HycoHyco. Coordinates Media3 playback (`NicoPlaybackManager`), domain repositories, and user preferences via `PlayerViewModel` and `PlayerUiState`.

## Interface
- **State & ViewModel**:
  - `[PlayerUiState.kt:PlayerUiState]`, `[PlayerUiState.kt:PlayerDisplayMode]`, `[PlayerUiState.kt:PlayerBottomTab]`
  - `[PlayerViewModel.kt:PlayerViewModel]` (`uiState`, `playbackManager`, `sleepTimerManager`, `playVideo`, `downloadCurrentVideo`, `togglePlayPause`, `seekTo`, `seekBy`, `setPlaybackSpeed`, `setSpeed`, `setRepeatOne`, `toggleSettingsSheet`, `changeQuality`, `expandPlayer`, `minimizePlayer`, `toggleControlsVisibility`, `closePlayer`, `retryCurrentVideo`, `setBottomTab`, `clearUserFeedbackMessage`)
- **ViewModel Operation Extensions**:
  - `[PlayerPlaybackControls.kt:setPlaybackQueue]`, `[PlayerPlaybackControls.kt:playNextInQueue]`, `[PlayerPlaybackControls.kt:toggleDanmaku]`, `[PlayerPlaybackControls.kt:setDanmakuAlpha]`, `[PlayerPlaybackControls.kt:setDanmakuScale]`, `[PlayerPlaybackControls.kt:setDanmakuSpeedScale]`, `[PlayerPlaybackControls.kt:setDanmakuAreaMode]`, `[PlayerPlaybackControls.kt:updateDanmakuSettings]`, `[PlayerPlaybackControls.kt:updateNgConfig]`, `[PlayerPlaybackControls.kt:addNgUserId]`, `[PlayerPlaybackControls.kt:addNgWord]`, `[PlayerPlaybackControls.kt:setGestureMode]`, `[PlayerPlaybackControls.kt:setDoubleTapSeekSeconds]`, `[PlayerPlaybackControls.kt:setUseNicovideoGay]`, `[PlayerPlaybackControls.kt:setSleepTimerMode]`, `[PlayerPlaybackControls.kt:setCoexistAudio]`, `[PlayerPlaybackControls.kt:setAutoEnterPip]`, `[PlayerPlaybackControls.kt:setResumePlaybackEnabled]`
  - `[PlayerInteractionOperations.kt:toggleLike]`, `[PlayerInteractionOperations.kt:dismissLikeThanksMessage]`, `[PlayerInteractionOperations.kt:toggleFollowOwner]`, `[PlayerInteractionOperations.kt:syncOwnerFollowStatus]`, `[PlayerInteractionOperations.kt:toggleCommentInputSheet]`, `[PlayerInteractionOperations.kt:submitComment]`, `[PlayerInteractionOperations.kt:deleteComment]`
  - `[PlayerNicoruOperations.kt:toggleNicoru]`
  - `[PlayerPastLogOperations.kt:loadPastComments]`, `[PlayerPastLogOperations.kt:resetToLatestComments]`
  - `[PlayerPlaylistOperations.kt:toggleAddToPlaylistSheet]`, `[PlayerPlaylistOperations.kt:loadUserMylists]`, `[PlayerPlaylistOperations.kt:addCurrentVideoToWatchLater]`, `[PlayerPlaylistOperations.kt:addCurrentVideoToMylist]`, `[PlayerPlaylistOperations.kt:addCurrentVideoToPlaylist]`, `[PlayerPlaylistOperations.kt:createPlaylistAndAddCurrentVideo]`, `[PlayerPlaylistOperations.kt:clearPlaylistMessage]`
  - `[PlayerSeriesOperations.kt:setAutoplayEnabled]`, `[PlayerSeriesOperations.kt:toggleAutoplay]`, `[PlayerSeriesOperations.kt:handleSeriesPlaybackEnded]`, `[PlayerSeriesOperations.kt:startNextVideoCountdown]`, `[PlayerSeriesOperations.kt:cancelNextVideoCountdown]`, `[PlayerSeriesOperations.kt:playNextSeriesVideo]`, `[PlayerSeriesOperations.kt:playPrevSeriesVideo]`
  - `[PlayerTagOperations.kt:addTag]`, `[PlayerTagOperations.kt:deleteTag]`
- **Helpers & Parsers**:
  - `[PlayerOfflinePlaybackHelper.kt:PlayerOfflinePlaybackHelper]` (`createOfflineVideoDetail`, `buildOfflineDanmaku`, `startOfflinePlayback`, `playOffline`)
  - `[PlayerPlaylistHelper.kt:PlayerPlaylistHelper]` (`addVideoToPlaylist`, `createAndAdd`)
  - `[PlayerQualityResolver.kt:PlayerQualityResolver]` (`resolveQualityPreference`)
  - `[PlayerRecommendOperations.kt:PlayerRecommendOperations]` (`loadRecommendVideos`)
  - `[PlayerResumeHelper.kt:PlayerResumeHelper]` (`saveCurrentProgress`, `restoreResumePosition`)
  - `[PipHelper.kt:PipHelper]` (`enterPip`)
  - `[DanmakuHeatmapHelper.kt:DanmakuHeatmapHelper]` (`BUCKET_COUNT`, `calculateHeatmapDensity`, `drawHeatmapWave`)
  - `[DescriptionLinkParser.kt:DescriptionLinkHandlers]`, `[DescriptionLinkParser.kt:DescriptionLinkParser]` (`parseDescription`)
  - `[VideoChapterBar.kt:ChapterItem]`, `[VideoChapterBar.kt:ChapterParser]` (`parse`), `[VideoChapterBar.kt:VideoChapterBar]`
- **Containers, Layouts & Surfaces**:
  - `[PlayerSheetContent.kt:PlayerSheetContent]`
  - `[PlayerSinglePaneLayout.kt:PlayerSinglePaneLayout]`
  - `[PlayerTwoPaneLayout.kt:PlayerResponsiveLayout]`, `[PlayerTwoPaneLayout.kt:PlayerTwoPaneLayout]`
  - `[FullscreenPlayerContainer.kt:FullscreenPlayerContainer]`
  - `[FullscreenSidePanel.kt:FullscreenSidePanel]`, `[FullscreenRecommendList.kt:SidePanelRecommendList]` (internal)
  - `[FloatingMiniPlayer.kt:FloatingMiniPlayer]`
  - `[PlayerPredictiveBack.kt:PlayerPredictiveBackState]`, `[PlayerPredictiveBack.kt:rememberPlayerPredictiveBackState]`, `[PlayerPredictiveBack.kt:PlayerPredictiveBackHandler]`, `[PlayerPredictiveBack.kt:playerPredictiveBackGraphics]`
  - `[VideoPlayerSurface.kt:VideoPlayerSurface]`, `[VideoPlayerControlsOverlay.kt:VideoPlayerControlsOverlay]`
  - `[HycoVideoSeekBar.kt:HycoVideoSeekBar]`, `[HycoVideoSeekBar.kt:MiniBottomProgressBar]`, `[HycoVideoSeekBar.kt:formatDuration]`, `[InteractiveMiniBottomSeekBar.kt:InteractiveMiniBottomSeekBar]`
  - `[NextVideoCountdownOverlay.kt:NextVideoCountdownOverlay]`, `[PlayerFeedbackOverlay.kt:PlayerFeedbackOverlay]`
- **Info, Comments, Recommends & Sheets/Dialogs**:
  - `[VideoInfoSection.kt:VideoInfoSection]`, `[VideoOwnerCard.kt:VideoOwnerCard]`, `[SeriesSection.kt:SeriesSection]`, `[PlayerBottomTabs.kt:PlayerBottomTabs]`, `[RecommendVideoSection.kt:RecommendVideoSection]`
  - `[CommentListSection.kt:CommentListSection]`, `[CommentListHeader.kt:CommentListHeader]`, `[CommentRowItem.kt:CommentRowItem]`, `[DanmakuSettingsPanel.kt:DanmakuSettingsPanel]`
  - `[PlayerDialogsAndSheets.kt:PlayerDialogsAndSheets]`, `[PlayerSettingsSheet.kt:PlayerSettingsSheet]`, `[PlayerSettingsTimerSection.kt:PlayerSettingsTimerSection]`, `[PlayerSettingsPlaybackOptionsSection.kt:PlayerSettingsPlaybackOptionsSection]`, `[PlayerSettingsDownloadSection.kt:PlayerSettingsDownloadSection]`, `[PlayerSettingsQualitySection.kt:PlayerSettingsQualitySection]`
  - `[AddToPlaylistSheet.kt:AddToPlaylistSheet]`, `[CommentInputSheet.kt:CommentInputSheet]`, `[CommentNgSheet.kt:CommentNgSheet]`, `[CommentDeleteDialog.kt:CommentDeleteDialog]`, `[LikeThanksDialog.kt:LikeThanksDialog]`, `[PastCommentDatePickerDialog.kt:PastLogActiveBanner]`, `[PastCommentDatePickerDialog.kt:PastCommentDatePickerDialog]`, `[PlayerShareSheet.kt:PlayerShareSheet]`

## Invariants
- **Exclusive ExoPlayer surface binding**: `[VideoPlayerSurface.kt:VideoPlayerSurface]` and `[FloatingMiniPlayer.kt:FloatingMiniPlayer]` attach `exoPlayer` to `PlayerView` only when `isSurfaceActive` is `true` and clear `view.player = null` when inactive or released (`onDispose`/`onRelease`). `[PlayerSheetContent.kt:PlayerSheetContent]` sets `isSurfaceActive = isInPip || uiState.displayMode == PlayerDisplayMode.EXPANDED`.
- **NG filter before danmaku layout**: Every update to comments or NG configuration (`[PlayerViewModel.kt:PlayerViewModel]`, `[PlayerInteractionOperations.kt:submitComment]`, `[PlayerInteractionOperations.kt:deleteComment]`, `[PlayerPastLogOperations.kt:loadCommentsWithTimestamp]`, `[PlayerOfflinePlaybackHelper.kt:buildOfflineDanmaku]`) applies `CommentNgFilter.filter` before `DanmakuLayoutEngine.buildRenderItems`.
- **Frame-synchronized danmaku clock**: `[VideoPlayerSurface.kt:VideoPlayerSurface]` interpolates `animPositionMs` per frame via `withFrameMillis` scaled by `playbackSpeed`, resyncing when drift exceeds `300L` ms. `[FloatingMiniPlayer.kt:FloatingMiniPlayer]` samples `exoPlayer.currentPosition` in `withFrameMillis`.
- **Resume position preservation**: `[PlayerResumeHelper.kt:PlayerResumeHelper.saveCurrentProgress]` preserves the existing position via `libraryRepository.getLastPosition` if `playbackState.currentPositionMs <= 0L`. `[PlayerResumeHelper.kt:PlayerResumeHelper.restoreResumePosition]` auto-seeks only when `lastPos in 5001L until (durationMs - 5000L)` unless `initialPositionMs > 0L` is provided.
- **Queue/series end-of-playback order**: On `PlaybackState.Ended` with `!isRepeatOne`, `[PlayerViewModel.kt:PlayerViewModel]` advances `playbackQueue` via `[PlayerPlaybackControls.kt:playNextInQueue]` first; only when empty does it invoke `[PlayerSeriesOperations.kt:handleSeriesPlaybackEnded]`. `[PlayerViewModel.kt:togglePlayPause]` and `[PlayerViewModel.kt:seekTo]` cancel any active series countdown.
- **Optimistic update & concurrency guards**: `[PlayerInteractionOperations.kt:submitComment]` inserts a `temp_my_*` item and rolls back on failure; `[PlayerNicoruOperations.kt:toggleNicoru]` ignores taps while `nicoruId?.startsWith("temp_") == true` and rolls back on failure. `[PlayerInteractionOperations.kt:toggleLike]`, `[PlayerInteractionOperations.kt:toggleFollowOwner]`, and `[PlayerTagOperations.kt:addTag]`/`[PlayerTagOperations.kt:deleteTag]` guard re-entry via `isLikeSubmitting`, `isFollowSubmitting`, and `isTagSubmitting`.
- **Offline mode restrictions**: `[PlayerPastLogOperations.kt:loadPastComments]` and `[PlayerTagOperations.kt:addTag]`/`[PlayerTagOperations.kt:deleteTag]` abort and emit `userFeedbackMessage` when `isOfflineMode` is `true`.
- **Fullscreen back priority & PiP ratio bounds**: `[FullscreenPlayerContainer.kt:FullscreenPlayerContainer]` closes the side panel on `BackHandler` before exiting fullscreen and resets `isSidePanelOpen = false` when `!isFullscreen`. `[PipHelper.kt:PipHelper.enterPip]` targets API 26+ when not already in PiP and falls back to `16:9` if the ratio is outside `0.42f..2.38f`.
- **Zero-allocation heatmap & JST past-log bounds**: `[DanmakuHeatmapHelper.kt:DanmakuHeatmapHelper]` reuses a single `cachedPath` over `BUCKET_COUNT = 60` buckets. `[PastCommentDatePickerDialog.kt:PastCommentDatePickerDialog]` restricts selectable dates to `2007..currentYear` (up to today in `Asia/Tokyo`) and emits `23:59:59` JST UNIX seconds.

## Side Effects
- **Media3 & Foreground Service**: `[PlayerViewModel.kt:playVideo]` starts `HycoPlaybackService`, stops prior playback, and drives `NicoPlaybackManager` (`prepareAndPlay`, `prepareAndPlayLocal`, `seekTo`, `seekBy`, `setPlaybackSpeed`, `setRepeatOne`, `setAudioCoexistence`, `stop`).
- **Network / API Mutations**: `[PlayerViewModel.kt:PlayerViewModel]`, `[PlayerInteractionOperations.kt]`, `[PlayerNicoruOperations.kt]`, `[PlayerPastLogOperations.kt]`, `[PlayerPlaylistOperations.kt]`, `[PlayerRecommendOperations.kt]`, and `[PlayerTagOperations.kt]` perform asynchronous repository calls for watch/stream sessions, comments, past logs, recommendations, likes, user follows, nicoru, mylists/watch-later, tags, and Nicodic metadata enrichment.
- **Persistence & Downloads**: `[PlayerResumeHelper.kt:PlayerResumeHelper]` and `[PlayerPlaylistHelper.kt:PlayerPlaylistHelper]` write watch history and local playlists via `LibraryRepository`. `[PlayerPlaybackControls.kt]` and `[PlayerSeriesOperations.kt]` write settings to `PlayerPreferencesDataSource` (with a `150L` ms debounce for danmaku alpha changes) and `NgPreferencesDataSource`. `[PlayerViewModel.kt:downloadCurrentVideo]` enqueues jobs in `OfflineDownloadManager`.
- **Android Platform Side Effects**: `[PipHelper.kt:PipHelper.enterPip]` calls `Activity.enterPictureInPictureMode`; `[VideoInfoSection.kt:VideoInfoSection]` triggers PiP and opens external URIs via `LocalUriHandler.openUri`; `[PlayerShareSheet.kt:PlayerShareSheet]` launches `Intent.ACTION_SEND` chooser, writes to `ClipboardManager`, and shows `Toast`; `[VideoPlayerSurface.kt:VideoPlayerSurface]` and `[FloatingMiniPlayer.kt:FloatingMiniPlayer]` mutate `View.keepScreenOn`.

## Verification
- Run: `./gradlew :app:assembleDebug`
