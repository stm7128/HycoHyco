# service

## Overview
Media3 foreground `MediaSessionService` and custom `MediaNotification.Provider` enabling background playback, notification controls, and HyperOS Super Island metadata injection.

## Interface
- `[HycoMediaNotificationProvider.kt:HycoMediaNotificationProvider]` - `@OptIn(UnstableApi::class)` `MediaNotification.Provider` delegating to `DefaultMediaNotificationProvider`, defining `CHANNEL_ID` (`"hyco_playback_channel"`) and `NOTIFICATION_ID` (`1001`), and implementing `createNotification(...)`, `handleCustomCommand(...)`, and `getNotificationChannelInfo()` (Media3 1.11.1+ 準拠). `resolveHyperOsSuperIslandMetadata` / `buildHyperOsSuperIslandJson` により `mediaMetadata`（切替中は `EXTRA_SESSION_VIDEO_ID` を含む切替先メタデータ）を優先し、切替中に旧 `currentMediaItem` を参照しない。
- `[HycoPlaybackService.kt:HycoPlaybackService]` - `MediaSessionService` subclass overriding `onCreate()`, `onGetSession(controllerInfo)`, `onTaskRemoved(rootIntent)`, and `onDestroy()`.
- `[PlaybackSessionControlDelegate.kt:PlaybackSessionControlDelegate]` - 動画切替中（`Transitioning`）および OS STOP の操作調停・状態補正・`resolveSessionVideoId` 用委譲インターフェース。
- `[QueueAwareSessionPlayer.kt:QueueAwareSessionPlayer]` - 共有 `ExoPlayer` の非所有 `ForwardingPlayer` ラッパー。`getAvailableCommands()` と `isCommandAvailable()` の双方で前後 4 コマンドおよび切替中シーク除外を合成し、`ForwardingPlayerListener` 全面委譲と `SessionStateRegistry` 仮想状態差分通知、切替中位置/尺オーバーライド、`dispose()`/`release()` 非破棄契約を担う。
- `[ForwardingPlayerListener.kt:ForwardingPlayerListener]` - Media3 `1.11.1` `Player.Listener` の全 37 コールバック（Java default メソッド）を欠落なく委譲する基底プロキシクラス。
- `[SessionStateDiffEmitter.kt:SessionStateRegistry]` - `SessionVirtualState` / `SessionVirtualStateDiff` / `SessionMetadataKey`（`title`, `artist`, `displayTitle`, `artworkUri`, `artworkData` 配列内容, `mediaType`, `videoId`, `extrasVideoId`）のリスナー単位差分検出・重複抑止・`dispatchVirtualStateDiff` および `SessionNotificationBridge` を提供する仮想状態通知モジュール。

## Invariants
- `[HycoPlaybackService.kt:HycoPlaybackService.onCreate]` sets `HycoMediaNotificationProvider` via `setMediaNotificationProvider(...)` prior to building and registering the `MediaSession` via `addSession(session)`.
- `[HycoPlaybackService.kt:HycoPlaybackService.onTaskRemoved]` calls `stopSelf()` only when `mediaSession?.player` is `null`, `!player.playWhenReady`, or `player.mediaItemCount == 0`.
- `[HycoPlaybackService.kt:HycoPlaybackService.onDestroy]` cancels `serviceScope`, releases `mediaSession`, disposes `sessionPlayer` (leaving shared `ExoPlayer` alive), and calls `super.onDestroy()`.
- `[QueueAwareSessionPlayer.kt:QueueAwareSessionPlayer]` keeps per-listener `lastEmittedCommands` in an `IdentityHashMap` so multiple listeners never miss command diffs.
- `[HycoMediaNotificationProvider.kt:HycoMediaNotificationProvider.attachHyperOsSuperIslandExtras]` skips attaching `"miui.focus.param.media"` when `currentMediaItem` is `null` or `mediaId` is blank, and catches exceptions so standard notification delivery continues.

## Side Effects
- `[HycoMediaNotificationProvider.kt:HycoMediaNotificationProvider.ensureNotificationChannel]` registers `NotificationChannel` (`CHANNEL_ID = "hyco_playback_channel"`, `IMPORTANCE_LOW`) on `NotificationManager` for API 26+ during construction.
- `[HycoMediaNotificationProvider.kt:HycoMediaNotificationProvider.attachHyperOsSuperIslandExtras]` writes JSON metadata (`param_v2.param_island.shareData`) into `notification.extras` under key `"miui.focus.param.media"`.
- `[HycoPlaybackService.kt:HycoPlaybackService]` injects `NicoPlaybackManager` via Koin and creates and releases a `MediaSession` backed by `playbackManager.exoPlayer` without directly depending on `ui.widget`.

## Verification
- Run: `./gradlew :app:assembleDebug`
