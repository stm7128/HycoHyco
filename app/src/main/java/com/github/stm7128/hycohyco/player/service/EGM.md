# service

## Overview
Media3 foreground `MediaSessionService` and custom `MediaNotification.Provider` enabling background playback, notification controls, and HyperOS Super Island metadata injection.

## Interface
- `[HycoMediaNotificationProvider.kt:HycoMediaNotificationProvider]` - `@OptIn(UnstableApi::class)` `MediaNotification.Provider` delegating to `DefaultMediaNotificationProvider`, defining `CHANNEL_ID` (`"hyco_playback_channel"`) and `NOTIFICATION_ID` (`1001`), and implementing `createNotification(...)`, `handleCustomCommand(...)`, and `getNotificationChannelInfo()` (Media3 1.11.1+ 準拠).
- `[HycoPlaybackService.kt:HycoPlaybackService]` - `MediaSessionService` subclass overriding `onCreate()`, `onGetSession(controllerInfo)`, `onTaskRemoved(rootIntent)`, and `onDestroy()`.
- `[PlaybackSessionControlDelegate.kt:PlaybackSessionControlDelegate]` - 動画切替中（`Transitioning`）の操作調停・状態補正用委譲インターフェース（M68-2b は通常透過の既定実装）。
- `[QueueAwareSessionPlayer.kt:QueueAwareSessionPlayer]` - 共有 `ExoPlayer` の非所有 `ForwardingPlayer` ラッパー。`getAvailableCommands()` と `isCommandAvailable()` の双方でキュー前後4コマンドおよび切替中シーク除外を合成し、`dispose()` / `release()` では共有 `ExoPlayer.release()` を呼ばずにリスナーのみ解除する。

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
