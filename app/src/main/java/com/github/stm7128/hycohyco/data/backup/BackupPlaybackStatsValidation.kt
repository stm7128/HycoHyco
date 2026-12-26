package com.github.stm7128.hycohyco.data.backup

import com.github.stm7128.hycohyco.domain.model.PLAYBACK_STATS_UNKNOWN_HOUR
import com.github.stm7128.hycohyco.domain.util.isStoredNicoVideoId
import java.time.LocalDate

// 1 日（24 時間）の視聴時間上限（watchHour == -1 用）
internal const val MAX_BACKUP_PLAYBACK_STATS_DURATION_MS = 86_400_000L
// 1 時間の視聴時間上限（watchHour in 0..23 用）
internal const val MAX_BACKUP_PLAYBACK_STATS_HOUR_DURATION_MS = 3_600_000L
internal const val MAX_BACKUP_PLAYBACK_STATS_PLAY_COUNT = 100_000
internal const val MAX_BACKUP_STATS_META_TITLE_LENGTH = 300
internal const val MAX_BACKUP_STATS_META_OWNER_LENGTH = 100
internal const val MAX_BACKUP_STATS_META_GENRE_LENGTH = 64
internal const val MAX_BACKUP_STATS_META_TAG_LENGTH = 64
internal const val MAX_BACKUP_STATS_META_TAGS = 20
private val MIN_BACKUP_PLAYBACK_STATS_DATE: LocalDate = LocalDate.of(2000, 1, 1)
private val MAX_BACKUP_PLAYBACK_STATS_DATE: LocalDate = LocalDate.of(2100, 1, 1)

internal data class PlaybackStatsSanitizeResult(
    val items: List<BackupPlaybackStatsDto>,
    val report: BackupValidationReport,
)

internal data class PlaybackStatsVideoMetaSanitizeResult(
    val items: List<BackupPlaybackStatsVideoMetaDto>,
    val report: BackupValidationReport,
)

/**
 * 再生統計のバックアップ行を検証・正規化する。
 * - 不正動画 ID / 不正日付 / 範囲外日付 / 範囲外時間帯 (`-1..23` 外) / 空行を除外する。
 * - 視聴時間は `watchHour >= 0` で 0..3,600,000 ms、`-1` で 0..86,400,000 ms、再生回数は 0..100,000 へクランプする。
 */
internal fun sanitizePlaybackStats(
    entries: List<BackupPlaybackStatsDto>,
): PlaybackStatsSanitizeResult {
    val sanitized = ArrayList<BackupPlaybackStatsDto>(entries.size)
    var excludedInvalidVideoId = 0
    var excludedInvalidDate = 0
    var excludedInvalidHour = 0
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
        if (entry.watchHour !in PLAYBACK_STATS_UNKNOWN_HOUR..23) {
            excludedInvalidHour++
            continue
        }
        val maxDurationMs = if (entry.watchHour >= 0) {
            MAX_BACKUP_PLAYBACK_STATS_HOUR_DURATION_MS
        } else {
            MAX_BACKUP_PLAYBACK_STATS_DURATION_MS
        }
        val safeDurationMs = entry.watchDurationMs.coerceIn(0L, maxDurationMs)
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

    val excludedTotal = excludedInvalidVideoId + excludedInvalidDate + excludedInvalidHour + excludedEmpty
    val reasons = buildList {
        if (excludedInvalidVideoId > 0) add("不正な動画ID(再生統計):${excludedInvalidVideoId}件")
        if (excludedInvalidDate > 0) add("不正な日付(再生統計):${excludedInvalidDate}件")
        if (excludedInvalidHour > 0) add("不正な時間帯(再生統計):${excludedInvalidHour}件")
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

/**
 * 視聴統計用の動画メタデータバックアップ行を検証・正規化する。
 */
internal fun sanitizePlaybackStatsVideoMeta(
    entries: List<BackupPlaybackStatsVideoMetaDto>,
): PlaybackStatsVideoMetaSanitizeResult {
    val sanitized = ArrayList<BackupPlaybackStatsVideoMetaDto>(entries.size)
    var excludedInvalidVideoId = 0
    var adjustedFields = 0

    for (entry in entries) {
        if (!isStoredNicoVideoId(entry.videoId)) {
            excludedInvalidVideoId++
            continue
        }
        val safeThumb = validatedThumbnailUrl(entry.thumbnailUrl)
        val safeTags = entry.tags.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { it.take(MAX_BACKUP_STATS_META_TAG_LENGTH) }
            .distinct()
            .take(MAX_BACKUP_STATS_META_TAGS)
            .toList()
        val safeContentType = if (entry.contentType.equals("short", ignoreCase = true)) "short" else "long"
        val safeEntry = entry.copy(
            title = entry.title.take(MAX_BACKUP_STATS_META_TITLE_LENGTH),
            thumbnailUrl = safeThumb,
            ownerId = entry.ownerId.coerceAtLeast(0L),
            ownerName = entry.ownerName.take(MAX_BACKUP_STATS_META_OWNER_LENGTH),
            genre = entry.genre.take(MAX_BACKUP_STATS_META_GENRE_LENGTH),
            tags = safeTags,
            contentType = safeContentType,
            durationSec = entry.durationSec.coerceAtLeast(0L),
            updatedAt = validatedTimestamp(entry.updatedAt),
        )
        if (safeEntry != entry) adjustedFields++
        sanitized.add(safeEntry)
    }

    val reasons = buildList {
        if (excludedInvalidVideoId > 0) add("不正な動画ID(再生統計メタ):${excludedInvalidVideoId}件")
        if (adjustedFields > 0) add("再生統計メタの補正:${adjustedFields}件")
    }
    return PlaybackStatsVideoMetaSanitizeResult(
        items = sanitized,
        report = BackupValidationReport(
            excludedItemCount = excludedInvalidVideoId,
            adjustedFieldCount = adjustedFields,
            exclusionReasons = reasons,
        ),
    )
}

internal fun mergeBackupValidationReports(
    first: BackupValidationReport,
    second: BackupValidationReport,
): BackupValidationReport = BackupValidationReport(
    excludedItemCount = first.excludedItemCount + second.excludedItemCount,
    adjustedFieldCount = first.adjustedFieldCount + second.adjustedFieldCount,
    exclusionReasons = first.exclusionReasons + second.exclusionReasons,
)
