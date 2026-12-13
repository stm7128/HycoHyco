# ui/widget

## Overview
Android home-screen Glance AppWidget package displaying active playback metadata from `PlaybackSnapshotStore` and dispatching play/pause and 10-second seek controls through `HycoWidgetPlaybackAction` (`ActionCallback`) -> `PlaybackCommandDispatcher` (`Dispatchers.Main.immediate` + `MediaController`).

## Interface
- `[HycoPlayerWidget.kt:HycoPlayerWidget]` - `GlanceAppWidget`（`SizeMode.Responsive`・`appWidgetBackground`・`ColorFilter.tint`・48dp タッチターゲット・非 Adaptive `R.drawable.ic_hyco_widget_icon`・`< API 31` 用 `createHycoWidgetColorProviders()`・`onCompositionError` フォールバック対応） rendering media metadata and control buttons backed by `PreferencesGlanceStateDefinition`.
- `[HycoPlayerWidgetKeys.kt:HycoPlayerWidgetKeys]` - Shared DataStore preference keys (`KEY_IS_PLAYING`, `KEY_HAS_MEDIA`, `KEY_TITLE`, `KEY_ARTIST`, `KEY_VIDEO_ID`).
- `[HycoPlayerWidgetActions.kt:HycoWidgetPlaybackAction]` - `public`・引数なしコンストラクタの Glance `ActionCallback`。クリック時に `PlaybackSnapshotStore.isPlayerAttached` と `PlaybackCommandDispatcher` 経由で `MediaController` 操作および実状態補正を実行する。
- `[HycoPlayerWidgetReceiver.kt:HycoPlayerWidgetReceiver]` - 公開 `GlanceAppWidgetReceiver`。配置/更新 (`onUpdate`) および `ACTION_MY_PACKAGE_REPLACED` 時に `HycoWidgetUpdater.launchForceSyncFromReceiver` で強制同期を行う。
- `[HycoWidgetUpdater.kt:HycoWidgetSyncEngine]` / `[HycoWidgetUpdater.kt:HycoWidgetUpdater]` - `PlaybackSnapshotStore.snapshot` を単一コルーチン上で直列購読し、重複排除・配置時強制同期・複数ウィジェット個別失敗処理（`CancellationException` 再送出）を行う更新基盤。

## Invariants
- `[HycoPlayerWidget.kt:HycoPlayerWidget]` and `[HycoWidgetUpdater.kt:HycoWidgetUpdater]` read and write widget state exclusively through `HycoPlayerWidgetKeys` in `PreferencesGlanceStateDefinition`.
- `[HycoPlayerWidget.kt:HycoPlayerWidget]` は `LocalSize` で 180 dp 帯と 260 dp 帯を分ける。メディアありでは狭幅に再生／一時停止、広幅には前後 10 秒のシークも表示する。メディアがない場合はアプリ起動を案内する。
- `[HycoPlayerWidgetActions.kt:HycoWidgetPlaybackAction]` および `[HycoPlayerWidget.kt:HycoPlayerWidget]` はバックグラウンドスレッドから `ExoPlayer` へ直接触れない。操作・状態取得は `PlaybackCommandDispatcher` 内の `Dispatchers.Main.immediate` に統一し、`isPlayerAttached == false` 時は `ExoPlayer` を新規生成せず未再生表示へ補正する。
- `[HycoWidgetUpdater.kt:HycoWidgetSyncEngine]` は単一ワーカーで最新スナップショットのみを直列配信し、`force == false` の同一スナップショットは重複排除、一部失敗時は確定更新を抑止して次回再試行する。

## Side Effects
- `[HycoHycoApp.kt:HycoHycoApp.onCreate]` が `[HycoWidgetUpdater.kt:HycoWidgetUpdater.startObserving]` を起動し、`PlaybackSnapshotStore.snapshot` を継続同期する。
- `[HycoPlayerWidgetActions.kt:HycoWidgetPlaybackAction]` は `PlaybackCommandDispatcher` 経由で `MediaController` / `HycoPlaybackService` に再生・一時停止・±10 秒シークを発行し、`HycoWidgetUpdater.applySnapshotDirect` で DataStore と Glance `RemoteViews` を即時再描画する。

## Verification
- Run: `./gradlew :app:testDebugUnitTest :app:assembleRelease`
