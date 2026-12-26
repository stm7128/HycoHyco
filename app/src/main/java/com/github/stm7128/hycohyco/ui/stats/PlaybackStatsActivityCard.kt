package com.github.stm7128.hycohyco.ui.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsActivityBucket
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsCalendarDay
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsPeriodKind
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsPeriodSelection
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoFilterChip
import java.time.LocalDate

private enum class ActivityViewMode(val label: String) {
    GRAPH("グラフ"),
    CALENDAR("カレンダー"),
}

/**
 * ③ 視聴アクティビティカード。
 * 初期タブ＝「グラフ」。月・年のみ「グラフ / カレンダー」切替を表示する。
 */
@Composable
internal fun PlaybackStatsActivityCard(
    period: PlaybackStatsPeriodSelection,
    buckets: List<PlaybackStatsActivityBucket>,
    calendarDays: Map<LocalDate, PlaybackStatsCalendarDay>,
    modifier: Modifier = Modifier,
) {
    val periodKey = "${period.kind.name}:${period.startDate}"
    val supportsCalendar = period.kind == PlaybackStatsPeriodKind.MONTH ||
        period.kind == PlaybackStatsPeriodKind.YEAR
    var viewMode by remember(period.kind) { mutableStateOf(ActivityViewMode.GRAPH) }
    val effectiveMode = if (supportsCalendar) viewMode else ActivityViewMode.GRAPH
    var selectedBarIndex by remember(periodKey) { mutableStateOf<Int?>(null) }
    var selectedDate by remember(periodKey) { mutableStateOf<LocalDate?>(null) }

    val values = remember(buckets) { buckets.map { it.watchDurationMs.coerceAtLeast(0L) } }
    val labels = remember(buckets) { buckets.map { it.label } }
    val barProgress = rememberStatsBarProgress("activity")
    val labelStep = when (period.kind) {
        PlaybackStatsPeriodKind.WEEK -> 1
        PlaybackStatsPeriodKind.MONTH -> 5
        PlaybackStatsPeriodKind.YEAR -> 1
        PlaybackStatsPeriodKind.ALL -> if (buckets.size > 24) 3 else 2
    }
    val peakIndex = remember(values) {
        values.indices.maxByOrNull { values[it] }?.takeIf { values[it] > 0L }
    }
    val totalMs = remember(values) { values.sum() }
    val activeCount = remember(values) { values.count { it > 0L } }
    val barDescription = "視聴アクティビティ。合計${formatStatsDuration(totalMs)}、記録バケット${activeCount}件"

    HycoCard(modifier = modifier) {
        Column(modifier = Modifier.fillMaxWidth()) {
            StatsCardHeader(
                title = "視聴アクティビティ",
                subtitle = when (period.kind) {
                    PlaybackStatsPeriodKind.WEEK -> "日別"
                    PlaybackStatsPeriodKind.MONTH -> "日別"
                    PlaybackStatsPeriodKind.YEAR -> "月別"
                    PlaybackStatsPeriodKind.ALL -> "月別推移"
                },
            )

            if (supportsCalendar) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ActivityViewMode.entries.forEach { mode ->
                        HycoFilterChip(
                            selected = effectiveMode == mode,
                            onClick = { viewMode = mode },
                            label = mode.label,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            when (effectiveMode) {
                ActivityViewMode.GRAPH -> {
                    StatsBarChart(
                        values = values,
                        labels = labels,
                        progress = barProgress,
                        selectedIndex = selectedBarIndex,
                        highlightedIndex = peakIndex,
                        labelStep = labelStep,
                        scrollableWhenMany = period.kind == PlaybackStatsPeriodKind.ALL,
                        scrollThreshold = 24,
                        barWidthDp = if (period.kind == PlaybackStatsPeriodKind.ALL) 28.dp else 18.dp,
                        contentDescriptionText = barDescription,
                        scrollResetKey = periodKey,
                        onSelectIndex = { idx ->
                            selectedBarIndex = if (selectedBarIndex == idx) null else idx
                        },
                    )
                    selectedBarIndex?.let { idx ->
                        buckets.getOrNull(idx)?.let { bucket ->
                            Spacer(modifier = Modifier.height(10.dp))
                            StatsDetailBanner(
                                text = "${bucket.label}: ${formatStatsDuration(bucket.watchDurationMs)} ・ ${bucket.playCount}回再生",
                            )
                        }
                    }
                }

                ActivityViewMode.CALENDAR -> {
                    StatsCalendarHeatmap(
                        period = period,
                        calendarDays = calendarDays,
                        selectedDate = selectedDate,
                        onSelectDate = { date ->
                            selectedDate = if (selectedDate == date) null else date
                        },
                    )
                    selectedDate?.let { date ->
                        val day = calendarDays[date]
                        Spacer(modifier = Modifier.height(10.dp))
                        StatsDetailBanner(
                            text = "${formatStatsDateShort(date)}: ${formatStatsDuration(day?.watchDurationMs ?: 0L)} ・ ${day?.playCount ?: 0}回再生",
                        )
                    }
                }
            }
        }
    }
}
