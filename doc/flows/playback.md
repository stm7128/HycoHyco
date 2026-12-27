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

## 所有権・寿命・サービス再接続

- **NicoPlaybackManager（プロセス寿命）**: Koin `single` として `ExoPlayer` と内部 `CoroutineScope` を所有する。`release()` は `stopPositionPolling()` とともに `scope.cancel()` を呼び、`ExoPlayer` を解放する。
- **HycoPlaybackService（サービス寿命）**: `MediaSession`・`QueueAwareSessionPlayer`・`serviceScope` を所有する。`onDestroy()` では `serviceScope.cancel()`、`mediaSession.release()`、`sessionPlayer.dispose()` のみを実行し、共有 `ExoPlayer` は破棄しない。
- **サービス再接続契約**: `QueueAwareSessionPlayer.dispose()` が登録済みリスナーを全解除して `ExoPlayer` の非所有状態を保つため、再生成された `HycoPlaybackService` は同一 `ExoPlayer` へ新しいラッパーを再接続できる（`QueueAwareSessionPlayerTest` で検証済み）。
- **SleepTimerManager（プロセス寿命）**: `NicoPlaybackManager` と同じくプロセス寿命で動作し、`Dispatchers.Main` 上のカウントダウンジョブを管理する。`OFF` / `15分` / `30分` / `45分` / `60分` / `カスタム`（1〜180 分、前回値を `PlayerPreferencesDataSource.sleepTimerCustomMinutes` に永続化）/ `この動画の終了時` に対応し、`extendMinutes`（既定 +10 分・最大 180 分上限）で延長できる。終了直前 10 秒で `NicoPlaybackManager.setVolume` 経由の線形フェードアウトを行い、一時停止直後・解除・再設定・延長・動画終了時・リピート周回終了の全経路で必ず `1.0f` へ復元する。

## 視聴統計の記録と削除

- [NicoPlaybackManager](../../app/src/main/java/com/github/stm7128/hycohyco/player/NicoPlaybackManager.kt) は [PlaybackStatsPlaybackBridge](../../app/src/main/java/com/github/stm7128/hycohyco/player/PlaybackStatsPlaybackBridge.kt) 経由で確定済みの再生元だけを [PlaybackStatsRecorder](../../app/src/main/java/com/github/stm7128/hycohyco/data/repository/PlaybackStatsRecorder.kt) へ渡す。HLS は受理済み `VideoStreamSession.videoId`、ローカルは `LocalMediaSourceFactory.normalizeMediaId` の ID を使い、ID 不明時は計測しない。
- `beginTransition` で旧区間を閉じて保存し、古い `transitionToken` の `prepareAndPlay` や失敗したローカル準備では新しい動画へ付け替えない。同一動画の再試行は通常動画が `PlaybackEngine.beginTransition(..., isRetry = true)`、ショートが `PlaybackEngine.stopPreservingPlaybackStatsSession()` でセッションを維持し、画質変更などの再準備は同一 ID の `prepareAndPlay` として再生回数を重複させない。別動画・通常のページ移動・明示的な開き直し・停止・解放では区切る。
- `NicoPlaybackTransitionGuard` は再生・一時停止・シーク・終了・ループ・エラーを通知し、マネージャーは 30 秒ごとと停止・一時停止・切替・解放時に差分を保存する。保存は IO 上で直列化し、成功分のみ破棄、失敗分は復元して次の保存機会に再試行、キャンセルは再送出する。再生は止めない。定期保存ジョブは一時停止・セッション終了・クローズで停止し、再生再開時に重複なく再起動する。
- **時間帯別記録と動画メタデータ保存（M83 / DB v10）**: `PlaybackStatsTracker` は 1 時間境界（`splitByLocalDateHour`）で視聴時間を端末ローカル時刻の `(watch_date, watch_hour)` へ分割記録し、v9 移行データおよび旧バックアップ行は `watch_hour = -1`（不明）で保持する。通常動画・ショート再生で `VideoDetail` 確定時に `PlaybackStatsRecorder.recordVideoMeta` が `playback_stats_video_meta` へ非破壊 upsert（既存非空値を空値で上書きしない・キャンセル再送出・失敗時ログのみ）を行う。
- [LibraryRepositoryImpl](../../app/src/main/java/com/github/stm7128/hycohyco/data/repository/LibraryRepositoryImpl.kt) の端末履歴の単件・複数・全削除は、既存の削除スコープ確認を維持したまま [LibraryWatchHistoryDeleteOperations](../../app/src/main/java/com/github/stm7128/hycohyco/data/repository/LibraryWatchHistoryDeleteOperations.kt) 経由で `PlaybackStatsRecorder` の保存・削除 Mutex 内で一体実行する。ロック取得後、DB 操作の直前にアカウント ID とセッション世代を再照合する。待機中に切替や同一 ID での再ログインがあれば、履歴・統計・保留差分・計測状態を維持し、更新通知も出さない。正常に削除を実行して履歴が 0 件だった場合は、該当する統計（`playback_stats_daily` と `playback_stats_video_meta`）と保留差分を削除する。履歴削除と統計削除は同じ SQLite トランザクションで実行し、DB 削除成功後にのみ保留差分を破棄して再生継続中の動画を削除時点から再計測する。Mutex 待機キャンセルや DB 削除失敗時は履歴・統計・保留差分を変更しない。取り込み履歴のみの削除・クラウド操作・履歴同期・バックアップ復元では統計を変更しない。
- **統計ダッシュボード＆振り返りストーリー（M83）**: 設定画面先頭（アカウント直下）の `SettingsPlaybackStatsEntry` から全高 `PlaybackStatsSheet` を開く。`PlaybackStatsViewModel` が DB 集計値とローカル履歴を即時表示しつつ、未登録（または `genre`/`tags` 空）の動画のみ上位 300 本までスナップショット検索 API v2 でオンデマンド補完して DB へ保存する。週/月/年/全期間の 10 セクション分析と、全画面ダーク `PlaybackStatsStoryOverlay`（5 枚スライド・5 秒自動送り・長押し一時停止・左右タップ/スワイプ・動きの軽減対応）を備え、PiP 遷移時は自動閉鎖する。

## 確認

- [CollectionPlaybackOrderTest](../../app/src/test/java/com/github/stm7128/hycohyco/ui/player/CollectionPlaybackOrderTest.kt) および [PlaybackQueueBuilderTest](../../app/src/test/java/com/github/stm7128/hycohyco/ui/player/PlaybackQueueBuilderTest.kt) で、サーバー並び替え後のコレクション表示順（ショート・空 ID・重複除外後）そのままのキュー構築と投稿者ショート一覧の棲み分けを確認する。
- [PlayerFinalStabilizationTest](../../app/src/test/java/com/github/stm7128/hycohyco/ui/player/PlayerFinalStabilizationTest.kt) で READY 前の誤保存、外部停止直前の位置、初回画質変更中のアカウント切替を確認する。
- [PlaybackQueueBridgeTest](../../app/src/test/java/com/github/stm7128/hycohyco/player/PlaybackQueueBridgeTest.kt)・[PlaybackQueueBridgeDispatchTest](../../app/src/test/java/com/github/stm7128/hycohyco/player/PlaybackQueueBridgeDispatchTest.kt)・[PlayerQueueBridgeLifecycleTest](../../app/src/test/java/com/github/stm7128/hycohyco/ui/player/PlayerQueueBridgeLifecycleTest.kt)・[PlayerQueueBridgeRaceTest](../../app/src/test/java/com/github/stm7128/hycohyco/ui/player/PlayerQueueBridgeRaceTest.kt) で、所有者交代・並行更新・外部再生中の異なる可否通知やキュー編集・通常開始とショート開始の順序逆転・同一キュー構成での通常復帰・外部停止・スキップ可否とハンドラ取得の整合・再入・アカウント切替・スコープ取消を確認する。
- [QueueAwareSessionPlayerVirtualDiffTest](../../app/src/test/java/com/github/stm7128/hycohyco/player/service/QueueAwareSessionPlayerVirtualDiffTest.kt) と [HycoWidgetUpdaterTest](../../app/src/test/java/com/github/stm7128/hycohyco/ui/widget/HycoWidgetUpdaterTest.kt) で通知の差分とウィジェット同期を確認する。
- [ShortsPageRaceAndCacheTest](../../app/src/test/java/com/github/stm7128/hycohyco/ui/shorts/ShortsPageRaceAndCacheTest.kt) と [SharedEnginePlaybackSwitchTest](../../app/src/test/java/com/github/stm7128/hycohyco/ui/shorts/SharedEnginePlaybackSwitchTest.kt) で、A→B→C 連続遷移の遅延応答・先読みキャッシュ隔離・履歴失敗継続・共有再生エンジン上の速度/リピート退避復帰と外部停止を確認する。自動先読みの開始前に応答を保留し、取得開始を確認してからアカウントを切り替え、旧応答の返却と旧 Job の終了後にキャッシュを検査する。
- [PlaybackStatsTrackerTest](../../app/src/test/java/com/github/stm7128/hycohyco/domain/model/PlaybackStatsTrackerTest.kt) で 2 倍速でも実時間 10 秒・1 回、2 秒スキップで 2 秒・0 回、3 秒＋一時停止＋2 秒で 5 秒・1 回、A→B→A と明示的な開き直しの再カウント、ID 不明時の非流用、日跨ぎ分割と午前0時ちょうどの翌日計上、壁時計急変・単調時計逆行の非増減、保存失敗復元を、[PlaybackStatsShortVideoTest](../../app/src/test/java/com/github/stm7128/hycohyco/domain/model/PlaybackStatsShortVideoTest.kt) で 5 秒未満の自然終了・初回ループ 1 回、末尾シーク／途中開始の非加算、後確定した尺と 250ms 以下の再評価を確認する。
- [PlaybackStatsRecorderTest](../../app/src/test/java/com/github/stm7128/hycohyco/data/repository/PlaybackStatsRecorderTest.kt) で保存失敗後の再試行・キャンセル再送出・保存中の削除直列化と再計測・保存失敗後の削除で保留差分が復活しないこと・全削除・削除 DB 失敗時の保留維持・Mutex 待機キャンセルを、[PlaybackStatsRecorderTickerTest](../../app/src/test/java/com/github/stm7128/hycohyco/data/repository/PlaybackStatsRecorderTickerTest.kt) で仮想時間による定期保存ジョブの開始・停止・再開と失敗再試行を、[LibraryRepositoryStatsDeletionTest](../../app/src/test/java/com/github/stm7128/hycohyco/data/repository/LibraryRepositoryStatsDeletionTest.kt) で履歴削除失敗時の保留維持、Mutex 待機キャンセル、保存待ち中のアカウント切替・同一 ID 再ログインによる削除拒否、履歴 0 件の正常削除時の保留破棄を、[PlaybackStatsPlaybackBridgeTest](../../app/src/test/java/com/github/stm7128/hycohyco/player/PlaybackStatsPlaybackBridgeTest.kt) で同一動画の再試行／再準備と明示的な開き直し／別動画切替の区切り、切替失敗時に旧区間だけ保存して失敗先へ付け替えないこと、アカウント切替停止で旧計測を閉じ切替だけでは回数を加算しないことを、[LibraryRepositoryWatchHistorySessionTest](../../app/src/test/java/com/github/stm7128/hycohyco/data/repository/LibraryRepositoryWatchHistorySessionTest.kt) で端末履歴削除への連動と取り込み分のみ削除の非連動を、[ShortsPlaybackStatsRetryTest](../../app/src/test/java/com/github/stm7128/hycohyco/ui/shorts/ShortsPlaybackStatsRetryTest.kt) でショート再試行の5秒到達前後の重複防止を確認する。
- [HycoPlaybackServiceMediaControllerAndroidTest](../../app/src/androidTest/java/com/github/stm7128/hycohyco/player/service/HycoPlaybackServiceMediaControllerAndroidTest.kt) は端末用。NEXT が有効になってから要求し、実際のコールバックを待つ。通知、ロック画面、PiP、Bluetooth、HyperOS の表示と連続操作は別途実機で確認する。

- [PlayerCommentSessionIsolationTest](../../app/src/test/java/com/github/stm7128/hycohyco/ui/player/PlayerCommentSessionIsolationTest.kt) で通常動画の再生中にアカウントを切り替え、切替前 3 秒と切替後 2 秒で視聴時間 5 秒・再生回数 1 回になることを確認する。

## 端末での確認手順

Debug APK（`com.github.stm7128.hycohyco.debug`）を起動し、端末の日付と対象動画 ID を控える。`playback_stats_daily` の日付と動画 ID は文字列、視聴時間（ミリ秒）と回数は整数。各項目は個別に開始前との差を確認する。5 秒の判定にはバッファ中や一時停止中を含めず、境界を確認するときは実再生が累計 5 秒以上になったことを確かめる。

1. アプリを起動したまま Android Studio の **View → Tool Windows → App Inspection → Database Inspector** で Debug プロセスを選択する。`hycohyco_library.db` の **Open New Query tab** で次の SQL を実行して基準値を控える。一時停止時の保存は非同期なので、判定前にクエリを再実行して反映を確認する。再生を継続する試験の途中では強制停止しない。

   ```sql
   SELECT watch_date, video_id, watch_duration_ms, play_count
   FROM playback_stats_daily ORDER BY watch_date, video_id;
   ```

   **自動確認**　対象の端末 ID を固定し、`android layout --device=<端末ID> --flat` の Debug ウィンドウで対象動画と操作要素を確認する。一意な表示文字列なら `android input --device=<端末ID> tap 'txt=/^対象の表示文字列$/'`、一時停止は対象プレイヤーの一時停止ボタンを使用する。メディアキーは対象が再生中の唯一のメディアセッションだと確認できる場合に限る。操作後の画面状態と保存後の差分を照合する。CLI 起動時間や読み込み時間もあるため、コマンド間の待ち時間だけで再生秒数を決めない。

   CLI に SQLite 参照機能がない場合は `adb -s <端末ID> exec-out run-as com.github.stm7128.hycohyco.debug cat databases/hycohyco_library.db` で一時領域にバイナリで取得する。`-wal` が存在すれば同じ要領で同じフォルダに取得する。稼働中の DB と WAL は連続取得した内容が安定するまで再取得し、SQLite で読めない場合や整合を確認できない場合は判定を保留して Inspector で確認する。コピーは検証後に破棄し、報告は動画を匿名化した差分に限る。

   通常動画・ショート・再生状態の照合は自動化できる。履歴削除・アカウント切替は [開発規約](../../AGENTS.md) に従って個別に許可された場合だけ操作する。

2. 通常動画 A を開き、約 10 秒再生して一時停止し、戻る。今日の A の行が視聴時間 +約 10 秒、再生回数 +1 になる。次に A を開き直して約 2 秒で戻ると、視聴時間 +約 2 秒、再生回数は増えない。
3. 短尺（5 秒未満）のショートを開き、ループを 2 回以上跨ぐまで再生する。今日の動画 ID の行の視聴時間が実再生時間だけ増え、再生回数は +1 のみ。末尾へシークして終了しただけの別ショートは再生回数 +0。
4. オフライン保存済み動画を開き約 6 秒再生して停止する。通常再生と同じ動画 ID の行に視聴時間 +約 6 秒、再生回数 +1 が加算される。
5. 通常動画 A を再生したままホームへ戻り（バックグラウンド再生）、約 6 秒後にアプリへ戻る。バックグラウンド中も再生していた実時間が加算され、再生回数は 1 セッションで +1 のみ。通知から一時停止した待機時間は加算されない。
6. A を約 3 秒再生して画面回転・PiP 移行・画質変更を行い、さらに約 2 秒再生する。A の視聴時間 +約 5 秒、再生回数 +1 で重複しない。
7. **プロセス再起動**　A を約 6 秒再生して一時停止し、DB で約 6 秒・1 回の増加を確認してから強制停止する。再起動後に A を新たに約 6 秒再生し、一時停止後に Inspector を再接続して保存結果を確認する。合計の増加は約 12 秒・2 回。保存完了前に強制終了した場合は未保存分が失われ得る。
8. **履歴削除**　端末履歴から A を単件削除すると A の統計行が消える。次に A を再生中に削除し、約 2 秒後に一時停止する。削除後の約 2 秒・0 回だけが残る。プレイヤーを閉じずに再開し、さらに約 3 秒再生して累計 5 秒に達すると 1 回になる。途中で停止して開き直した場合、2 秒と 3 秒は別セッションなので合計 5 秒・0 回。全削除は履歴を消してよい環境で再生を停止してから行い、統計が空になることを確認する。取り込み履歴のみの削除やクラウド同期では統計は変化しない。
9. **アカウント切替**　通常動画 A を再生し、アカウントを切り替える。切替操作自体では回数を加算しない。統計はアカウントにかかわらず同じ日付・動画 ID の行に合算される。
   - 再生が続く場合は、切替操作中も含めて同一セッションで計測する。切替前 3 秒と切替後 2 秒なら、合計 5 秒・1 回。操作に時間がかかっても回数は 1 回のまま。
   - 切替時にプレイヤーが停止した場合は、再度開いた時点で新しいセッションになる。停止前 3 秒と再生し直した後の 2 秒なら合計 5 秒・0 回。新しいセッションだけで 5 秒に達すると 1 回になる。

## シークバーのストーリーボードプレビュー（M88）

- オンライン再生準備完了後、`PlayerQualityAndRetryOperations` から `launchStoryboardLoad` がバックグラウンドで `VideoRepository.getVideoStoryboard` を 1 回だけ呼び出す（既存 `WatchDataCache` を再利用し、`isStoryboardAvailable != true` なら追加通信なし）。失敗はサイレント無視し、再生を阻害しない。
- 動画切替・`closePlayer()`・外部 STOP・オフライン移行・アカウント切替時は `storyboardLoadJob` をキャンセルし、`PlayerUiState.storyboard` を `null` へ初期化する。
- `StoryboardSheetCache` はシーク操作されるまでシート画像を取得せず、ドラッグ時に該当シート＋前後 1 シートのみをオンデマンド取得（LRU 最大 6 シート・重複抑止・IO デコード）する。`videoId` 変化または破棄時に即解放する。
- `SeekBarPreviewPopup` は `HycoVideoSeekBar` と `InteractiveMiniBottomSeekBar` の双方から共通利用され、サムネイル読込済み時は `Canvas.drawImage` で該当 1 フレームを切り出し描画し、非対応・取得失敗時は指追従の時刻ピル（盛り上がり区間近傍表示付き）へフォールバックする。

## ショートの端末履歴

`ShortsQueueOperations.saveHistoryIfNeeded` は保存に失敗しても再生を続け、動画 ID や例外の内容を含まない警告を記録する。キャンセルはログに残さず再送出する。`ShortsHistoryFailureTest` で両経路を確認する。
