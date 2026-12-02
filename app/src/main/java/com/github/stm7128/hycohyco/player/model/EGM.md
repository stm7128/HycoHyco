# model

## Overview
Playback state model and convenience accessor extensions shared across `NicoPlaybackManager` and player UI consumers.

## Interface
- `[PlaybackState.kt:PlaybackState]` - Sealed interface with states `Idle`, `Buffering(currentPositionMs, durationMs)`, `Ready(isPlaying, currentPositionMs, durationMs, bufferedPositionMs)`, `Ended`, and `Error(message)`.
- `[PlaybackState.kt:isPlaying]` - Extension property returning `true` when state is `PlaybackState.Ready` with `isPlaying == true`.
- `[PlaybackState.kt:isBuffering]` - Extension property returning `true` when state is `PlaybackState.Buffering`.
- `[PlaybackState.kt:currentPositionMs]` - Extension property returning `currentPositionMs` for `Ready`/`Buffering`, otherwise `0L`.
- `[PlaybackState.kt:durationMs]` - Extension property returning `durationMs` for `Ready`/`Buffering`, otherwise `0L`.
- `[PlaybackState.kt:bufferedPositionMs]` - Extension property returning `bufferedPositionMs` for `Ready`, otherwise `0L`.

## Invariants
- `[PlaybackState.kt:isPlaying]` is `true` if and only if the receiver is `PlaybackState.Ready` with `isPlaying == true`.
- `[PlaybackState.kt:currentPositionMs]` and `[PlaybackState.kt:durationMs]` evaluate to `0L` for `Idle`, `Ended`, and `Error`; `[PlaybackState.kt:bufferedPositionMs]` evaluates to `0L` for all states except `PlaybackState.Ready`.

## Side Effects
- None

## Verification
- Run: `./gradlew :app:assembleDebug`
