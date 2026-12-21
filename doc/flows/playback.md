# 再生キューと外部停止

[依頼別の案内](../00_overview.md) ｜ [担当モジュール](../../app/src/main/java/com/github/stm7128/hycohyco/player/EGM.md)

アプリ内の再生順、MediaSession に公開する操作、レジューム用の再生位置は更新のタイミングが異なる。まずどの状態がずれたかを特定する。

## 操作が届くまで

1. [PlayerQueueControls](../../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerQueueControls.kt) の `registerQueueBridge` が通常動画のキュー操作を登録する。並べ替え・削除後はキューと現在の動画から前後の移動先を計算する。明示的な通常再生開始（`playVideo`）時は `syncQueueBridgeAvailability` で可否を再同期し、ショート再生でクリアされた後に同じキュー構成へ戻った場合でも OS 操作が再び有効になるようにする。
2. [PlaybackQueueBridge](../../app/src/main/java/com/github/stm7128/hycohyco/player/PlaybackQueueBridge.kt) は登録・解除・可否更新・外部再生クリアを同一ロック内で原子的に反映する。所有者の切替時は旧所有者の可否をクリアし、遅延通知による復活を防ぐ。[ShortsViewModel](../../app/src/main/java/com/github/stm7128/hycohyco/ui/shorts/ShortsViewModel.kt) が外部再生用に可否をクリアする経路も確認する。通常動画とショートは再生エンジンを共有する。
3. [HycoPlaybackService](../../app/src/main/java/com/github/stm7128/hycohyco/player/service/HycoPlaybackService.kt) が可否を監視し、[QueueAwareSessionPlayer](../../app/src/main/java/com/github/stm7128/hycohyco/player/service/QueueAwareSessionPlayer.kt) がプレイヤーのコマンドとキュー操作を統合する。前後の操作は Bridge 経由でナビゲーターに戻る。アプリのキュー全体を ExoPlayer の項目数から推定しない。
4. キュー有効時は先頭で次のみ、中間で両方、末尾で前のみ、単一で両方無効となる。各方向で通常の移動とメディア項目移動の両コマンドを比べる。コントローラーの通知は非同期で届く。

## 読み込み中と停止時

- [NicoPlaybackTransitionGuard](../../app/src/main/java/com/github/stm7128/hycohyco/player/NicoPlaybackTransitionGuard.kt) は切替要求のトークンと再生意図を保持する。初回取得と画質変更が重なる場合は [PlayerSessionOperations](../../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerSessionOperations.kt) の世代変更と中断処理を追う。旧要求の完了で新しい動画を準備しない。
- [NicoPlaybackManager](../../app/src/main/java/com/github/stm7128/hycohyco/player/NicoPlaybackManager.kt) の `handleSessionStop` は `stopInternal` で、再生項目を消す前に位置・長さ・遷移中かを同期採取する。停止後に通知を受けた側で現在位置を読み直すと値が失われる。
- [PlayerExternalStopOperations](../../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerExternalStopOperations.kt) は遷移中、詳細の ID と準備済み ID が異なる場合、初回 READY 未到達の場合を保存から除外する。保存用の値を確保してから進行中の要求、タイマーの動画終了待ち、UI とキューをリセットし、位置を非同期保存する。
- [PlayerPlaybackTransitions](../../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerPlaybackTransitions.kt) の動画切替時の履歴保存と区別する。[PlaybackSnapshotStore](../../app/src/main/java/com/github/stm7128/hycohyco/player/PlaybackSnapshotStore.kt) はウィジェットなどに渡す再生状態で、履歴の永続化とは用途が異なる。PiP は遷移中の操作可否も確認する。

## 確認

- [CollectionPlaybackOrderTest](../../app/src/test/java/com/github/stm7128/hycohyco/ui/player/CollectionPlaybackOrderTest.kt) および [PlaybackQueueBuilderTest](../../app/src/test/java/com/github/stm7128/hycohyco/ui/player/PlaybackQueueBuilderTest.kt) で、サーバー並び替え後のコレクション表示順（ショート・空 ID・重複除外後）そのままのキュー構築と投稿者ショート一覧の棲み分けを確認する。
- [PlayerFinalStabilizationTest](../../app/src/test/java/com/github/stm7128/hycohyco/ui/player/PlayerFinalStabilizationTest.kt) で READY 前の誤保存、外部停止直前の位置、初回画質変更中のアカウント切替を確認する。
- [PlaybackQueueBridgeTest](../../app/src/test/java/com/github/stm7128/hycohyco/player/PlaybackQueueBridgeTest.kt) と [PlayerQueueBridgeLifecycleTest](../../app/src/test/java/com/github/stm7128/hycohyco/ui/player/PlayerQueueBridgeLifecycleTest.kt) で、所有者交代・並行更新・ショート後の遅延通知・同じキュー構成での通常復帰・アカウント切替・スコープ取消を確認する。
- [QueueAwareSessionPlayerVirtualDiffTest](../../app/src/test/java/com/github/stm7128/hycohyco/player/service/QueueAwareSessionPlayerVirtualDiffTest.kt) と [HycoWidgetUpdaterTest](../../app/src/test/java/com/github/stm7128/hycohyco/ui/widget/HycoWidgetUpdaterTest.kt) で通知の差分とウィジェット同期を確認する。
- [HycoPlaybackServiceMediaControllerAndroidTest](../../app/src/androidTest/java/com/github/stm7128/hycohyco/player/service/HycoPlaybackServiceMediaControllerAndroidTest.kt) は端末用。NEXT が有効になってから要求し、実際のコールバックを待つ。通知、ロック画面、PiP、Bluetooth、HyperOS の表示と連続操作は別途実機で確認する。

## ショートの端末履歴

`ShortsQueueOperations.saveHistoryIfNeeded` は保存に失敗しても再生を続け、動画 ID や例外の内容を含まない警告を記録する。キャンセルはログに残さず再送出する。`ShortsHistoryFailureTest` で両経路を確認する。
