# ui/widget

## Overview
Android home-screen Glance AppWidget package displaying active playback metadata from `PlaybackSnapshotStore` and dispatching play/pause and 10-second seek controls through `HycoWidgetPlaybackAction` (`ActionCallback`) -> `PlaybackCommandDispatcher` (`Dispatchers.Main.immediate` + `MediaController`).

## Interface
- `[HycoPlayerWidget.kt:HycoPlayerWidget]` - `GlanceAppWidget`（`SizeMode.Responsive`・`appWidgetBackground`・`ColorFilter.tint`・48dp タッチターゲット・非 Adaptive `R.drawable.ic_hyco_widget_icon`・`< API 31` 用 `createHycoWidgetColorProviders()`・`onCompositionError` フォールバック対応） rendering media metadata and control buttons backed by `PreferencesGlanceStateDefinition`.
- `[HycoPlayerWidgetKeys.kt:HycoPlayerWidgetKeys]` - Shared DataStore preference keys (`KEY_IS_PLAYING`, `KEY_HAS_MEDIA`, `KEY_TITLE`, `KEY_ARTIST`, `KEY_VIDEO_ID`).
- `[HycoPlayerWidgetActions.kt:HycoWidgetPlaybackAction]` - `public`・引数なしコンストラクタの Glance `ActionCallback`。クリック時に `PlaybackSnapshotStore.isPlayerAttached` と `PlaybackCommandDispatcher` 経由で `MediaController` 操作を実行し、未稼働・実際のメディア不在時（`result.shouldResetWidget`）のみ未再生表示（`actionStartActivity<MainActivity>()` 導線）へ補正する（メディア保持中のサービス起動不能時はメタデータを消去しない）。
- `[HycoPlayerWidgetReceiver.kt:HycoPlayerWidgetReceiver]` - 公開 `GlanceAppWidgetReceiver`。`super.onUpdate` 側の標準 `goAsync()` のみを生かし、追加の `goAsync()` を呼ばずに `HycoWidgetUpdater.launchForceSync` で配置/更新・`ACTION_MY_PACKAGE_REPLACED` 時の強制同期を起動する。
- `[HycoWidgetUpdater.kt:HycoWidgetSyncEngine]` / `[HycoWidgetUpdater.kt:HycoWidgetUpdater]` - `Channel(Channel.CONFLATED)` と `workerJob` の `invokeOnCompletion` 管理により、購読開始前の通知取りこぼし・`CancellationException` 後の自動/手動同期停止・開始前キャンセル時の待機残留を防ぎつつ直列配信を行う更新基盤。

## Invariants
- `[HycoPlayerWidget.kt:HycoPlayerWidget]` and `[HycoWidgetUpdater.kt:HycoWidgetUpdater]` read and write widget state exclusively through `HycoPlayerWidgetKeys` in `PreferencesGlanceStateDefinition`.
- `[HycoPlayerWidget.kt:HycoPlayerWidget]` は `LocalSize` で 180 dp 帯と 260 dp 帯を分ける。メディアありでは狭幅に再生／一時停止、広幅には前後 10 秒のシークも表示する。メディアがない場合はアプリ起動を案内する。
- `[HycoPlayerWidgetActions.kt:HycoWidgetPlaybackAction]` および `[HycoPlayerWidget.kt:HycoPlayerWidget]` はバックグラウンドスレッドから `ExoPlayer` へ直接触れない。操作・状態取得は `PlaybackCommandDispatcher` 内の `Dispatchers.Main.immediate` に統一し、`isPlayerAttached == false` 時は `ExoPlayer` を新規生成せず未再生表示へ補正する。
- `[HycoWidgetUpdater.kt:HycoWidgetSyncEngine]` は単一ワーカーで最新スナップショットのみを直列配信し、`force == false` の同一スナップショットは重複排除、一部失敗時は確定更新を抑止して次回再試行する。

## Side Effects
- `[HycoHycoApp.kt:HycoHycoApp.onCreate]` が `[HycoWidgetUpdater.kt:HycoWidgetUpdater.startObserving]` を起動し、`PlaybackSnapshotStore.snapshot` を継続同期する。
- `[HycoPlayerWidgetActions.kt:HycoWidgetPlaybackAction]` は `PlaybackCommandDispatcher` 経由で `MediaController` / `HycoPlaybackService` に再生・一時停止・±10 秒シークを要求し、通常成功時の状態確定は `Player.Listener.onEvents` 経路へ委ねる。BAL 制限に適合させるため BroadcastReceiver からの直接 `startActivity` は行わず、`result.shouldResetWidget` 成立時（実際のメディア不在）のみ `HycoWidgetUpdater.applySnapshotDirect(..., PlaybackSnapshot.Empty)` で未再生状態へ補正する。

## Verification
- Run: `./gradlew :app:testDebugUnitTest :app:assembleRelease`
