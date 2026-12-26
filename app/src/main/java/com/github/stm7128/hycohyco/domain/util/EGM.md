# domain.util

## Overview
Pure Kotlin domain utilities free of Android framework dependencies: thread-safe date/time formatters, Niconico URL/ID intent parsing, and cancellation-safe coroutine exception wrapping.

## Interface
- `[SafeNgRegex.kt:compileSafeNgRegex]` - NG正規表現の文字数・危険な構造・構文を検証し、利用可能な場合だけコンパイル済み正規表現を返す。
- `[DateTimeFormatters.kt:DateTimeFormatters]` - Exposes `formatEpochMillisToDate(millis: Long)`, `formatEpochMillisToDateTime(millis: Long)`, `formatDurationSeconds(totalSeconds: Long)`, `formatDurationMs(millis: Long)`, and `formatCurrentForBackup()`.
- `[NicoUrlParser.kt:NicoParsedIntent]` - Sealed interface (`PlayVideo`, `PlayShort`, `OpenUser`, `OpenMylist`, `OpenSeries`).
- `[NicoUrlParser.kt:NicoUrlParser]` - Exposes `parse(text: String?)`, `parseDirectSearchInput(query: String?)`, and `parseUrlString(urlString: String)` to extract `NicoParsedIntent` and start timestamps (`?from=`, `?start=`).
- `[NicoUrlStartTime.kt:resolveExternalNicoIntent]` / `[NicoUrlStartTime.kt:parseNicoStartMs]` - Separates `ACTION_VIEW` (strict URL parsing) from `ACTION_SEND` (shared text parsing), and safely parses start timestamps (percent-decoding `%3A`, rejecting negative/non-finite/overflowing values).
- `[NicoVideoId.kt:isStoredNicoVideoId]`, `[NicoVideoId.kt:nicoVideoIdPattern]`, `[NicoVideoId.kt:nicoVideoIdWordPattern]` - Validates local stored/backup video IDs against `[a-zA-Z0-9_-]{1,32}` and shares the canonical `(?:sm|nm|so|ss)\d+` regexes across `NicoUrlParser` and `NicoTrustedUrls`.
- `[SuspendCatching.kt:suspendRunCatching]` - Inline `runCatching` replacement for suspend blocks.

## Invariants
- `[SafeNgRegex.kt:compileSafeNgRegex]`: 最大200文字と制限された構造を要求し、過度なバックトラッキングにつながる反復・後方参照などを拒否する。設定保存/読込とバックアップ復元で共有する。
- `[SuspendCatching.kt:suspendRunCatching]`: Catches and immediately rethrows `kotlinx.coroutines.CancellationException` to preserve structured concurrency, wrapping all other `Throwable` values in `Result.failure`.
- `[NicoUrlParser.kt:NicoUrlParser]`: Avoids Android SDK `Uri` dependencies; normalizes extracted video IDs to lowercase and emits `NicoParsedIntent.PlayShort` for `/shorts/` paths or `ss*` IDs.
- `[NicoUrlParser.kt:NicoUrlParser.parseUrlString]`: HTTP(S) 既定ポートの許可ホスト（`nicovideo.jp` / `www.nicovideo.jp` / `sp.nicovideo.jp`、`nicovideo.gay` / `www.nicovideo.gay` / `sp.nicovideo.gay`、`nico.ms`）を厳密に照合する。先頭パス一致と単一セグメント（任意の単一末尾スラッシュのみ許容）・単独 ID・正の数値 ID 検証のみ受理し、余分な末尾パスや非対応パスからのフォールバック抽出は行わない。`nicovideo.gay` は `/watch/`・`/shorts/` の動画に限る。共有テキストおよび直接検索入力でも非正数 ID（`0` 等）を拒否し、URL 部分を除いた本文から抽出する。
- `[DateTimeFormatters.kt:DateTimeFormatters]`: Uses `java.time.format.DateTimeFormatter` (`ZoneId.systemDefault()`); returns `""` for `millis <= 0L` or format errors, and `"backup"` on backup timestamp formatting errors.

## Side Effects
- None

## Verification
- Run: `./gradlew :app:assembleDebug`
