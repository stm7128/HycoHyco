package com.github.stm7128.hycohyco.domain.model

import java.time.LocalDate

/**
 * 視聴統計の生データからダッシュボード表示用指標・入口サマリー・期間範囲を算出する純粋ビルダー。
 */
object PlaybackStatsAnalyticsBuilder {
    const val STORY_MIN_VIDEO_COUNT = 3
    const val ENTRY_RECENT_DAYS = 14
    const val MAX_METADATA_ENRICH_COUNT = 300

    /**
     * 期間種別・オフセット・基準日から集計期間と前後移動可否を解決する。
     * 週は月曜始まり〜日曜終わりで、未来期間へのオフセットは 0 に抑止する。
     */
    fun resolvePeriod(
        kind: PlaybackStatsPeriodKind,
        requestedOffset: Int,
        today: LocalDate,
        dateRange: PlaybackStatsDateRange?,
    ): PlaybackStatsPeriodSelection = resolvePlaybackStatsPeriod(kind, requestedOffset, today, dateRange)

    /** 前期比較用の期間範囲を返す。全期間は比較対象なし (`null`)。 */
    fun resolvePreviousPeriod(selection: PlaybackStatsPeriodSelection): Pair<LocalDate, LocalDate>? =
        resolvePreviousPlaybackStatsPeriod(selection)

    /** ダッシュボード全セクションの集計結果を構築する。 */
    fun buildDashboardData(
        period: PlaybackStatsPeriodSelection,
        totals: List<PlaybackStatsTotal>,
        dailyHourSummaries: List<PlaybackStatsDailyHourSummary>,
        previousTotalDurationMs: Long,
        videoMetas: Map<String, PlaybackStatsVideoMeta>,
        firstWatchedDates: Map<String, LocalDate>,
        rankingSort: PlaybackStatsRankingSort,
    ): PlaybackStatsDashboardData {
        val activeTotals = totals.filter { it.watchDurationMs > 0L || it.playCount > 0 }
        val totalDurationMs = activeTotals.sumOf { it.watchDurationMs.coerceAtLeast(0L) }
        val totalPlayCount = activeTotals.sumOf { it.playCount.coerceAtLeast(0) }
        val uniqueVideoCount = activeTotals.size

        val dailyTotals = aggregateByDate(dailyHourSummaries)
        val activeDates = dailyTotals.entries
            .filter { it.value.first > 0L || it.value.second > 0 }
            .map { it.key }
            .sorted()
        val bestDay = dailyTotals.entries
            .filter { it.value.first > 0L }
            .sortedWith(
                compareByDescending<Map.Entry<LocalDate, Pair<Long, Int>>> { it.value.first }
                    .thenBy { it.key }
            )
            .firstOrNull()
            ?.let { PlaybackStatsBestDay(date = it.key, watchDurationMs = it.value.first) }

        val previousChangePercent = if (
            period.kind == PlaybackStatsPeriodKind.ALL || previousTotalDurationMs <= 0L
        ) {
            null
        } else {
            ((totalDurationMs - previousTotalDurationMs).toDouble() / previousTotalDurationMs.toDouble()) * 100.0
        }

        val summary = PlaybackStatsSummary(
            totalWatchDurationMs = totalDurationMs,
            previousDurationChangePercent = previousChangePercent,
            totalPlayCount = totalPlayCount,
            uniqueVideoCount = uniqueVideoCount,
            activeDays = activeDates.size,
            longestStreakDays = calculateLongestStreak(activeDates),
            bestDay = bestDay,
        )
        val rhythm = buildPlaybackStatsRhythm(dailyHourSummaries)
        val videoRanking = buildPlaybackStatsVideoRanking(activeTotals, videoMetas, rankingSort)
        val activeVideoIds = activeTotals.mapTo(HashSet()) { it.videoId }

        return PlaybackStatsDashboardData(
            period = period,
            rankingSort = rankingSort,
            summary = summary,
            canShowStory = uniqueVideoCount >= STORY_MIN_VIDEO_COUNT,
            activityBuckets = buildPlaybackStatsActivityBuckets(period, dailyTotals),
            calendarDays = buildPlaybackStatsCalendarDays(dailyTotals),
            rhythm = rhythm,
            contentMix = buildPlaybackStatsContentMix(activeTotals, videoMetas),
            genres = buildPlaybackStatsGenres(activeTotals, videoMetas),
            topTags = buildPlaybackStatsTopTags(activeTotals, videoMetas, totalDurationMs),
            videoRanking = videoRanking,
            topOwners = buildPlaybackStatsTopOwners(activeTotals, videoMetas),
            funFacts = buildPlaybackStatsFunFacts(
                summary = summary,
                rhythm = rhythm,
                videoRanking = videoRanking,
                period = period,
                activeVideoIds = activeVideoIds,
                firstWatchedDates = firstWatchedDates,
            ),
        )
    }

    /** 設定画面先頭の入口カード用軽量サマリーを生成する。 */
    fun buildEntrySummary(
        today: LocalDate,
        monthTotals: List<PlaybackStatsTotal>,
        recentDailyHourSummaries: List<PlaybackStatsDailyHourSummary>,
        hasAnyRecord: Boolean,
    ): PlaybackStatsEntrySummary {
        val activeMonthTotals = monthTotals.filter { it.watchDurationMs > 0L || it.playCount > 0 }
        val dailyTotals = aggregateByDate(recentDailyHourSummaries)
        val recentStart = today.minusDays((ENTRY_RECENT_DAYS - 1).toLong())
        val recent14 = (0 until ENTRY_RECENT_DAYS).map { offset ->
            dailyTotals[recentStart.plusDays(offset.toLong())]?.first ?: 0L
        }
        return PlaybackStatsEntrySummary(
            monthWatchDurationMs = activeMonthTotals.sumOf { it.watchDurationMs.coerceAtLeast(0L) },
            monthVideoCount = activeMonthTotals.size,
            recent14DaysDurationMs = recent14,
            hasAnyRecord = hasAnyRecord,
        )
    }

    /** 視聴時間（ms）を日本語表記へ整形する（例: `42時間18分` / `18分30秒` / `45秒`）。 */
    fun formatWatchDuration(durationMs: Long): String {
        val totalSeconds = durationMs.coerceAtLeast(0L) / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return when {
            hours > 0L && minutes > 0L -> "${hours}時間${minutes}分"
            hours > 0L -> "${hours}時間"
            minutes > 0L && seconds > 0L -> "${minutes}分${seconds}秒"
            minutes > 0L -> "${minutes}分"
            else -> "${seconds}秒"
        }
    }

    private fun aggregateByDate(
        dailyHourSummaries: List<PlaybackStatsDailyHourSummary>,
    ): Map<LocalDate, Pair<Long, Int>> {
        val map = LinkedHashMap<LocalDate, Pair<Long, Int>>()
        dailyHourSummaries.forEach { row ->
            val duration = row.watchDurationMs.coerceAtLeast(0L)
            val plays = row.playCount.coerceAtLeast(0)
            val current = map[row.date]
            map[row.date] = if (current == null) {
                duration to plays
            } else {
                (current.first + duration) to (current.second + plays)
            }
        }
        return map
    }

    private fun calculateLongestStreak(sortedActiveDates: List<LocalDate>): Int {
        if (sortedActiveDates.isEmpty()) return 0
        var longest = 1
        var current = 1
        for (i in 1 until sortedActiveDates.size) {
            if (sortedActiveDates[i - 1].plusDays(1) == sortedActiveDates[i]) {
                current++
                if (current > longest) longest = current
            } else {
                current = 1
            }
        }
        return longest
    }
}
