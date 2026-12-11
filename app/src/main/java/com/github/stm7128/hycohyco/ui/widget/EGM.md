# ui/widget

## Overview
Android home-screen Glance AppWidget package displaying active playback metadata and dispatching play/pause and 10-second seek controls to `NicoPlaybackManager`.

## Interface
- `[HycoPlayerWidget.kt:HycoPlayerWidget]` - `GlanceAppWidget`（`SizeMode.Responsive`・`appWidgetBackground`・`ColorFilter.tint`・48dp タッチターゲット・`< API 31` 用 `createHycoWidgetColorProviders()`・`onCompositionError` フォールバック対応） rendering media metadata and control buttons backed by `PreferencesGlanceStateDefinition`.
- `[HycoPlayerWidgetKeys.kt:HycoPlayerWidgetKeys]` - Shared DataStore preference keys (`KEY_IS_PLAYING`, `KEY_HAS_MEDIA`, `KEY_TITLE`, `KEY_ARTIST`, `KEY_VIDEO_ID`) and broadcast action constants (`ACTION_TOGGLE_PLAY_PAUSE`, `ACTION_SEEK_BACKWARD`, `ACTION_SEEK_FORWARD`).
- `[HycoPlayerWidgetReceiver.kt:HycoPlayerWidgetReceiver]` - `GlanceAppWidgetReceiver` handling widget broadcast actions and forwarding commands to `NicoPlaybackManager`.
- `[HycoWidgetUpdater.kt:HycoWidgetUpdater]` - Singleton updater pushing playback state changes to all placed `HycoPlayerWidget` instances.

## Invariants
- `[HycoPlayerWidget.kt:HycoPlayerWidget]` and `[HycoWidgetUpdater.kt:HycoWidgetUpdater]` read and write widget state exclusively through `HycoPlayerWidgetKeys` in `PreferencesGlanceStateDefinition`.
- `[HycoPlayerWidget.kt:HycoPlayerWidget]` は `LocalSize` で 180 dp 帯と 260 dp 帯を分ける。メディアありでは狭幅に再生／一時停止、広幅には前後 10 秒のシークも表示する。メディアがない場合はアプリ起動を案内する。
- `[HycoPlayerWidgetReceiver.kt:HycoPlayerWidgetReceiver]` resolves `NicoPlaybackManager` via `GlobalContext.getOrNull()?.get<NicoPlaybackManager>()` and catches exceptions so broadcasts when the app/Koin context is inactive fail safely.
- `[HycoWidgetUpdater.kt:HycoWidgetUpdater]` returns early when `glanceIds.isEmpty()` and catches exceptions to prevent crashes from widget sync failures.

## Side Effects
- `[HycoPlayerWidgetReceiver.kt:HycoPlayerWidgetReceiver]` mutates playback state on `NicoPlaybackManager` (`togglePlayPause()`, `seekBy(±10_000L)`) and triggers `HycoWidgetUpdater.updatePlaybackState`.
- `[HycoWidgetUpdater.kt:HycoWidgetUpdater]` launches coroutines on `Dispatchers.Default + SupervisorJob()` to persist widget DataStore preferences (`updateAppWidgetState`) and push Glance AppWidget updates (`HycoPlayerWidget().update`).

## Verification
- Run: `./gradlew :app:assembleDebug`
