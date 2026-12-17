# domain.usecase

## Overview
Domain use cases encapsulating cross-repository or filesystem-backed business logic. Currently provides offline playback asset resolution for downloaded videos and comments.

## Interface
- `[OfflinePlaybackResolver.kt:OfflinePlaybackData]` - Resolved offline playback bundle containing video/audio/playlist file paths, loaded comments, duration, and `isAudioOnly` flag.
- `[OfflinePlaybackResolver.kt:OfflinePlaybackResolver]` - `DownloadRepository` backed suspend use case exposing `resolve(videoId: String): OfflinePlaybackData?` on IO dispatcher.

## Invariants
- `[OfflinePlaybackResolver.kt:OfflinePlaybackResolver.resolve]`: Returns `null` unless a `DownloadStatus.COMPLETED` entry exists in `DownloadRepository` with a non-null `mediaFilePath` parent directory containing at least one existing non-empty file among `video.mp4`, `audio.m4a`, or `master.m3u8`.
- `[OfflinePlaybackResolver.kt:OfflinePlaybackResolver.resolve]`: Sets `isAudioOnly = true` whenever `downloadType == DownloadType.AUDIO_ONLY_AND_DANMAKU` or `video.mp4` is absent/empty.

## Side Effects
- `[OfflinePlaybackResolver.kt:OfflinePlaybackResolver.resolve]`: `suspend` API; DB lookup, media existence checks and local comment JSON parsing run on `Dispatchers.IO`. Comment read failure is exposed as `commentsAvailable=false` while playable media remains usable.

## Verification
- Run: `./gradlew :app:assembleDebug`
