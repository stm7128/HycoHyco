# player

関連する処理と回帰テストは [再生キューと外部停止](../../../../../../../../../doc/flows/playback.md) を参照。

## Overview
Media3 `ExoPlayer` 上で動作する動画再生サブシステム。Domand HLS ストリーミングおよびローカル HLS/MP4 再生、再生位置ポーリング、スリープタイマー制御、弾幕レイアウト・描画、タッチジェスチャー、フォアグラウンド `MediaSessionService` 連携を担当する。

## Interface
- `[NicoPlaybackTransitionGuard.kt:NicoPlaybackTransitionGuard]` - 単一 `ExoPlayer` 上での動画切替 `Transitioning` 状態機械（`transitionToken` 厳密一致・再生意図予約・外部停止ハンドラ登録・`Player.Listener` 委譲生成・再生／一時停止／シーク／終了／ループ／エラー通知・切替先スナップショット生成）。
- `[NicoPlaybackSourceBuilder.kt:NicoPlaybackSourceBuilder]` - Domand HLS 再生用の `HlsMediaSource` ビルダー。
- `[PlaybackEngine.kt:PlaybackEngine]` - ViewModel・UI ヘルパー向けの最小再生エンジンインターフェース（`ExternalStopSnapshot`、`isTransitioning`、`durationMs`、`attachExternalStopHandler`、`detachExternalStopHandler`、`beginTransition`、`abortTransition`、`resolvePipControlState`、`prepareAndPlay(..., transitionToken): Boolean`、`setVolume(volume: Float)` 等）。
- `[NicoPlaybackManager.kt:NicoPlaybackManager]` - `PlaybackEngine` 実装の中核プレイヤーコントローラ（`exoPlayer: ExoPlayer`、`sleepTimerManager: SleepTimerManager?`、`sessionControlDelegate`、`setVolume(volume: Float)`、`release()` 等）。`release()` / `stopInternal()` 時にスリープタイマー解除と音量 `1.0f` 復元を行う。
- `[NicoPlaybackSessionControlDelegate.kt:NicoPlaybackSessionControlDelegate]` - `NicoPlaybackManager` の切替ガードと停止処理を MediaSession 経路 (`PlaybackSessionControlDelegate`) へ公開する委譲実装。
- `[PlaybackStatsPlaybackBridge.kt:PlaybackStatsPlaybackBridge]` - `NicoPlaybackManager` の再生イベントを `PlaybackStatsRecorder` へ橋渡しし、確定した動画 ID と同一動画の再試行・再準備時のセッション維持を判定する。
- `[PlaybackSnapshotStore.kt:PlaybackSnapshotStore]` - `StateFlow<PlaybackSnapshot>` を公開し、`Player.Listener.onEvents` 等から得た再生状態・メタデータスナップショットを重複排除して配信するストア。
- `[PlaybackQueueBridge.kt:PlaybackQueueBridge]` - `player/` と `ui/player/` を疎結合につなぐキュー前後スキップ仲介ブリッジ（`QueueSkipAvailability` 配信。登録・外部再生抑止・要求世代 `beginOwnerPlayback`/`activateAvailability`・`isOwnerActive`・更新・解除・外部再生クリア・スキップ可否判定とハンドラ取得を同一ロック内で原子的に扱い、外部コールバックはロック外で実行する）。
- `[PlaybackCommandDispatcher.kt:PlaybackCommandDispatcher]` - 再生サービスの安全起動集約と、`Dispatchers.Main.immediate` ＋ `MediaController` 優先によるウィジェット操作（再生/一時停止・シーク・実状態同期）を担うディスパッチャ。
- `[PlaybackCommandPolicies.kt:executeWidgetActionWithSession]` - `WidgetCommandResult`、`resolveWidgetCommandOutcome`、`resolvePlaybackToggleAction`、`resolveSeekTargetMs`、`startHycoPlaybackServiceSafely`、および `Transitioning` 中（`mediaItemCount == 0` 含む）ウィジェット操作判定を集約したポリシーモジュール。
- `[LocalMediaSourceFactory.kt:LocalMediaSourceFactory]` - オフライン保存された HLS / 動画・音声ファイルから、存在・非空検証のうえ `mediaId` 付き `MediaSource` を構築する内部ヘルパー。
- `[SleepTimerManager.kt:SleepTimerMode]` - タイマー種別列挙型（`OFF`, `MIN_15`, `MIN_30`, `MIN_45`, `MIN_60`, `CUSTOM`, `END_OF_VIDEO`）。
- `[SleepTimerManager.kt:SleepTimerManager]` - `currentMode: StateFlow<SleepTimerMode>`、`remainingSeconds: StateFlow<Int?>`、`setTimer(mode)`、`setCustomMinutes(minutes)`、`extendMinutes(deltaMinutes)`（プリセット延長時は `CUSTOM` モードへ遷移）、`onVideoEnded()`、`onRepeatCycleEnded()`、`consumePendingVideoEndStop()`、`clearPendingVideoEndStop()`、`cancelTimer()` を公開し、単調時計（`SystemClock.elapsedRealtime()`）ベースの残秒算出、終了直前 10 秒の線形音量フェードアウト、および全終了/解除経路での音量 `1.0f` 復元を担うスリープタイマー管理クラス。
- [danmaku](./danmaku/EGM.md) - 仮想キャンバス弾幕レイアウトエンジンとゼロアロケーション Compose `Canvas` 描画器。
- [gesture](./gesture/EGM.md) - タッチジェスチャー重ね合わせコンテナ（`PlayerGestureBox`）と HUD フィードバック（`PlayerGestureHud`）。
- [model](./model/EGM.md) - `PlaybackState` シールドインターフェースと状態参照拡張。
- [service](./service/EGM.md) - フォアグラウンド `HycoPlaybackService` と `HycoMediaNotificationProvider`。

## Invariants
- `[NicoPlaybackManager.kt:NicoPlaybackManager]` は再生速度を `[0.25f, 4.0f]`（`setPlaybackSpeed`）、シーク先を `>= 0L`（`seekTo`）または `getResolvedDuration() > 0L` 時の `[0L, totalDur]`（`seekBy`）、報告する `currentPositionMs` / `bufferedPositionMs` を `>= 0L` にクランプする。
- `[NicoPlaybackManager.kt:NicoPlaybackManager.play]` は `exoPlayer.playbackState == Player.STATE_ENDED` または `exoPlayer.currentPosition >= duration`（`duration > 0L`）時に `0L` へシークしてから再生し、`STATE_IDLE && mediaItemCount > 0` 時は `exoPlayer.prepare()` を実行する。
- `[NicoPlaybackManager.kt:NicoPlaybackManager.updateState]` は `exoPlayer.playbackState == Player.STATE_IDLE` 中も既存の `PlaybackState.Error` を保持する。
- `[NicoPlaybackManager.kt:NicoPlaybackManager.prepareAndPlayLocal]` は指定された `masterPlaylistPath` または `videoFilePath`/`audioFilePath` の存在と非空を `LocalMediaSourceFactory` で検証し、不正時は再生開始せず `false` を返す。
- `[PlaybackStatsPlaybackBridge.kt:PlaybackStatsPlaybackBridge]` は `beginTransition` で旧区間を閉じ、`isRetry = true` の同一動画再試行と同一 ID の画質再準備ではセッションを維持し、明示的な開き直し・別動画切替・停止・解放・終了で区切る。`prepareVideo` は確定済み ID が空白なら計測を開始せず直前 ID を流用しない。`PlaybackEngine.stopPreservingPlaybackStatsSession()` は再生停止と計測の一時停止だけを行い、ショート再試行でセッションを維持する。
- `[NicoPlaybackManager.kt:NicoPlaybackManager.handleSessionStop]` は `ExternalStopSnapshot(positionMs, durationMs, wasTransitioning)` を Main スレッド上で同期採取した後に `ExoPlayer` を停止・メディア消去・スナップショット初期化し、全登録 `externalStopHandlers` へ同期通知する。
- `[SleepTimerManager.kt:SleepTimerManager.setTimer]` は既存の `timerJob` をキャンセルして `currentMode` を更新し、`mode.minutes == null`（`OFF` または `END_OF_VIDEO`）では `remainingSeconds` を `null` にしてカウントダウンを開始しない（`OFF` 指定、時間満了、または `END_OF_VIDEO` 中の `onVideoEnded()` / `onRepeatCycleEnded()` 発火で `SleepTimerMode.OFF` へ戻る）。
- **寿命と所有権**: `NicoPlaybackManager`（プロセス寿命）が `ExoPlayer` と内部 `CoroutineScope` を所有し、`release()` で `scope.cancel()` と `exoPlayer.release()` を行う。`HycoPlaybackService`（サービス寿命）は `MediaSession`・`QueueAwareSessionPlayer`・`serviceScope` を所有し、`onDestroy()` で `dispose()` のみ呼んで `ExoPlayer` を破棄しないため、再接続時に新ラッパーが同一 `ExoPlayer` を引き継ぐ。`SleepTimerManager` はプロセス寿命で動作する。

## Side Effects
- `[NicoPlaybackManager.kt:NicoPlaybackManager]` は `ExoPlayer` インスタンスを所有・更新し、`VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF` で動画 FPS 追従によるディスプレイのリフレッシュレート低下を抑止しつつ、`AudioAttributes` と音声フォーカス（`setAudioCoexistence`）を構成する。`startHycoPlaybackServiceSafely` でサービス起動を集約して失敗ログを記録し、`LocalMediaSourceFactory` へローカル `MediaSource` 生成を委譲し、`Player.Events` (`onEvents`) / `stop()` / `release()` ごとに `PlaybackSnapshotStore` を更新する。HLS 通信には `USER_AGENT` と任意 `Cookie`（`domandBidCookie`）を付与し、`Dispatchers.Main` 上の `200L` ms ポーリング（`startPositionPolling`）と `STATE_ENDED` / `MEDIA_ITEM_TRANSITION_REASON_REPEAT` 時の `SleepTimerManager` 通知を実行する。`PlaybackStatsPlaybackBridge` 経由で確定済み動画 ID・再生／一時停止／シーク／終了／ループ／エラーを `PlaybackStatsRecorder` へ渡し、`prepareAndPlay` は `VideoStreamSession.videoId`、`prepareAndPlayLocal` は `LocalMediaSourceFactory.normalizeMediaId` の ID を使う。
- `[NicoPlaybackSourceBuilder.kt:buildDomandHlsSource]` はマスタープレイリスト URL を HTTPS かつ許可済み Nico 配信ドメインに限定し、動画 ID を検証する。クロスプロトコルリダイレクトは許可しない。
- `[NicoHlsHttp.kt:NicoHlsHttp]` は Media3 `OkHttpDataSource` の専用クライアントを構成する。各マスター・子プレイリスト・セグメント・鍵要求をインターセプターで HTTPS / 許可 Nico ドメインに再検証し、HTTP・SSL リダイレクトを無効化する。`domand_bid` Cookie は `*.domand.nicovideo.jp` に限り、他の許可ホストでは除去する。
- `[PlaybackCommandDispatcher.kt:PlaybackCommandDispatcher]` は `Dispatchers.Main.immediate` 上でウィジェット再生操作を実行し、`MediaController` 経由の `HycoPlaybackService` 操作を優先する（`mediaItemCount > 0` かつサービス起動成功時のみローカル `ExoPlayer` にフォールバック）。`controllerFuture` 生成から操作完了までを単一の `try / finally` で保護し、接続待機中キャンセル時も `MediaController.releaseFuture`（取得済みなら `controller.release()`）を確実に実行する。確認済み状態同期は `Player.Listener.onEvents` へ委ね、`WidgetCommandResult`（`executed`, `shouldOpenApp`, `shouldResetWidget`）を返す。
- `[SleepTimerManager.kt:SleepTimerManager]` は `Dispatchers.Main` 上で `1000L` ms 間隔のカウントダウンコルーチンを動作させ、`currentMode` / `remainingSeconds` の `StateFlow` 更新と満了時／動画終了時の一時停止コールバック呼び出しを行う。

## Verification
- 実行コマンド: `.\gradlew.bat :app:assembleDebug`

HLS の子プレイリスト・セグメント・鍵は NicoHlsHttp で要求ごとに接続先と Cookie を検査する。`NicoHlsHttpRouteTest` で要求の許可・拒否、Cookie の絞り込み、転送の無効化設定を検証する。
視聴統計の再生イベント橋渡しは `PlaybackStatsPlaybackBridgeTest` で同一動画の再試行・再準備でのセッション維持、明示的な開き直し・別動画切替での区切り、切替失敗時に旧区間だけ保存して失敗先へ付け替えないこと、アカウント切替停止で旧計測を閉じ切替だけでは回数に加算しないことを確認する。通常動画の再生が続く場合は `PlayerCommentSessionIsolationTest` でアカウント変更を ViewModel に伝え、切替前後の実再生時間が同じセッションに累積されることを確認する。
