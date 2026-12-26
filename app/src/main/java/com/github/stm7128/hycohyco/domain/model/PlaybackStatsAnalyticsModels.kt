package com.github.stm7128.hycohyco.domain.model

import java.time.DayOfWeek
import java.time.LocalDate

/** 視聴統計ダッシュボードの集計期間種別。 */
enum class PlaybackStatsPeriodKind {
    WEEK,
    MONTH,
    YEAR,
    ALL,
}

/** 個人動画ランキングの並び順。 */
enum class PlaybackStatsRankingSort {
    DURATION,
    PLAY_COUNT,
}

/** 時間帯別の視聴傾向タイプ。 */
enum class PlaybackStatsChronotype(val hours: IntRange) {
    /** 朝型（5〜10 時）。 */
    MORNING(5..10),

    /** 昼型（11〜16 時）。 */
    DAYTIME(11..16),

    /** 夜型（17〜23 時）。 */
    EVENING(17..23),

    /** 深夜型（0〜4 時）。 */
    LATE_NIGHT(0..4),
}

/** 解決済みの集計期間と前後移動可否。 */
data class PlaybackStatsPeriodSelection(
    val kind: PlaybackStatsPeriodKind,
    val offset: Int,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val label: String,
    val canMovePrevious: Boolean,
    val canMoveNext: Boolean,
)

/** 期間内で最も視聴時間が長かった日。 */
data class PlaybackStatsBestDay(
    val date: LocalDate,
    val watchDurationMs: Long,
)

/** ダッシュボード上部サマリー指標。 */
data class PlaybackStatsSummary(
    val totalWatchDurationMs: Long,
    val previousDurationChangePercent: Double?,
    val totalPlayCount: Int,
    val uniqueVideoCount: Int,
    val activeDays: Int,
    val longestStreakDays: Int,
    val bestDay: PlaybackStatsBestDay?,
)

/** アクティビティ棒グラフ用の 1 バケット。 */
data class PlaybackStatsActivityBucket(
    val label: String,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val watchDurationMs: Long,
    val playCount: Int,
)

/** カレンダーヒートマップ用の 1 日分集計（強度は最大値比 0..4）。 */
data class PlaybackStatsCalendarDay(
    val date: LocalDate,
    val watchDurationMs: Long,
    val playCount: Int,
    val intensityLevel: Int,
)

/** 曜日別の視聴集計。 */
data class PlaybackStatsWeekdayDuration(
    val dayOfWeek: DayOfWeek,
    val watchDurationMs: Long,
    val playCount: Int,
)

/** 視聴リズム（時間帯別・曜日×3時間行列・曜日別・タイプ）。 */
data class PlaybackStatsRhythm(
    val hasHourlyData: Boolean,
    val hourlyDurationsMs: List<Long>,
    val weekdayBlockMatrixMs: List<List<Long>>,
    val weekdayTotals: List<PlaybackStatsWeekdayDuration>,
    val mostActiveWeekday: DayOfWeek?,
    val chronotype: PlaybackStatsChronotype?,
    val lateNightRatio: Double,
)

/** 通常動画とニコニコショートの視聴内訳。 */
data class PlaybackStatsContentMix(
    val longDurationMs: Long,
    val longVideoCount: Int,
    val longRatio: Double,
    val shortDurationMs: Long,
    val shortVideoCount: Int,
    val shortRatio: Double,
)

/** ジャンル別ドーナツグラフの 1 スライス。 */
data class PlaybackStatsGenreSlice(
    val name: String,
    val watchDurationMs: Long,
    val videoCount: Int,
    val ratio: Double,
    val isOther: Boolean = false,
    val isUnclassified: Boolean = false,
)

/** ジャンル分析結果（上位 5 ジャンル＋その他、未分類過半数フラグ付き）。 */
data class PlaybackStatsGenreBreakdown(
    val slices: List<PlaybackStatsGenreSlice>,
    val unclassifiedRatio: Double,
    val isMostlyUnclassified: Boolean,
)

/** よく見るタグの 1 項目。 */
data class PlaybackStatsTagStat(
    val normalizedKey: String,
    val label: String,
    val watchDurationMs: Long,
    val videoCount: Int,
    val ratio: Double,
)

/** 個人動画ランキングの 1 項目。 */
data class PlaybackStatsVideoRankItem(
    val rank: Int,
    val videoId: String,
    val title: String,
    val thumbnailUrl: String,
    val ownerId: Long,
    val ownerName: String,
    val watchDurationMs: Long,
    val playCount: Int,
    val isShort: Boolean,
)

/** 推し投稿者ランキングの 1 項目。 */
data class PlaybackStatsOwnerRankItem(
    val rank: Int,
    val ownerId: Long,
    val ownerName: String,
    val watchDurationMs: Long,
    val playCount: Int,
    val videoCount: Int,
)

/** 視聴統計のひとこと小ネタ。 */
data class PlaybackStatsFunFact(
    val id: String,
    val text: String,
)

/** ダッシュボード表示用の完全集計結果。 */
data class PlaybackStatsDashboardData(
    val period: PlaybackStatsPeriodSelection,
    val rankingSort: PlaybackStatsRankingSort,
    val summary: PlaybackStatsSummary,
    val canShowStory: Boolean,
    val activityBuckets: List<PlaybackStatsActivityBucket>,
    val calendarDays: Map<LocalDate, PlaybackStatsCalendarDay>,
    val rhythm: PlaybackStatsRhythm,
    val contentMix: PlaybackStatsContentMix,
    val genres: PlaybackStatsGenreBreakdown,
    val topTags: List<PlaybackStatsTagStat>,
    val videoRanking: List<PlaybackStatsVideoRankItem>,
    val topOwners: List<PlaybackStatsOwnerRankItem>,
    val funFacts: List<PlaybackStatsFunFact>,
)

/** 設定画面先頭の入口カード用軽量サマリー。 */
data class PlaybackStatsEntrySummary(
    val monthWatchDurationMs: Long,
    val monthVideoCount: Int,
    val recent14DaysDurationMs: List<Long>,
    val hasAnyRecord: Boolean,
)
