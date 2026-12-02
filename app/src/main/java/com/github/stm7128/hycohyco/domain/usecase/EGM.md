# domain.usecase

## Overview
Domain use cases encapsulating cross-repository or filesystem-backed business logic. Currently provides offline playback asset resolution for downloaded videos and comments.

## Interface
- `[OfflinePlaybackResolver.kt:OfflinePlaybackData]` - Resolved offline playback bundle containing video/audio/playlist file paths, loaded comments, duration, and `isAudioOnly` flag.
- `[OfflinePlaybackResolver.kt:OfflinePlaybackResolver]` - Use case initialized with `DownloadRepository`, exposing `resolve(videoId: String): OfflinePlaybackData?`.

## Invariants
- `[OfflinePlaybackResolver.kt:OfflinePlaybackResolver.resolve]`: Returns `null` unless a `DownloadStatus.COMPLETED` entry exists in `DownloadRepository` with a non-null `mediaFilePath` parent directory containing at least one existing non-empty file among `video.mp4`, `audio.m4a`, or `master.m3u8`.
- `[OfflinePlaybackResolver.kt:OfflinePlaybackResolver.resolve]`: Sets `isAudioOnly = true` whenever `downloadType == DownloadType.AUDIO_ONLY_AND_DANMAKU` or `video.mp4` is absent/empty.

## Side Effects
- `[OfflinePlaybackResolver.kt:OfflinePlaybackResolver.resolve]`: Performs synchronous disk checks (`File.exists()`, `File.length()`) for `video.mp4`, `audio.m4a`, and `master.m3u8`, and reads local comment JSON through `DownloadRepository.loadLocalComments`.

## Verification
- Run: `./gradlew :app:assembleDebug`
