# gesture

## Overview
Touch gesture overlay container and visual HUD feedback components handling tap-to-toggle controls, double-tap seek, long-press 2.0x speed, vertical drag brightness/volume control, and non-fullscreen downward swipe minimization.

## Interface
- `[PlayerGestureState.kt:PlayerGestureOverlay]` - Sealed interface representing active HUD states (`None`, `Brightness(percent)`, `Volume(percent)`, `Seek(deltaSeconds)`, `Speed2x`).
- `[PlayerGestureBox.kt:PlayerGestureBox]` - タップ・ダブルタップシーク・長押し 2.0x 倍速・左右端上下ドラッグ輝度/音量・中央（30%〜70%）上下スワイプ縦⇔全画面/最小化を検知し、呼び出し側から注入された `hudOverlay` スロットへ `PlayerGestureOverlay` 状態を渡すジェスチャーコンテナ。
- `[PlayerGestureZoneUtils.kt:isInsidePlayerGestureSafeZone]`, `[PlayerGestureZoneUtils.kt:isCenterGestureZone]`, `[PlayerGestureZoneUtils.kt:isScreenSwipeAllowed]`, `[PlayerGestureZoneUtils.kt:isBrightnessVolumeDragAllowed]`, `[PlayerGestureZoneUtils.kt:resolveVerticalSwipeAction]` - 上下システムエッジのデッドゾーン・中央スワイプ限定・輝度音量ドラッグ領域の純粋判定ロジック（JVM 単体テスト対象）。

## Invariants
- `[PlayerGestureBox.kt:PlayerGestureBox]` enables brightness/volume vertical drag only when `gestureMode == PlayerGestureMode.ALWAYS` or (`gestureMode == PlayerGestureMode.FULLSCREEN_ONLY && isFullscreen`), and only inside `[isInsidePlayerGestureSafeZone]` (上端は全画面時 `max(48dp, システム上端)` / 通常時 `28dp`、下端はシステム下部・シークバー 22% 帯を除外して OS ステータスバー／ナビバー引き出しスワイプを保護)。
- `[PlayerGestureBox.kt:PlayerGestureBox]` restricts screen transition vertical swipe (`isScreenSwipeAllowed`) strictly to the center zone (`30%..70%`) inside the safe vertical band, never triggering on left/right outer edges even when brightness/volume drag is disabled.
- `[PlayerGestureBox.kt:PlayerGestureBox]` prioritizes non-fullscreen downward minimize swipe (`!isFullscreen && onMinimize != null`): suppresses brightness/volume drag once `verticalDragAccumulator > 12.dp.toPx()` and invokes `onMinimize()` when `verticalDragAccumulator > 45.dp.toPx()`.
- `[PlayerGestureBox.kt:PlayerGestureBox]` clamps window `screenBrightness` to `[0.01f, 1.0f]` and `AudioManager.STREAM_MUSIC` volume ratio to `[0f, 1f]` (`targetVol` in `[0, maxVol]`).
- `[PlayerGestureBox.kt:PlayerGestureBox]` stores `currentSpeedState` into `speedBeforeLongPress` on long-press start and restores `onSpeedChange(speedBeforeLongPress)` on release only if `isLongPress2xActive` is true.

## Side Effects
- `[PlayerGestureBox.kt:PlayerGestureBox]` reads `Settings.System.SCREEN_BRIGHTNESS` via `context.contentResolver` as fallback brightness, mutates `Activity.window.attributes.screenBrightness` during left-side vertical drag, and resets it to `WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE` in `DisposableEffect.onDispose`.
- `[PlayerGestureBox.kt:PlayerGestureBox]` reads and updates `AudioManager.STREAM_MUSIC` volume via `audioManager.setStreamVolume` during right-side vertical drag.
- `[PlayerGestureBox.kt:PlayerGestureBox]` launches a coroutine timeout (`hideJob`) in `rememberCoroutineScope()` to reset `overlayState` to `PlayerGestureOverlay.None` and invokes callbacks `onToggleControls`, `onSeekBy`, `onSpeedChange`, and `onMinimize`.

## Verification
- Run: `./gradlew :app:testDebugUnitTest :app:assembleDebug`
