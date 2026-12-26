package com.github.stm7128.hycohyco.domain.model

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters

private val WEEKDAY_SHORT_LABELS = listOf("月", "火", "水", "木", "金", "土", "日")

/**
 * 期間種別・オフセット・基準日から集計期間と前後移動可否を解決する。
 * 週は月曜始まり〜日曜終わりで、未来期間へのオフセットは 0 に抑止する。
 */
internal fun resolvePlaybackStatsPeriod(
    kind: PlaybackStatsPeriodKind,
    requestedOffset: Int,
    today: LocalDate,
    dateRange: PlaybackStatsDateRange?,
): PlaybackStatsPeriodSelection {
    val offset = if (kind == PlaybackStatsPeriodKind.ALL) 0 else requestedOffset.coerceAtMost(0)
    val (startDate, endDate, label) = when (kind) {
        PlaybackStatsPeriodKind.WEEK -> {
            val weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                .plusWeeks(offset.toLong())
            val weekEnd = weekStart.plusDays(6)
            Triple(weekStart, weekEnd, formatWeekLabel(weekStart, weekEnd))
        }
        PlaybackStatsPeriodKind.MONTH -> {
            val ym = YearMonth.from(today).plusMonths(offset.toLong())
            Triple(ym.atDay(1), ym.atEndOfMonth(), "${ym.year}年${ym.monthValue}月")
        }
        PlaybackStatsPeriodKind.YEAR -> {
            val year = today.year + offset
            Triple(LocalDate.of(year, 1, 1), LocalDate.of(year, 12, 31), "${year}年")
        }
        PlaybackStatsPeriodKind.ALL -> {
            val start = dateRange?.minDate ?: today
            val end = dateRange?.maxDate ?: today
            Triple(start, end, "全期間")
        }
    }
    val canMovePrevious = kind != PlaybackStatsPeriodKind.ALL &&
        dateRange != null &&
        startDate.isAfter(dateRange.minDate)
    val canMoveNext = kind != PlaybackStatsPeriodKind.ALL && offset < 0
    return PlaybackStatsPeriodSelection(
        kind = kind,
        offset = offset,
        startDate = startDate,
        endDate = endDate,
        label = label,
        canMovePrevious = canMovePrevious,
        canMoveNext = canMoveNext,
    )
}

/** 前期比較用の期間範囲を返す。全期間は比較対象なし (`null`)。 */
internal fun resolvePreviousPlaybackStatsPeriod(
    selection: PlaybackStatsPeriodSelection,
): Pair<LocalDate, LocalDate>? = when (selection.kind) {
    PlaybackStatsPeriodKind.WEEK -> selection.startDate.minusWeeks(1) to selection.endDate.minusWeeks(1)
    PlaybackStatsPeriodKind.MONTH -> {
        val prevYm = YearMonth.from(selection.startDate).minusMonths(1)
        prevYm.atDay(1) to prevYm.atEndOfMonth()
    }
    PlaybackStatsPeriodKind.YEAR -> {
        val prevYear = selection.startDate.year - 1
        LocalDate.of(prevYear, 1, 1) to LocalDate.of(prevYear, 12, 31)
    }
    PlaybackStatsPeriodKind.ALL -> null
}

/** 期間種別に応じたアクティビティ棒グラフ用バケットを生成する。 */
internal fun buildPlaybackStatsActivityBuckets(
    period: PlaybackStatsPeriodSelection,
    dailyTotals: Map<LocalDate, Pair<Long, Int>>,
): List<PlaybackStatsActivityBucket> = when (period.kind) {
    PlaybackStatsPeriodKind.WEEK -> (0L..6L).map { offset ->
        val date = period.startDate.plusDays(offset)
        val (ms, plays) = dailyTotals[date] ?: (0L to 0)
        PlaybackStatsActivityBucket(
            label = WEEKDAY_SHORT_LABELS[date.dayOfWeek.value - 1],
            startDate = date,
            endDate = date,
            watchDurationMs = ms,
            playCount = plays,
        )
    }
    PlaybackStatsPeriodKind.MONTH -> {
        val ym = YearMonth.from(period.startDate)
        (1..ym.lengthOfMonth()).map { day ->
            val date = ym.atDay(day)
            val (ms, plays) = dailyTotals[date] ?: (0L to 0)
            PlaybackStatsActivityBucket(
                label = day.toString(),
                startDate = date,
                endDate = date,
                watchDurationMs = ms,
                playCount = plays,
            )
        }
    }
    PlaybackStatsPeriodKind.YEAR -> (1..12).map { month ->
        sumMonthBucket(YearMonth.of(period.startDate.year, month), "${month}月", dailyTotals)
    }
    PlaybackStatsPeriodKind.ALL -> {
        val buckets = mutableListOf<PlaybackStatsActivityBucket>()
        var ym = YearMonth.from(period.startDate)
        val endYm = YearMonth.from(period.endDate)
        while (!ym.isAfter(endYm)) {
            buckets.add(sumMonthBucket(ym, "${ym.year}/${ym.monthValue}", dailyTotals))
            ym = ym.plusMonths(1)
        }
        buckets
    }
}

/** カレンダーヒートマップ用の日別 5 段階強度（0..4）マップを生成する。 */
internal fun buildPlaybackStatsCalendarDays(
    dailyTotals: Map<LocalDate, Pair<Long, Int>>,
): Map<LocalDate, PlaybackStatsCalendarDay> {
    val maxDuration = dailyTotals.values.maxOfOrNull { it.first } ?: 0L
    return dailyTotals.mapValues { (date, pair) ->
        val level = if (pair.first <= 0L || maxDuration <= 0L) {
            0
        } else {
            val ratio = pair.first.toDouble() / maxDuration.toDouble()
            when {
                ratio <= 0.25 -> 1
                ratio <= 0.50 -> 2
                ratio <= 0.75 -> 3
                else -> 4
            }
        }
        PlaybackStatsCalendarDay(
            date = date,
            watchDurationMs = pair.first,
            playCount = pair.second,
            intensityLevel = level,
        )
    }
}

private fun sumMonthBucket(
    ym: YearMonth,
    label: String,
    dailyTotals: Map<LocalDate, Pair<Long, Int>>,
): PlaybackStatsActivityBucket {
    val start = ym.atDay(1)
    val end = ym.atEndOfMonth()
    var ms = 0L
    var plays = 0
    dailyTotals.forEach { (date, pair) ->
        if (!date.isBefore(start) && !date.isAfter(end)) {
            ms += pair.first
            plays += pair.second
        }
    }
    return PlaybackStatsActivityBucket(
        label = label,
        startDate = start,
        endDate = end,
        watchDurationMs = ms,
        playCount = plays,
    )
}

private fun formatWeekLabel(start: LocalDate, end: LocalDate): String = when {
    start.year != end.year ->
        "${start.year}/${start.monthValue}/${start.dayOfMonth}〜${end.year}/${end.monthValue}/${end.dayOfMonth}"
    else ->
        "${start.year}/${start.monthValue}/${start.dayOfMonth}〜${end.monthValue}/${end.dayOfMonth}"
}
