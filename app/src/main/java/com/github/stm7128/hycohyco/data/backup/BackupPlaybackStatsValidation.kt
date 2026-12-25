package com.github.stm7128.hycohyco.data.backup

import com.github.stm7128.hycohyco.domain.util.isStoredNicoVideoId
import java.time.LocalDate

// 1 日（24 時間）の視聴時間上限
internal const val MAX_BACKUP_PLAYBACK_STATS_DURATION_MS = 86_400_000L
internal const val MAX_BACKUP_PLAYBACK_STATS_PLAY_COUNT = 100_000
private val MIN_BACKUP_PLAYBACK_STATS_DATE: LocalDate = LocalDate.of(2000, 1, 1)
private val MAX_BACKUP_PLAYBACK_STATS_DATE: LocalDate = LocalDate.of(2100, 1, 1)

internal data class PlaybackStatsSanitizeResult(
    val items: List<BackupPlaybackStatsDto>,
    val report: BackupValidationReport,
)

/**
 * 再生統計のバックアップ行を検証・正規化する。
 * - 不正動画 ID / 不正日付 / 範囲外日付 / 空行（視聴時間 0 かつ再生回数 0）を除外する。
 * - 視聴時間は 0..86,400,000 ms、再生回数は 0..100,000 へクランプする。
 */
internal fun sanitizePlaybackStats(
    entries: List<BackupPlaybackStatsDto>,
): PlaybackStatsSanitizeResult {
    val sanitized = ArrayList<BackupPlaybackStatsDto>(entries.size)
    var excludedInvalidVideoId = 0
    var excludedInvalidDate = 0
    var excludedEmpty = 0
    var adjustedFields = 0

    for (entry in entries) {
        if (!isStoredNicoVideoId(entry.videoId)) {
            excludedInvalidVideoId++
            continue
        }
        val parsedDate = runCatching { LocalDate.parse(entry.watchDate) }.getOrNull()
        if (
            parsedDate == null ||
            parsedDate.isBefore(MIN_BACKUP_PLAYBACK_STATS_DATE) ||
            parsedDate.isAfter(MAX_BACKUP_PLAYBACK_STATS_DATE)
        ) {
            excludedInvalidDate++
            continue
        }
        val safeDurationMs = entry.watchDurationMs.coerceIn(0L, MAX_BACKUP_PLAYBACK_STATS_DURATION_MS)
        val safePlayCount = entry.playCount.coerceIn(0, MAX_BACKUP_PLAYBACK_STATS_PLAY_COUNT)
        if (safeDurationMs != entry.watchDurationMs) adjustedFields++
        if (safePlayCount != entry.playCount) adjustedFields++
        if (safeDurationMs == 0L && safePlayCount == 0) {
            excludedEmpty++
            continue
        }
        sanitized.add(
            entry.copy(
                watchDate = parsedDate.toString(),
                watchDurationMs = safeDurationMs,
                playCount = safePlayCount,
            )
        )
    }

    val excludedTotal = excludedInvalidVideoId + excludedInvalidDate + excludedEmpty
    val reasons = buildList {
        if (excludedInvalidVideoId > 0) add("不正な動画ID(再生統計):${excludedInvalidVideoId}件")
        if (excludedInvalidDate > 0) add("不正な日付(再生統計):${excludedInvalidDate}件")
        if (excludedEmpty > 0) add("空の再生統計行:${excludedEmpty}件")
        if (adjustedFields > 0) add("再生統計の範囲補正:${adjustedFields}件")
    }
    return PlaybackStatsSanitizeResult(
        items = sanitized,
        report = BackupValidationReport(
            excludedItemCount = excludedTotal,
            adjustedFieldCount = adjustedFields,
            exclusionReasons = reasons,
        ),
    )
}
