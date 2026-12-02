# gesture

## Overview
Touch gesture overlay container and visual HUD feedback components handling tap-to-toggle controls, double-tap seek, long-press 2.0x speed, vertical drag brightness/volume control, and non-fullscreen downward swipe minimization.

## Interface
- `[PlayerGestureState.kt:PlayerGestureOverlay]` - Sealed interface representing active HUD states (`None`, `Brightness(percent)`, `Volume(percent)`, `Seek(deltaSeconds)`, `Speed2x`).
- `[PlayerGestureBox.kt:PlayerGestureBox]` - タップ・ダブルタップシーク・長押し 2.0x 倍速・左右端上下ドラッグ輝度/音量・中央（30%〜70%）上下スワイプ縦⇔全画面/最小化を検知し、`HycoTheme.colors.primary` を `accentColor` として `PlayerGestureHud` へ渡すジェスチャーコンテナ。
- `[PlayerGestureZoneUtils.kt:isCenterGestureZone]`, `[PlayerGestureZoneUtils.kt:isBrightnessVolumeDragAllowed]`, `[PlayerGestureZoneUtils.kt:resolveVerticalSwipeAction]` - 中央スワイプ領域と輝度・音量ドラッグ領域の純粋判定ロジック（JVM 単体テスト対象）。
- `[PlayerGestureHud.kt:PlayerGestureHud]` - 上部中央 `2.0x` ピルおよび中央の輝度/音量/シーク HUD を描画する `BoxScope` 拡張（`player -> ui` 逆依存回避のため `accentColor: Color` を引数で受け取る）。

## Invariants
- `[PlayerGestureBox.kt:PlayerGestureBox]` enables brightness/volume vertical drag only when `gestureMode == PlayerGestureMode.ALWAYS` or (`gestureMode == PlayerGestureMode.FULLSCREEN_ONLY && isFullscreen`), and only when `offset.y < size.height * 0.78f` (excluding the bottom 22% seekbar zone).
- `[PlayerGestureBox.kt:PlayerGestureBox]` prioritizes non-fullscreen downward minimize swipe (`!isFullscreen && onMinimize != null`): suppresses brightness/volume drag once `verticalDragAccumulator > 12.dp.toPx()` and invokes `onMinimize()` when `verticalDragAccumulator > 45.dp.toPx()`.
- `[PlayerGestureBox.kt:PlayerGestureBox]` clamps window `screenBrightness` to `[0.01f, 1.0f]` and `AudioManager.STREAM_MUSIC` volume ratio to `[0f, 1f]` (`targetVol` in `[0, maxVol]`).
- `[PlayerGestureBox.kt:PlayerGestureBox]` stores `currentSpeedState` into `speedBeforeLongPress` on long-press start and restores `onSpeedChange(speedBeforeLongPress)` on release only if `isLongPress2xActive` is true.
- `[PlayerGestureHud.kt:PlayerGestureHud]` renders `PlayerGestureOverlay.Speed2x` at `Alignment.TopCenter` and non-`None`/non-`Speed2x` states at `Alignment.Center`.

## Side Effects
- `[PlayerGestureBox.kt:PlayerGestureBox]` reads `Settings.System.SCREEN_BRIGHTNESS` via `context.contentResolver` as fallback brightness, mutates `Activity.window.attributes.screenBrightness` during left-side vertical drag, and resets it to `WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE` in `DisposableEffect.onDispose`.
- `[PlayerGestureBox.kt:PlayerGestureBox]` reads and updates `AudioManager.STREAM_MUSIC` volume via `audioManager.setStreamVolume` during right-side vertical drag.
- `[PlayerGestureBox.kt:PlayerGestureBox]` launches a coroutine timeout (`hideJob`) in `rememberCoroutineScope()` to reset `overlayState` to `PlayerGestureOverlay.None` and invokes callbacks `onToggleControls`, `onSeekBy`, `onSpeedChange`, and `onMinimize`.

## Verification
- Run: `./gradlew :app:assembleDebug`
