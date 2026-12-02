# player

## Overview
Media playback subsystem built on Media3 `ExoPlayer`, managing Domand HLS streaming and local HLS/progressive playback, playback state polling, sleep timer scheduling, danmaku layout/rendering, player touch gestures, and background `MediaSessionService` integration.

## Interface
- `[NicoPlaybackManager.kt:NicoPlaybackManager]` - Central playback controller exposing `exoPlayer: ExoPlayer`, `sleepTimerManager: SleepTimerManager?`, `playbackState: StateFlow<PlaybackState>`, `isRepeatOne`, `currentPlaybackSpeed`, `setAudioCoexistence(enabled)`, `prepareAndPlay(...)`, `prepareAndPlayLocal(...)`, `pause()`, `play()`, `togglePlayPause()`, `seekTo(positionMs)`, `seekBy(deltaMs)`, `setPlaybackSpeed(speed)`, `setRepeatOne(enabled)`, `stop()`, and `release()`.
- `[SleepTimerManager.kt:SleepTimerMode]` - Enum defining timer modes `OFF`, `MIN_15`, `MIN_30`, `MIN_60`, and `END_OF_VIDEO`.
- `[SleepTimerManager.kt:SleepTimerManager]` - Sleep timer controller exposing `currentMode: StateFlow<SleepTimerMode>`, `remainingSeconds: StateFlow<Int?>`, `setTimer(mode)`, `onVideoEnded()`, and `cancelTimer()`.
- [danmaku](./danmaku/EGM.md) - Virtual-canvas danmaku layout engine and zero-allocation Compose `Canvas` renderer.
- [gesture](./gesture/EGM.md) - Touch gesture overlay container (`PlayerGestureBox`) and HUD feedback (`PlayerGestureHud`).
- [model](./model/EGM.md) - `PlaybackState` sealed interface and state accessor extensions.
- [service](./service/EGM.md) - Foreground `HycoPlaybackService` and `HycoMediaNotificationProvider`.

## Invariants
- `[NicoPlaybackManager.kt:NicoPlaybackManager]` clamps playback speed to `[0.25f, 4.0f]` (`setPlaybackSpeed`), seek targets to `>= 0L` (`seekTo`) or `[0L, totalDur]` when `getResolvedDuration() > 0L` (`seekBy`), and reported `currentPositionMs`/`bufferedPositionMs` to `>= 0L`.
- `[NicoPlaybackManager.kt:NicoPlaybackManager.play]` seeks to `0L` when `exoPlayer.playbackState == Player.STATE_ENDED` or `exoPlayer.currentPosition >= duration` (for `duration > 0L`), and calls `exoPlayer.prepare()` if `exoPlayer.playbackState == Player.STATE_IDLE && exoPlayer.mediaItemCount > 0`.
- `[NicoPlaybackManager.kt:NicoPlaybackManager.updateState]` preserves an active `PlaybackState.Error` when `exoPlayer.playbackState == Player.STATE_IDLE`.
- `[NicoPlaybackManager.kt:NicoPlaybackManager.prepareAndPlayLocal]` prefers `masterPlaylistPath` as an `HlsMediaSource` when non-blank and existing on disk, otherwise falls back to `ProgressiveMediaSource`/`MergingMediaSource`, returning early if neither `videoFilePath` nor `audioFilePath` is provided.
- `[SleepTimerManager.kt:SleepTimerManager.setTimer]` cancels any existing `timerJob` and sets `currentMode` to `mode`; when `mode.minutes == null` (`OFF` or `END_OF_VIDEO`), it clears `remainingSeconds` to `null` and returns without starting a countdown (`currentMode` resets to `SleepTimerMode.OFF` when `mode == SleepTimerMode.OFF`, when a timed countdown finishes, or when `onVideoEnded()` fires under `SleepTimerMode.END_OF_VIDEO`).

## Side Effects
- `[NicoPlaybackManager.kt:NicoPlaybackManager]` owns and mutates an `ExoPlayer` instance, configures `AudioAttributes` and audio focus handling (`setAudioCoexistence`), starts `HycoPlaybackService` via `context.startService(...)`, issues network HLS requests with `USER_AGENT` and optional `Cookie` (`domandBidCookie`), reads local media/playlist files (`prepareAndPlayLocal`), runs a `200L` ms polling coroutine on `Dispatchers.Main` (`startPositionPolling`), and notifies `sleepTimerManager?.onVideoEnded()` on `Player.STATE_ENDED`.
- `[SleepTimerManager.kt:SleepTimerManager]` runs a `1000L` ms countdown coroutine on `Dispatchers.Main`, mutates `currentMode`/`remainingSeconds` `StateFlow`s, and calls `playbackManager.pause()` on timer expiration or `onVideoEnded()` under `SleepTimerMode.END_OF_VIDEO`.

## Verification
- Run: `./gradlew :app:assembleDebug`
