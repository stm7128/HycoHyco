# player

## Overview
Media playback subsystem built on Media3 `ExoPlayer`, managing Domand HLS streaming and local HLS/progressive playback, playback state polling, sleep timer scheduling, danmaku layout/rendering, player touch gestures, and background `MediaSessionService` integration.

## Interface
- `[NicoPlaybackTransitionGuard.kt:NicoPlaybackTransitionGuard]` - 単一 `ExoPlayer` 上での動画切替 `Transitioning` 状態機械（`transitionToken` 厳密一致・再生意図予約・外部停止ハンドラ登録・`Player.Listener` 委譲生成・切替先スナップショット生成）。
- `[NicoPlaybackSourceBuilder.kt:NicoPlaybackSourceBuilder]` - Domand HLS 再生用の `HlsMediaSource` ビルダー。
- `[PlaybackEngine.kt:PlaybackEngine]` - ViewModel・UI ヘルパー向けの最小再生エンジンインターフェース（`ExternalStopSnapshot`、`isTransitioning`, `durationMs`, `attachExternalStopHandler`, `detachExternalStopHandler`, `beginTransition`, `abortTransition`, `resolvePipControlState`, `prepareAndPlay(..., transitionToken): Boolean` 等）。
- `[NicoPlaybackManager.kt:NicoPlaybackManager]` - `PlaybackEngine` 実装の中核プレイヤーコントローラ（`exoPlayer: ExoPlayer`, `sleepTimerManager: SleepTimerManager?`, `release()` 等）。
- `[PlaybackSnapshotStore.kt:PlaybackSnapshotStore]` - `StateFlow<PlaybackSnapshot>` を公開し、`Player.Listener.onEvents` 等から得た再生状態・メタデータスナップショットを重複排除して配信するストア。
- `[PlaybackQueueBridge.kt:PlaybackQueueBridge]` - `player/` と `ui/player/` を疎結合につなぐキュー前後スキップ仲介ブリッジ（`QueueSkipAvailability` 配信）。
- `[PlaybackCommandDispatcher.kt:PlaybackCommandDispatcher]` - 再生サービスの安全起動集約と、`Dispatchers.Main.immediate` ＋ `MediaController` 優先によるウィジェット操作（再生/一時停止・シーク・実状態同期）を担うディスパッチャ。
- `[PlaybackCommandPolicies.kt:executeWidgetActionWithSession]` - `WidgetCommandResult`・`resolveWidgetCommandOutcome`・`resolvePlaybackToggleAction`・`resolveSeekTargetMs`・`startHycoPlaybackServiceSafely` および `Transitioning` 中（`mediaItemCount == 0` 含む）ウィジェット操作判定を集約したポリシーモジュール。
- `[LocalMediaSourceFactory.kt:LocalMediaSourceFactory]` - オフライン保存された HLS / 動画・音声ファイルから、存在・非空検証のうえ `mediaId` 付き `MediaSource` を構築する内部ヘルパー。
- `[SleepTimerManager.kt:SleepTimerMode]` - Enum defining timer modes `OFF`, `MIN_15`, `MIN_30`, `MIN_60`, and `END_OF_VIDEO`.
- `[SleepTimerManager.kt:SleepTimerManager]` - Sleep timer controller exposing `currentMode: StateFlow<SleepTimerMode>`, `remainingSeconds: StateFlow<Int?>`, `setTimer(mode)`, `onVideoEnded()`, `onRepeatCycleEnded()`, `consumePendingVideoEndStop()`, `clearPendingVideoEndStop()`, and `cancelTimer()`.
- [danmaku](./danmaku/EGM.md) - Virtual-canvas danmaku layout engine and zero-allocation Compose `Canvas` renderer.
- [gesture](./gesture/EGM.md) - Touch gesture overlay container (`PlayerGestureBox`) and HUD feedback (`PlayerGestureHud`).
- [model](./model/EGM.md) - `PlaybackState` sealed interface and state accessor extensions.
- [service](./service/EGM.md) - Foreground `HycoPlaybackService` and `HycoMediaNotificationProvider`.

## Invariants
- `[NicoPlaybackManager.kt:NicoPlaybackManager]` clamps playback speed to `[0.25f, 4.0f]` (`setPlaybackSpeed`), seek targets to `>= 0L` (`seekTo`) or `[0L, totalDur]` when `getResolvedDuration() > 0L` (`seekBy`), and reported `currentPositionMs`/`bufferedPositionMs` to `>= 0L`.
- `[NicoPlaybackManager.kt:NicoPlaybackManager.play]` seeks to `0L` when `exoPlayer.playbackState == Player.STATE_ENDED` or `exoPlayer.currentPosition >= duration` (for `duration > 0L`), and calls `exoPlayer.prepare()` if `exoPlayer.playbackState == Player.STATE_IDLE && exoPlayer.mediaItemCount > 0`.
- `[NicoPlaybackManager.kt:NicoPlaybackManager.updateState]` preserves an active `PlaybackState.Error` when `exoPlayer.playbackState == Player.STATE_IDLE`.
- `[NicoPlaybackManager.kt:NicoPlaybackManager.prepareAndPlayLocal]` validates that specified `masterPlaylistPath` or `videoFilePath`/`audioFilePath` files exist and are non-empty via `LocalMediaSourceFactory`, returning `false` before starting playback if missing or invalid.
- `[NicoPlaybackManager.kt:NicoPlaybackManager.handleSessionStop]` stops `ExoPlayer` after synchronously capturing `ExternalStopSnapshot(positionMs, durationMs, wasTransitioning)`, clears `transitionGuard` and media items, resets snapshots, and notifies all attached `externalStopHandlers` synchronously on Main.
- `[SleepTimerManager.kt:SleepTimerManager.setTimer]` cancels any existing `timerJob` and sets `currentMode` to `mode`; when `mode.minutes == null` (`OFF` or `END_OF_VIDEO`), it clears `remainingSeconds` to `null` and returns without starting a countdown (`currentMode` resets to `SleepTimerMode.OFF` when `mode == SleepTimerMode.OFF`, when a timed countdown finishes, or when `onVideoEnded()` / `onRepeatCycleEnded()` fires under `SleepTimerMode.END_OF_VIDEO`).

## Side Effects
- `[NicoPlaybackManager.kt:NicoPlaybackManager]` owns and mutates an `ExoPlayer` instance, configures `AudioAttributes` and audio focus handling (`setAudioCoexistence`), ensures `HycoPlaybackService` startup via `startHycoPlaybackServiceSafely` (logging failures without swallowing silently), delegates local `MediaSource` creation to `LocalMediaSourceFactory`, updates `PlaybackSnapshotStore` on snapshot-affecting `Player.Events` (`onEvents`) / `stop()` / `release()`, issues network HLS requests with `USER_AGENT` and optional `Cookie` (`domandBidCookie`), runs a `200L` ms polling coroutine on `Dispatchers.Main` (`startPositionPolling`), notifies `sleepTimerManager?.onVideoEnded()` on `Player.STATE_ENDED`, and notifies `sleepTimerManager?.onRepeatCycleEnded()` on `Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT`.
- `[PlaybackCommandDispatcher.kt:PlaybackCommandDispatcher]` runs widget playback commands on `Dispatchers.Main.immediate`, binds `HycoPlaybackService` via `MediaController` first (falling back to local `ExoPlayer` only when `mediaItemCount > 0` and `ensurePlaybackServiceStarted()` succeeds), and leaves confirmed state synchronization to `Player.Listener.onEvents` while returning `WidgetCommandResult` (`executed`, `shouldOpenApp`, `shouldResetWidget`).
- `[SleepTimerManager.kt:SleepTimerManager]` runs a `1000L` ms countdown coroutine on `Dispatchers.Main`, mutates `currentMode`/`remainingSeconds` `StateFlow`s, and calls the pause action on timer expiration or `onVideoEnded()` / `onRepeatCycleEnded()` under `SleepTimerMode.END_OF_VIDEO`.

## Verification
- Run: `./gradlew :app:assembleDebug`
