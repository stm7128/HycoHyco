# gesture

## Overview
Touch gesture overlay container and visual HUD feedback components handling tap-to-toggle controls, double-tap seek, long-press 2.0x speed, vertical drag brightness/volume control, and non-fullscreen downward swipe minimization.

## Interface
- `[PlayerGestureState.kt:PlayerGestureOverlay]` - Sealed interface representing active HUD states (`None`, `Brightness(percent)`, `Volume(percent)`, `Seek(deltaSeconds)`, `Speed2x`).
- `[PlayerGestureBox.kt:PlayerGestureBox]` - `@Composable` gesture wrapper detecting taps, double-taps, long-press 2.0x playback, vertical brightness/volume drags, and downward swipe minimization, hosting `PlayerGestureHud`.
- `[PlayerGestureHud.kt:PlayerGestureHud]` - `@Composable` `BoxScope` extension rendering the top-center `2.0x` pill (`Speed2x`) and centered brightness/volume/seek indicator box.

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
