# 再生キューと外部停止

[依頼別の案内](../00_overview.md) ｜ [担当モジュール](../../app/src/main/java/com/github/stm7128/hycohyco/player/EGM.md)

アプリ内の再生順、MediaSession に公開する操作、レジューム用の再生位置は更新のタイミングが異なる。まずどの状態がずれたかを特定する。

## 操作が届くまで

1. [PlayerQueueControls](../../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerQueueControls.kt) の `registerQueueBridge` が通常動画のキュー操作を登録する。並べ替え・削除後はキューと現在の動画から前後の移動先を計算する。明示的な通常再生開始（`playVideo`）時は同期的に `beginOwnerPlayback` で要求世代を発行し、非同期初期化後に `syncQueueBridgeAvailability(bridgeEpoch)` で `activateAvailability` を呼ぶ。これにより、ショート再生でクリアされた後に同じキュー構成へ戻った場合でも OS 操作が再び有効になる一方、先に発行された古い通常再生開始ジョブが遅れて実行されても再有効化しない。
2. [PlaybackQueueBridge](../../app/src/main/java/com/github/stm7128/hycohyco/player/PlaybackQueueBridge.kt) は登録・外部再生状態・要求世代・可否更新・外部再生クリア・スキップ可否判定とハンドラ取得を同一ロック内で原子的に反映する。外部再生クリア中は同一所有者から異なる有効可否やキュー編集が届いても更新を拒否する。所有者切替・解除時は旧所有者の要求世代を無効化して可否をクリアし、スキップ要求は同一ロック内で可否確認とハンドラ取得を行ってからロック外で実行する（`PlayerViewModel` 側ハンドラでも `isOwnerActive` を再確認する）。[ShortsViewModel](../../app/src/main/java/com/github/stm7128/hycohyco/ui/shorts/ShortsViewModel.kt) が外部再生用に可否をクリアする経路も確認する。通常動画とショートは再生エンジンを共有する。ショート離脱時はフィード取得を取り消し、読込中表示を解除する。取消後の成功・失敗、離脱中の通知、範囲外や重複のページ確定は通常キューに影響しない。タブ再入とオーバーレイ開始で通知を再開する。`ShortsFeedBridgeRaceTest` と `PlayerQueueBridgeRaceTest` で双方の遅延を検証する。
3. [HycoPlaybackService](../../app/src/main/java/com/github/stm7128/hycohyco/player/service/HycoPlaybackService.kt) が可否を監視し、[QueueAwareSessionPlayer](../../app/src/main/java/com/github/stm7128/hycohyco/player/service/QueueAwareSessionPlayer.kt) がプレイヤーのコマンドとキュー操作を統合する。前後の操作は Bridge 経由でナビゲーターに戻る。アプリのキュー全体を ExoPlayer の項目数から推定しない。
4. アプリ内の映像中央では移動可能な方向だけスキップボタンを表示し、片側がないときは同じ幅の余白で再生ボタンを中央に保つ。両テーマの表示と位置は [PlayerOverlayCenterControlsTest](../../app/src/androidTest/java/com/github/stm7128/hycohyco/ui/player/PlayerOverlayCenterControlsTest.kt) で検証する。キュー有効時は先頭で次のみ、中間で両方、末尾で前のみ、単一で両方無効となる。各方向で通常の移動とメディア項目移動の両コマンドを比べる。コントローラーの通知は非同期で届く。

## 読み込み中と停止時

- [NicoPlaybackTransitionGuard](../../app/src/main/java/com/github/stm7128/hycohyco/player/NicoPlaybackTransitionGuard.kt) は切替要求のトークンと再生意図を保持する。初回取得と画質変更が重なる場合は [PlayerSessionOperations](../../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerSessionOperations.kt) の世代変更と中断処理を追う。旧要求の完了で新しい動画を準備しない。
- [NicoPlaybackManager](../../app/src/main/java/com/github/stm7128/hycohyco/player/NicoPlaybackManager.kt) の `handleSessionStop` は `stopInternal` で、再生項目を消す前に位置・長さ・遷移中かを同期採取する。停止後に通知を受けた側で現在位置を読み直すと値が失われる。
- [PlayerExternalStopOperations](../../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerExternalStopOperations.kt) は遷移中、詳細の ID と準備済み ID が異なる場合、初回 READY 未到達の場合を保存から除外する。保存用の値を確保してから進行中の要求、タイマーの動画終了待ち、UI とキューをリセットし、位置を非同期保存する。
- [PlayerPlaybackTransitions](../../app/src/main/java/com/github/stm7128/hycohyco/ui/player/PlayerPlaybackTransitions.kt) の動画切替時の履歴保存と区別する。[PlaybackSnapshotStore](../../app/src/main/java/com/github/stm7128/hycohyco/player/PlaybackSnapshotStore.kt) はウィジェットなどに渡す再生状態で、履歴の永続化とは用途が異なる。PiP は遷移中の操作可否も確認する。

## 視聴統計の記録と削除

- [NicoPlaybackManager](../../app/src/main/java/com/github/stm7128/hycohyco/player/NicoPlaybackManager.kt) は [PlaybackStatsPlaybackBridge](../../app/src/main/java/com/github/stm7128/hycohyco/player/PlaybackStatsPlaybackBridge.kt) 経由で確定済みの再生元だけを [PlaybackStatsRecorder](../../app/src/main/java/com/github/stm7128/hycohyco/data/repository/PlaybackStatsRecorder.kt) へ渡す。HLS は受理済み `VideoStreamSession.videoId`、ローカルは `LocalMediaSourceFactory.normalizeMediaId` の ID を使い、ID 不明時は計測しない。
- `beginTransition` で旧区間を閉じて保存し、古い `transitionToken` の `prepareAndPlay` や失敗したローカル準備では新しい動画へ付け替えない。同一動画の再試行は通常動画が `PlaybackEngine.beginTransition(..., isRetry = true)`、ショートが `PlaybackEngine.stopPreservingPlaybackStatsSession()` でセッションを維持し、画質変更などの再準備は同一 ID の `prepareAndPlay` として再生回数を重複させない。別動画・通常のページ移動・明示的な開き直し・停止・解放では区切る。
- `NicoPlaybackTransitionGuard` は再生・一時停止・シーク・終了・ループ・エラーを通知し、マネージャーは 30 秒ごとと停止・一時停止・切替・解放時に差分を保存する。保存は IO 上で直列化し、成功分のみ破棄、失敗分は復元して次の保存機会に再試行、キャンセルは再送出する。再生は止めない。定期保存ジョブは一時停止・セッション終了・クローズで停止し、再生再開時に重複なく再起動する。
- [LibraryRepositoryImpl](../../app/src/main/java/com/github/stm7128/hycohyco/data/repository/LibraryRepositoryImpl.kt) の端末履歴の単件・複数・全削除は、既存の削除スコープ確認を維持したまま [LibraryWatchHistoryDeleteOperations](../../app/src/main/java/com/github/stm7128/hycohyco/data/repository/LibraryWatchHistoryDeleteOperations.kt) 経由で `PlaybackStatsRecorder` の保存・削除 Mutex 内で一体実行する。ロック取得後、DB 操作の直前にアカウント ID とセッション世代を再照合する。待機中に切替や同一 ID での再ログインがあれば、履歴・統計・保留差分・計測状態を維持し、更新通知も出さない。正常に削除を実行して履歴が 0 件だった場合は、該当する統計と保留差分を削除する。履歴削除と統計削除は同じ SQLite トランザクションで実行し、DB 削除成功後にのみ保留差分を破棄して再生継続中の動画を削除時点から再計測する。Mutex 待機キャンセルや DB 削除失敗時は履歴・統計・保留差分を変更しない。取り込み履歴のみの削除・クラウド操作・履歴同期・バックアップ復元では統計を変更しない。

## 確認

- [CollectionPlaybackOrderTest](../../app/src/test/java/com/github/stm7128/hycohyco/ui/player/CollectionPlaybackOrderTest.kt) および [PlaybackQueueBuilderTest](../../app/src/test/java/com/github/stm7128/hycohyco/ui/player/PlaybackQueueBuilderTest.kt) で、サーバー並び替え後のコレクション表示順（ショート・空 ID・重複除外後）そのままのキュー構築と投稿者ショート一覧の棲み分けを確認する。
- [PlayerFinalStabilizationTest](../../app/src/test/java/com/github/stm7128/hycohyco/ui/player/PlayerFinalStabilizationTest.kt) で READY 前の誤保存、外部停止直前の位置、初回画質変更中のアカウント切替を確認する。
- [PlaybackQueueBridgeTest](../../app/src/test/java/com/github/stm7128/hycohyco/player/PlaybackQueueBridgeTest.kt)・[PlaybackQueueBridgeDispatchTest](../../app/src/test/java/com/github/stm7128/hycohyco/player/PlaybackQueueBridgeDispatchTest.kt)・[PlayerQueueBridgeLifecycleTest](../../app/src/test/java/com/github/stm7128/hycohyco/ui/player/PlayerQueueBridgeLifecycleTest.kt)・[PlayerQueueBridgeRaceTest](../../app/src/test/java/com/github/stm7128/hycohyco/ui/player/PlayerQueueBridgeRaceTest.kt) で、所有者交代・並行更新・外部再生中の異なる可否通知やキュー編集・通常開始とショート開始の順序逆転・同一キュー構成での通常復帰・外部停止・スキップ可否とハンドラ取得の整合・再入・アカウント切替・スコープ取消を確認する。
- [QueueAwareSessionPlayerVirtualDiffTest](../../app/src/test/java/com/github/stm7128/hycohyco/player/service/QueueAwareSessionPlayerVirtualDiffTest.kt) と [HycoWidgetUpdaterTest](../../app/src/test/java/com/github/stm7128/hycohyco/ui/widget/HycoWidgetUpdaterTest.kt) で通知の差分とウィジェット同期を確認する。
- [ShortsPageRaceAndCacheTest](../../app/src/test/java/com/github/stm7128/hycohyco/ui/shorts/ShortsPageRaceAndCacheTest.kt) と [SharedEnginePlaybackSwitchTest](../../app/src/test/java/com/github/stm7128/hycohyco/ui/shorts/SharedEnginePlaybackSwitchTest.kt) で、A→B→C 連続遷移の遅延応答・先読みキャッシュ隔離・履歴失敗継続・共有再生エンジン上の速度/リピート退避復帰と外部停止を確認する。自動先読みの開始前に応答を保留し、取得開始を確認してからアカウントを切り替え、旧応答の返却と旧 Job の終了後にキャッシュを検査する。
- [PlaybackStatsRecorderTest](../../app/src/test/java/com/github/stm7128/hycohyco/data/repository/PlaybackStatsRecorderTest.kt) で保存失敗後の再試行・キャンセル再送出・保存中の削除直列化と再計測・全削除・削除 DB 失敗時の保留維持・Mutex 待機キャンセルを、[PlaybackStatsRecorderTickerTest](../../app/src/test/java/com/github/stm7128/hycohyco/data/repository/PlaybackStatsRecorderTickerTest.kt) で仮想時間による定期保存ジョブの開始・停止・再開と失敗再試行を、[LibraryRepositoryStatsDeletionTest](../../app/src/test/java/com/github/stm7128/hycohyco/data/repository/LibraryRepositoryStatsDeletionTest.kt) で履歴削除失敗時の保留維持と Mutex 待機キャンセルを、[PlaybackStatsPlaybackBridgeTest](../../app/src/test/java/com/github/stm7128/hycohyco/player/PlaybackStatsPlaybackBridgeTest.kt) で同一動画の再試行／再準備と明示的な開き直し／別動画切替の区切りを、[LibraryRepositoryWatchHistorySessionTest](../../app/src/test/java/com/github/stm7128/hycohyco/data/repository/LibraryRepositoryWatchHistorySessionTest.kt) で端末履歴削除への連動と取り込み分のみ削除の非連動を、[ShortsPlaybackStatsRetryTest](../../app/src/test/java/com/github/stm7128/hycohyco/ui/shorts/ShortsPlaybackStatsRetryTest.kt) でショート再試行の5秒到達前後の重複防止を確認する。
- [HycoPlaybackServiceMediaControllerAndroidTest](../../app/src/androidTest/java/com/github/stm7128/hycohyco/player/service/HycoPlaybackServiceMediaControllerAndroidTest.kt) は端末用。NEXT が有効になってから要求し、実際のコールバックを待つ。通知、ロック画面、PiP、Bluetooth、HyperOS の表示と連続操作は別途実機で確認する。

## ショートの端末履歴

`ShortsQueueOperations.saveHistoryIfNeeded` は保存に失敗しても再生を続け、動画 ID や例外の内容を含まない警告を記録する。キャンセルはログに残さず再送出する。`ShortsHistoryFailureTest` で両経路を確認する。
