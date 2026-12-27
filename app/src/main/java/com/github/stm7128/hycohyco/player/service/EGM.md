# service

## Overview
Media3 フォアグラウンド `MediaSessionService` およびカスタム `MediaNotification.Provider` を提供し、バックグラウンド再生、OS メディア通知コントロール、HyperOS スーパー島メタデータ連携を担う。

## Interface
- `[HycoMediaNotificationProvider.kt:HycoMediaNotificationProvider]` - `@OptIn(UnstableApi::class)` 付きの `MediaNotification.Provider` 実装（`DefaultMediaNotificationProvider` 委譲）。`CHANNEL_ID`（`"hyco_playback_channel"`）および `NOTIFICATION_ID`（`1001`）を定義し、`createNotification(...)`、`handleCustomCommand(...)`、`getNotificationChannelInfo()` を実装する（Media3 1.11.1+ 準拠）。`resolveHyperOsSuperIslandMetadata` / `buildHyperOsSuperIslandJson` により `mediaMetadata`（切替中は `EXTRA_SESSION_VIDEO_ID` を含む切替先メタデータ）を優先し、切替中に旧 `currentMediaItem` を参照しない。
- `[HycoPlaybackService.kt:HycoPlaybackService]` - `onCreate()`、`onGetSession(controllerInfo)`、`onTaskRemoved(rootIntent)`、`onDestroy()` をオーバーライドする `MediaSessionService` サブクラス。
- `[PlaybackSessionControlDelegate.kt:PlaybackSessionControlDelegate]` - 動画切替中（`Transitioning`）および OS STOP の操作調停・状態補正・`resolveSessionVideoId` 用委譲インターフェース。
- `[QueueAwareSessionPlayer.kt:QueueAwareSessionPlayer]` - 共有 `ExoPlayer` の非所有 `ForwardingPlayer` ラッパー。`getAvailableCommands()` と `isCommandAvailable()` の双方で前後 4 コマンドおよび切替中シーク除外を合成し、`ForwardingPlayerListener` 全面委譲と `SessionStateRegistry` 仮想状態差分通知、切替中位置/尺オーバーライド、`dispose()` / `release()` 非破棄契約を担う。
- `[ForwardingPlayerListener.kt:ForwardingPlayerListener]` - Media3 `1.11.1` の `Player.Listener` 全 37 コールバック（Java default メソッド）を欠落なく委譲する基底プロキシクラス。
- `[SessionStateDiffEmitter.kt:SessionStateRegistry]` - `SessionVirtualState` / `SessionVirtualStateDiff` / `SessionMetadataKey`（`title`, `artist`, `displayTitle`, `artworkUri`, `artworkData` 配列内容, `mediaType`, `videoId`, `extrasVideoId`）のリスナー単位差分検出・重複抑止・`dispatchVirtualStateDiff` および `SessionNotificationBridge` を提供する仮想状態通知モジュール。
- `[QueueCommandMerger.kt:mergeQueueCommandCodes]` / `[QueueCommandMerger.kt:mergeQueueCommands]` / `[QueueCommandMerger.kt:SessionListenerRegistry]` - キュー有効状態と切替中フラグに応じた利用可能コマンド集合の合成（前後 4 コマンド追加/除外・切替中シーク除外）と、`IdentityHashMap` ベースのリスナー別前回通知コマンド差分レジストリ。

## Invariants
- `[HycoPlaybackService.kt:HycoPlaybackService.onCreate]` は `addSession(session)` で `MediaSession` を生成・登録する前に `setMediaNotificationProvider(HycoMediaNotificationProvider(...))` を設定する。
- `[HycoPlaybackService.kt:HycoPlaybackService.onTaskRemoved]` は `mediaSession?.player` が `null`、`!player.playWhenReady`、または `player.mediaItemCount == 0` の場合のみ `stopSelf()` を呼び出す。
- `[HycoPlaybackService.kt:HycoPlaybackService.onDestroy]` は `serviceScope` をキャンセルし、`mediaSession` 解放と `sessionPlayer.dispose()`（共有 `ExoPlayer` は生存維持）を行ってから `super.onDestroy()` を呼ぶ。
- `[QueueAwareSessionPlayer.kt:QueueAwareSessionPlayer]` は `IdentityHashMap` によりリスナー別の `lastEmittedCommands` を保持し、複数リスナー登録時もコマンド差分通知を取りこぼさない。
- `[HycoMediaNotificationProvider.kt:HycoMediaNotificationProvider.attachHyperOsSuperIslandExtras]` は `currentMediaItem` が `null` または `mediaId` が空白時に `"miui.focus.param.media"` 付与をスキップし、例外発生時も標準通知配信を継続する。

## Side Effects
- `[HycoMediaNotificationProvider.kt:HycoMediaNotificationProvider.ensureNotificationChannel]` は API 26+ 環境での生成時に `NotificationManager` へ通知チャンネル（`CHANNEL_ID = "hyco_playback_channel"`, `IMPORTANCE_LOW`）を登録する。
- `[HycoMediaNotificationProvider.kt:HycoMediaNotificationProvider.attachHyperOsSuperIslandExtras]` は `notification.extras` の `"miui.focus.param.media"` キーへ HyperOS スーパー島用 JSON（`param_v2.param_island.shareData`）を書き込む。
- `[HycoPlaybackService.kt:HycoPlaybackService]` は Koin 経由で `NicoPlaybackManager` を取得し、`ui.widget` へ一切依存せずに `playbackManager.exoPlayer` をラップした `MediaSession` の生成・解放を行う。

## Verification
- 実行コマンド: `.\gradlew.bat :app:assembleDebug`
