# domain.util

## Overview
Pure Kotlin domain utilities free of Android framework dependencies: thread-safe date/time formatters, Niconico URL/ID intent parsing, and cancellation-safe coroutine exception wrapping.

## Interface
- `[DateTimeFormatters.kt:DateTimeFormatters]` - Exposes `formatEpochMillisToDate(millis: Long)` and `formatCurrentForBackup()`.
- `[NicoUrlParser.kt:NicoParsedIntent]` - Sealed interface (`PlayVideo`, `PlayShort`, `OpenUser`, `OpenMylist`, `OpenSeries`).
- `[NicoUrlParser.kt:NicoUrlParser]` - Exposes `parse(text: String?)` and `parseUrlString(urlString: String)` to extract `NicoParsedIntent` and start timestamps (`?from=`, `?start=`).
- `[NicoVideoId.kt:isStoredNicoVideoId]` - Validates local stored/backup video IDs against `[a-zA-Z0-9_-]{1,32}`.
- `[SuspendCatching.kt:suspendRunCatching]` - Inline `runCatching` replacement for suspend blocks.

## Invariants
- `[SuspendCatching.kt:suspendRunCatching]`: Catches and immediately rethrows `kotlinx.coroutines.CancellationException` to preserve structured concurrency, wrapping all other `Throwable` values in `Result.failure`.
- `[NicoUrlParser.kt:NicoUrlParser]`: Avoids Android SDK `Uri` dependencies; normalizes extracted video IDs to lowercase and emits `NicoParsedIntent.PlayShort` for `/shorts/` paths or `ss*` IDs.
- `[NicoUrlParser.kt:NicoUrlParser.parseUrlString]`: HTTP(S) の `nicovideo.jp`・`nicovideo.gay`（サブドメインを含む）と `nico.ms` を厳密に照合する。`nicovideo.gay` の処理は動画に限る。共有テキストの直接 ID 抽出は URL 部分を除いた本文に対して行う。
- `[DateTimeFormatters.kt:DateTimeFormatters]`: Uses `java.time.format.DateTimeFormatter` (`ZoneId.systemDefault()`); returns `""` for `millis <= 0L` or format errors, and `"backup"` on backup timestamp formatting errors.

## Side Effects
- None

## Verification
- Run: `./gradlew :app:assembleDebug`
