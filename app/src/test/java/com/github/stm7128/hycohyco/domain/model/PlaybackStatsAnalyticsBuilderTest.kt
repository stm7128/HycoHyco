package com.github.stm7128.hycohyco.domain.model

import java.time.DayOfWeek
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [PlaybackStatsAnalyticsBuilder] の期間境界・全集計指標・整形処理の決定論的単体テスト。
 */
class PlaybackStatsAnalyticsBuilderTest {

    private val today = LocalDate.of(2026, 12, 26) // 土曜日

    @Test
    fun `期間解決は週月年全期間の境界と未来移動抑止を守る`() {
        val range = PlaybackStatsDateRange(LocalDate.of(2025, 11, 10), today)

        val thisWeek = PlaybackStatsAnalyticsBuilder.resolvePeriod(PlaybackStatsPeriodKind.WEEK, 2, today, range)
        assertEquals(0, thisWeek.offset)
        assertEquals(LocalDate.of(2026, 12, 21), thisWeek.startDate)
        assertEquals(LocalDate.of(2026, 12, 27), thisWeek.endDate)
        assertTrue(thisWeek.canMovePrevious)
        assertFalse(thisWeek.canMoveNext)

        val prevWeek = PlaybackStatsAnalyticsBuilder.resolvePeriod(PlaybackStatsPeriodKind.WEEK, -51, today, range)
        assertEquals(LocalDate.of(2025, 12, 29), prevWeek.startDate)
        assertEquals(LocalDate.of(2026, 1, 4), prevWeek.endDate)
        assertTrue(prevWeek.label.contains("2025/12/29") && prevWeek.label.contains("2026/1/4"))

        val thisMonth = PlaybackStatsAnalyticsBuilder.resolvePeriod(PlaybackStatsPeriodKind.MONTH, 0, today, range)
        assertEquals(LocalDate.of(2026, 12, 1), thisMonth.startDate)
        assertEquals(LocalDate.of(2026, 12, 31), thisMonth.endDate)
        assertEquals("2026年12月", thisMonth.label)
        assertEquals(LocalDate.of(2026, 11, 1) to LocalDate.of(2026, 11, 30), PlaybackStatsAnalyticsBuilder.resolvePreviousPeriod(thisMonth))

        val lastYear = PlaybackStatsAnalyticsBuilder.resolvePeriod(PlaybackStatsPeriodKind.YEAR, -1, today, range)
        assertEquals(LocalDate.of(2025, 1, 1), lastYear.startDate)
        assertEquals(LocalDate.of(2025, 12, 31), lastYear.endDate)
        assertFalse(lastYear.canMovePrevious)
        assertTrue(lastYear.canMoveNext)

        val allPeriod = PlaybackStatsAnalyticsBuilder.resolvePeriod(PlaybackStatsPeriodKind.ALL, -3, today, range)
        assertEquals(0, allPeriod.offset)
        assertEquals(range.minDate, allPeriod.startDate)
        assertEquals(range.maxDate, allPeriod.endDate)
        assertFalse(allPeriod.canMovePrevious)
        assertFalse(allPeriod.canMoveNext)
        assertNull(PlaybackStatsAnalyticsBuilder.resolvePreviousPeriod(allPeriod))

        val emptyMonth = PlaybackStatsAnalyticsBuilder.resolvePeriod(PlaybackStatsPeriodKind.MONTH, 0, today, null)
        assertFalse(emptyMonth.canMovePrevious)
        assertFalse(emptyMonth.canMoveNext)
    }

    @Test
    fun `空データではストーリー非表示かつゼロ値が返る`() {
        val period = PlaybackStatsAnalyticsBuilder.resolvePeriod(PlaybackStatsPeriodKind.MONTH, 0, today, null)
        val data = PlaybackStatsAnalyticsBuilder.buildDashboardData(
            period, emptyList(), emptyList(), 0L, emptyMap(), emptyMap(), PlaybackStatsRankingSort.DURATION,
        )
        assertEquals(0L, data.summary.totalWatchDurationMs)
        assertNull(data.summary.previousDurationChangePercent)
        assertEquals(0, data.summary.longestStreakDays)
        assertNull(data.summary.bestDay)
        assertFalse(data.canShowStory)
        assertFalse(data.rhythm.hasHourlyData)
        assertNull(data.rhythm.chronotype)
        assertEquals(31, data.activityBuckets.size)
        assertTrue(data.videoRanking.isEmpty())
        assertTrue(data.topOwners.isEmpty())
        assertTrue(data.funFacts.isEmpty())
    }

    @Test
    fun `前期比とストリークとベストデーと不明時間帯混在を正しく集計する`() {
        val period = PlaybackStatsAnalyticsBuilder.resolvePeriod(
            PlaybackStatsPeriodKind.WEEK, 0, today, PlaybackStatsDateRange(LocalDate.of(2026, 12, 1), today),
        )
        val totals = listOf(
            PlaybackStatsTotal("sm1", 120_000L, 2),
            PlaybackStatsTotal("sm2", 180_000L, 1),
            PlaybackStatsTotal("ss1", 60_000L, 3),
        )
        val summaries = listOf(
            PlaybackStatsDailyHourSummary(LocalDate.of(2026, 12, 21), PLAYBACK_STATS_UNKNOWN_HOUR, 100_000L, 1, 1),
            PlaybackStatsDailyHourSummary(LocalDate.of(2026, 12, 22), 8, 60_000L, 1, 1),
            PlaybackStatsDailyHourSummary(LocalDate.of(2026, 12, 23), 10, 140_000L, 2, 1),
            PlaybackStatsDailyHourSummary(LocalDate.of(2026, 12, 25), 2, 60_000L, 2, 1),
        )
        val data = PlaybackStatsAnalyticsBuilder.buildDashboardData(
            period, totals, summaries, 180_000L, emptyMap(),
            mapOf("sm1" to LocalDate.of(2026, 12, 21)), PlaybackStatsRankingSort.DURATION,
        )

        assertEquals(360_000L, data.summary.totalWatchDurationMs)
        assertEquals(100.0, data.summary.previousDurationChangePercent!!, 0.001)
        assertEquals(6, data.summary.totalPlayCount)
        assertEquals(3, data.summary.uniqueVideoCount)
        assertTrue(data.canShowStory)
        assertEquals(4, data.summary.activeDays)
        assertEquals(3, data.summary.longestStreakDays)
        assertEquals(PlaybackStatsBestDay(LocalDate.of(2026, 12, 23), 140_000L), data.summary.bestDay)
        assertEquals(4, data.calendarDays[LocalDate.of(2026, 12, 23)]?.intensityLevel)
        assertEquals(2, data.calendarDays[LocalDate.of(2026, 12, 22)]?.intensityLevel)

        assertTrue(data.rhythm.hasHourlyData)
        assertEquals(260_000L, data.rhythm.hourlyDurationsMs.sum())
        assertEquals(PlaybackStatsChronotype.MORNING, data.rhythm.chronotype)
        assertEquals(60_000.0 / 260_000.0, data.rhythm.lateNightRatio, 0.001)
        assertEquals(140_000L, data.rhythm.weekdayBlockMatrixMs[2][3])
        assertEquals(60_000L, data.rhythm.weekdayBlockMatrixMs[4][0])
        assertEquals(100_000L, data.rhythm.weekdayTotals.first { it.dayOfWeek == DayOfWeek.MONDAY }.watchDurationMs)
        assertEquals(DayOfWeek.WEDNESDAY, data.rhythm.mostActiveWeekday)
    }

    @Test
    fun `watch_hour不明のみではhasHourlyDataがfalseになり深夜型も正しく判定する`() {
        val period = PlaybackStatsAnalyticsBuilder.resolvePeriod(PlaybackStatsPeriodKind.MONTH, 0, today, null)
        val unknownOnly = PlaybackStatsAnalyticsBuilder.buildDashboardData(
            period, listOf(PlaybackStatsTotal("sm1", 100_000L, 1)),
            listOf(PlaybackStatsDailyHourSummary(today, PLAYBACK_STATS_UNKNOWN_HOUR, 100_000L, 1, 1)),
            0L, emptyMap(), emptyMap(), PlaybackStatsRankingSort.DURATION,
        )
        assertFalse(unknownOnly.rhythm.hasHourlyData)
        assertNull(unknownOnly.rhythm.chronotype)
        assertEquals(0.0, unknownOnly.rhythm.lateNightRatio, 0.0)
        assertNull(unknownOnly.summary.previousDurationChangePercent)

        val lateNight = PlaybackStatsAnalyticsBuilder.buildDashboardData(
            period, listOf(PlaybackStatsTotal("sm1", 200_000L, 1)),
            listOf(
                PlaybackStatsDailyHourSummary(today, 1, 150_000L, 1, 1),
                PlaybackStatsDailyHourSummary(today, 20, 50_000L, 1, 1),
            ),
            0L, emptyMap(), emptyMap(), PlaybackStatsRankingSort.DURATION,
        )
        assertEquals(PlaybackStatsChronotype.LATE_NIGHT, lateNight.rhythm.chronotype)
        assertEquals(0.75, lateNight.rhythm.lateNightRatio, 0.001)
    }

    @Test
    fun `ショート比率とジャンル上位5その他と未分類過半数フラグを集計する`() {
        val period = PlaybackStatsAnalyticsBuilder.resolvePeriod(
            PlaybackStatsPeriodKind.ALL, 0, today, PlaybackStatsDateRange(today.minusMonths(2), today),
        )
        val totals = listOf(
            PlaybackStatsTotal("sm1", 100_000L, 1), PlaybackStatsTotal("sm2", 90_000L, 1),
            PlaybackStatsTotal("sm3", 80_000L, 1), PlaybackStatsTotal("sm4", 70_000L, 1),
            PlaybackStatsTotal("sm5", 60_000L, 1), PlaybackStatsTotal("sm6", 50_000L, 1),
            PlaybackStatsTotal("ss1", 30_000L, 2), PlaybackStatsTotal("sm7", 20_000L, 1),
        )
        val metas = mapOf(
            "sm1" to PlaybackStatsVideoMeta("sm1", genre = "ゲーム"),
            "sm2" to PlaybackStatsVideoMeta("sm2", genre = "音楽・サウンド"),
            "sm3" to PlaybackStatsVideoMeta("sm3", genre = "アニメ"),
            "sm4" to PlaybackStatsVideoMeta("sm4", genre = "エンターテイメント"),
            "sm5" to PlaybackStatsVideoMeta("sm5", genre = "解説・講座"),
            "sm6" to PlaybackStatsVideoMeta("sm6", genre = "ラジオ"),
            "ss1" to PlaybackStatsVideoMeta("ss1", genre = "技術・工作"),
            "sm7" to PlaybackStatsVideoMeta("sm7", genre = "", contentType = "short"),
        )
        val data = PlaybackStatsAnalyticsBuilder.buildDashboardData(
            period, totals, emptyList(), 0L, metas, emptyMap(), PlaybackStatsRankingSort.DURATION,
        )
        assertEquals(2, data.contentMix.shortVideoCount)
        assertEquals(50_000L, data.contentMix.shortDurationMs)
        assertEquals(0.1, data.contentMix.shortRatio, 0.001)
        assertEquals(6, data.genres.slices.size)
        assertTrue(data.genres.slices.last().isOther)
        assertEquals(100_000L, data.genres.slices.last().watchDurationMs)
        assertFalse(data.genres.isMostlyUnclassified)
        assertEquals(3, data.activityBuckets.size)

        val mostlyUnknown = PlaybackStatsAnalyticsBuilder.buildDashboardData(
            period, listOf(PlaybackStatsTotal("sm1", 60L, 1), PlaybackStatsTotal("sm2", 40L, 1)),
            emptyList(), 0L, mapOf("sm2" to PlaybackStatsVideoMeta("sm2", genre = "ゲーム")),
            emptyMap(), PlaybackStatsRankingSort.DURATION,
        )
        assertTrue(mostlyUnknown.genres.isMostlyUnclassified)
        assertEquals(0.6, mostlyUnknown.genres.unclassifiedRatio, 0.001)
    }

    @Test
    fun `タグ正規化とジャンル重複除外と動画投稿者ランキングと小ネタと時間整形を検証する`() {
        val period = PlaybackStatsAnalyticsBuilder.resolvePeriod(PlaybackStatsPeriodKind.MONTH, 0, today, null)
        val totals = listOf(PlaybackStatsTotal("sm1", 8_000_000L, 2), PlaybackStatsTotal("sm2", 4_000_000L, 5))
        val metas = mapOf(
            "sm1" to PlaybackStatsVideoMeta("sm1", title = "動画1", ownerId = 10L, ownerName = "投稿者A", genre = "ゲーム", tags = listOf("ゲーム", "Ｖｏｃａｌｏｉｄ", "実況")),
            "sm2" to PlaybackStatsVideoMeta("sm2", title = "動画2", ownerId = 10L, ownerName = "投稿者A", genre = "音楽", tags = listOf("Vocaloid", "vocaloid")),
        )
        val summaries = listOf(
            PlaybackStatsDailyHourSummary(LocalDate.of(2026, 12, 1), 1, 8_000_000L, 2, 1),
            PlaybackStatsDailyHourSummary(LocalDate.of(2026, 12, 2), 20, 4_000_000L, 5, 1),
        )
        val byDuration = PlaybackStatsAnalyticsBuilder.buildDashboardData(
            period, totals, summaries, 0L, metas,
            mapOf("sm1" to LocalDate.of(2026, 12, 1), "sm2" to LocalDate.of(2026, 12, 2)),
            PlaybackStatsRankingSort.DURATION,
        )
        assertEquals(2, byDuration.topTags.size)
        assertEquals("vocaloid", byDuration.topTags.first().normalizedKey)
        assertEquals(12_000_000L, byDuration.topTags.first().watchDurationMs)
        assertEquals(2, byDuration.topTags.first().videoCount)
        assertEquals("sm1", byDuration.videoRanking.first().videoId)

        val byPlays = PlaybackStatsAnalyticsBuilder.buildDashboardData(
            period, totals, summaries, 0L, metas, emptyMap(), PlaybackStatsRankingSort.PLAY_COUNT,
        )
        assertEquals("sm2", byPlays.videoRanking.first().videoId)

        val owners = PlaybackStatsAnalyticsBuilder.buildDashboardData(
            period, totals + PlaybackStatsTotal("sm3", 99_999_999L, 9), emptyList(), 0L,
            metas + ("sm3" to PlaybackStatsVideoMeta("sm3", ownerId = 0L, ownerName = "ID:")),
            emptyMap(), PlaybackStatsRankingSort.DURATION,
        ).topOwners
        assertEquals(1, owners.size)
        assertEquals(10L, owners.first().ownerId)
        assertEquals(2, owners.first().videoCount)

        assertEquals(3, byDuration.funFacts.size)
        assertNotNull(byDuration.funFacts.firstOrNull { it.id == "daily_average" })
        assertEquals("42時間18分", PlaybackStatsAnalyticsBuilder.formatWatchDuration((42L * 3600L + 18L * 60L) * 1000L))
        assertEquals("18分30秒", PlaybackStatsAnalyticsBuilder.formatWatchDuration((18L * 60L + 30L) * 1000L))
        assertEquals("45秒", PlaybackStatsAnalyticsBuilder.formatWatchDuration(45_000L))
        assertEquals("0秒", PlaybackStatsAnalyticsBuilder.formatWatchDuration(500L))
    }

    @Test
    fun `入口サマリーは今月合計と直近14日配列を返す`() {
        val entry = PlaybackStatsAnalyticsBuilder.buildEntrySummary(
            today = today,
            monthTotals = listOf(PlaybackStatsTotal("sm1", 60_000L, 1), PlaybackStatsTotal("sm2", 30_000L, 2)),
            recentDailyHourSummaries = listOf(
                PlaybackStatsDailyHourSummary(today.minusDays(13), 10, 5_000L, 1, 1),
                PlaybackStatsDailyHourSummary(today, PLAYBACK_STATS_UNKNOWN_HOUR, 15_000L, 1, 1),
            ),
            hasAnyRecord = true,
        )
        assertEquals(90_000L, entry.monthWatchDurationMs)
        assertEquals(2, entry.monthVideoCount)
        assertEquals(14, entry.recent14DaysDurationMs.size)
        assertEquals(5_000L, entry.recent14DaysDurationMs.first())
        assertEquals(15_000L, entry.recent14DaysDurationMs.last())
        assertTrue(entry.hasAnyRecord)
    }
}
