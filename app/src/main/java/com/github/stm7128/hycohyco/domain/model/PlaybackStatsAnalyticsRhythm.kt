package com.github.stm7128.hycohyco.domain.model

import java.time.DayOfWeek
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

private const val STATS_HOURS_PER_DAY = 24
private const val STATS_BLOCK_HOURS = 3
private const val STATS_BLOCKS_PER_DAY = STATS_HOURS_PER_DAY / STATS_BLOCK_HOURS
private const val STATS_DAYS_PER_WEEK = 7
private const val STATS_MAX_FUN_FACTS = 3
private const val STATS_MOVIE_DURATION_MS = 2L * 60L * 60L * 1000L
private const val STATS_LATE_NIGHT_FUN_FACT_RATIO = 0.3
private const val STATS_MIN_REPEAT_FOR_FUN_FACT = 3

/** 動画がニコニコショートかどうかをメタデータと動画 ID から判定する。 */
internal fun isShortStatsVideo(videoId: String, meta: PlaybackStatsVideoMeta?): Boolean =
    meta?.contentType.equals("short", ignoreCase = true) || videoId.startsWith("ss", ignoreCase = true)

/** 時間帯・曜日×3時間ブロック・曜日別合計・タイプを集計する。 */
internal fun buildPlaybackStatsRhythm(
    dailyHourSummaries: List<PlaybackStatsDailyHourSummary>,
): PlaybackStatsRhythm {
    val hourlyDurations = LongArray(STATS_HOURS_PER_DAY)
    val weekdayMatrix = Array(STATS_DAYS_PER_WEEK) { LongArray(STATS_BLOCKS_PER_DAY) }
    val weekdayDurations = LongArray(STATS_DAYS_PER_WEEK)
    val weekdayPlays = IntArray(STATS_DAYS_PER_WEEK)
    var hasHourlyData = false

    dailyHourSummaries.forEach { row ->
        val duration = row.watchDurationMs.coerceAtLeast(0L)
        val plays = row.playCount.coerceAtLeast(0)
        if (duration == 0L && plays == 0) return@forEach

        val weekdayIndex = row.date.dayOfWeek.value - 1
        weekdayDurations[weekdayIndex] += duration
        weekdayPlays[weekdayIndex] += plays

        if (row.hour in 0 until STATS_HOURS_PER_DAY) {
            hasHourlyData = true
            hourlyDurations[row.hour] += duration
            weekdayMatrix[weekdayIndex][row.hour / STATS_BLOCK_HOURS] += duration
        }
    }

    val weekdayTotals = DayOfWeek.entries.mapIndexed { index, dow ->
        PlaybackStatsWeekdayDuration(
            dayOfWeek = dow,
            watchDurationMs = weekdayDurations[index],
            playCount = weekdayPlays[index],
        )
    }
    val mostActiveWeekday = weekdayTotals
        .filter { it.watchDurationMs > 0L }
        .maxByOrNull { it.watchDurationMs }
        ?.dayOfWeek

    val hourlyTotalMs = hourlyDurations.sum()
    val chronotype = if (hasHourlyData && hourlyTotalMs > 0L) {
        PlaybackStatsChronotype.entries.maxByOrNull { type ->
            type.hours.sumOf { hourlyDurations[it] }
        }
    } else {
        null
    }
    val lateNightMs = PlaybackStatsChronotype.LATE_NIGHT.hours.sumOf { hourlyDurations[it] }
    val lateNightRatio = if (hasHourlyData && hourlyTotalMs > 0L) {
        lateNightMs.toDouble() / hourlyTotalMs.toDouble()
    } else {
        0.0
    }

    return PlaybackStatsRhythm(
        hasHourlyData = hasHourlyData,
        hourlyDurationsMs = hourlyDurations.toList(),
        weekdayBlockMatrixMs = weekdayMatrix.map { it.toList() },
        weekdayTotals = weekdayTotals,
        mostActiveWeekday = mostActiveWeekday,
        chronotype = chronotype,
        lateNightRatio = lateNightRatio,
    )
}

/** 通常動画とニコニコショートの視聴時間・本数・割合を集計する。 */
internal fun buildPlaybackStatsContentMix(
    totals: List<PlaybackStatsTotal>,
    videoMetas: Map<String, PlaybackStatsVideoMeta>,
): PlaybackStatsContentMix {
    var longMs = 0L
    var longCount = 0
    var shortMs = 0L
    var shortCount = 0

    totals.forEach { total ->
        val duration = total.watchDurationMs.coerceAtLeast(0L)
        if (isShortStatsVideo(total.videoId, videoMetas[total.videoId])) {
            shortMs += duration
            shortCount++
        } else {
            longMs += duration
            longCount++
        }
    }
    val totalMs = longMs + shortMs
    return PlaybackStatsContentMix(
        longDurationMs = longMs,
        longVideoCount = longCount,
        longRatio = ratioOrZero(longMs, totalMs),
        shortDurationMs = shortMs,
        shortVideoCount = shortCount,
        shortRatio = ratioOrZero(shortMs, totalMs),
    )
}

/** 条件を満たす小ネタを最大 3 件生成する。 */
internal fun buildPlaybackStatsFunFacts(
    summary: PlaybackStatsSummary,
    rhythm: PlaybackStatsRhythm,
    videoRanking: List<PlaybackStatsVideoRankItem>,
    period: PlaybackStatsPeriodSelection,
    activeVideoIds: Set<String>,
    firstWatchedDates: Map<String, LocalDate>,
): List<PlaybackStatsFunFact> {
    val facts = mutableListOf<PlaybackStatsFunFact>()
    if (summary.activeDays >= 2 && summary.totalWatchDurationMs > 0L) {
        val avgMs = summary.totalWatchDurationMs / summary.activeDays
        facts.add(
            PlaybackStatsFunFact(
                id = "daily_average",
                text = "視聴した日は1日平均${PlaybackStatsAnalyticsBuilder.formatWatchDuration(avgMs)}視聴しています",
            )
        )
    }
    if (summary.totalWatchDurationMs >= STATS_MOVIE_DURATION_MS) {
        val movies = summary.totalWatchDurationMs.toDouble() / STATS_MOVIE_DURATION_MS.toDouble()
        facts.add(
            PlaybackStatsFunFact(
                id = "movie_equivalent",
                text = "2時間の映画に換算すると約${String.format(Locale.ROOT, "%.1f", movies)}本分です",
            )
        )
    }
    val topRepeated = videoRanking.maxByOrNull { it.playCount }
    if (topRepeated != null && topRepeated.playCount >= STATS_MIN_REPEAT_FOR_FUN_FACT) {
        facts.add(
            PlaybackStatsFunFact(
                id = "top_repeat",
                text = "最も再生した動画は${topRepeated.playCount}回リピートされました",
            )
        )
    }
    val firstWatchedCount = activeVideoIds.count { videoId ->
        val firstDate = firstWatchedDates[videoId] ?: return@count false
        !firstDate.isBefore(period.startDate) && !firstDate.isAfter(period.endDate)
    }
    if (firstWatchedCount > 0) {
        facts.add(
            PlaybackStatsFunFact(
                id = "first_watched",
                text = "この期間に新しく${firstWatchedCount}本の動画に出会いました",
            )
        )
    }
    if (rhythm.hasHourlyData && rhythm.lateNightRatio >= STATS_LATE_NIGHT_FUN_FACT_RATIO) {
        val percent = (rhythm.lateNightRatio * 100.0).roundToInt()
        facts.add(
            PlaybackStatsFunFact(
                id = "late_night_ratio",
                text = "深夜（0〜4時）の視聴が全体の${percent}%を占めています",
            )
        )
    }
    return facts.take(STATS_MAX_FUN_FACTS)
}

internal fun ratioOrZero(part: Long, total: Long): Double =
    if (total <= 0L) 0.0 else part.toDouble() / total.toDouble()
