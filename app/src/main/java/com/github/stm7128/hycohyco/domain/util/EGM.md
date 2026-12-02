# domain.util

## Overview
Pure Kotlin domain utilities free of Android framework dependencies: thread-safe date/time formatters, Niconico URL/ID intent parsing, and cancellation-safe coroutine exception wrapping.

## Interface
- `[DateTimeFormatters.kt:DateTimeFormatters]` - Exposes `formatEpochMillisToDate(millis: Long)` and `formatCurrentForBackup()`.
- `[NicoUrlParser.kt:NicoParsedIntent]` - Sealed interface (`PlayVideo`, `PlayShort`, `OpenUser`, `OpenMylist`, `OpenSeries`).
- `[NicoUrlParser.kt:NicoUrlParser]` - Exposes `parse(text: String?)` and `parseUrlString(urlString: String)` to extract `NicoParsedIntent` and start timestamps (`?from=`, `?start=`).
- `[SuspendCatching.kt:suspendRunCatching]` - Inline `runCatching` replacement for suspend blocks.

## Invariants
- `[SuspendCatching.kt:suspendRunCatching]`: Catches and immediately rethrows `kotlinx.coroutines.CancellationException` to preserve structured concurrency, wrapping all other `Throwable` values in `Result.failure`.
- `[NicoUrlParser.kt:NicoUrlParser]`: Avoids Android SDK `Uri` dependencies; normalizes extracted video IDs to lowercase and emits `NicoParsedIntent.PlayShort` for `/shorts/` paths or `ss*` IDs.
- `[NicoUrlParser.kt:NicoUrlParser.parseUrlString]`: Supports `nicovideo.jp` and `nico.ms` for videos, users, mylists, and series, excludes `nicovideo.gay` from `/user/`, `/mylist/`, and `/series/` matching (while the final fallback `VIDEO_ID_REGEX.find(path)` still resolves video IDs across any host/path), and clamps pure-numeric `parseStartMs` seconds values to `>= 0L` (while `mm:ss` and `hh:mm:ss` branches compute milliseconds directly without clamping).
- `[DateTimeFormatters.kt:DateTimeFormatters]`: Uses `java.time.format.DateTimeFormatter` (`ZoneId.systemDefault()`); returns `""` for `millis <= 0L` or format errors, and `"backup"` on backup timestamp formatting errors.

## Side Effects
- None

## Verification
- Run: `./gradlew :app:assembleDebug`
