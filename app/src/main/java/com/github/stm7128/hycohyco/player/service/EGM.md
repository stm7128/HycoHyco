# service

## Overview
Media3 foreground `MediaSessionService` and custom `MediaNotification.Provider` enabling background playback, notification controls, HyperOS Super Island metadata injection, and home-screen widget synchronization.

## Interface
- `[HycoMediaNotificationProvider.kt:HycoMediaNotificationProvider]` - `@OptIn(UnstableApi::class)` `MediaNotification.Provider` delegating to `DefaultMediaNotificationProvider`, defining `CHANNEL_ID` (`"hyco_playback_channel"`) and `NOTIFICATION_ID` (`1001`), and implementing `createNotification(...)`, `handleCustomCommand(...)`, and `getNotificationChannelInfo()` (Media3 1.11.1+ 準拠).
- `[HycoPlaybackService.kt:HycoPlaybackService]` - `MediaSessionService` subclass overriding `onCreate()`, `onGetSession(controllerInfo)`, `onTaskRemoved(rootIntent)`, and `onDestroy()`.

## Invariants
- `[HycoPlaybackService.kt:HycoPlaybackService.onCreate]` sets `HycoMediaNotificationProvider` via `setMediaNotificationProvider(...)` prior to building and registering the `MediaSession` via `addSession(session)`.
- `[HycoPlaybackService.kt:HycoPlaybackService.onTaskRemoved]` calls `stopSelf()` only when `mediaSession?.player` is `null`, `!player.playWhenReady`, or `player.mediaItemCount == 0`.
- `[HycoMediaNotificationProvider.kt:HycoMediaNotificationProvider.attachHyperOsSuperIslandExtras]` skips attaching `"miui.focus.param.media"` when `currentMediaItem` is `null` or `mediaId` is blank, and catches exceptions so standard notification delivery continues.

## Side Effects
- `[HycoMediaNotificationProvider.kt:HycoMediaNotificationProvider.ensureNotificationChannel]` registers `NotificationChannel` (`CHANNEL_ID = "hyco_playback_channel"`, `IMPORTANCE_LOW`) on `NotificationManager` for API 26+ during construction.
- `[HycoMediaNotificationProvider.kt:HycoMediaNotificationProvider.attachHyperOsSuperIslandExtras]` writes JSON metadata (`param_v2.param_island.shareData`) into `notification.extras` under key `"miui.focus.param.media"`.
- `[HycoPlaybackService.kt:HycoPlaybackService]` injects `NicoPlaybackManager` via Koin, creates and releases a `MediaSession` backed by `playbackManager.exoPlayer`, attaches/detaches `widgetPlayerListener` on `playbackManager.exoPlayer`, and calls `HycoWidgetUpdater.updatePlaybackState(...)` on lifecycle and player-state events.

## Verification
- Run: `./gradlew :app:assembleDebug`
