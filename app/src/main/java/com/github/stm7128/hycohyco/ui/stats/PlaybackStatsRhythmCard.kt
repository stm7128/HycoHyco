package com.github.stm7128.hycohyco.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsRhythm
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoFilterChip
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

private enum class RhythmTab(val label: String) {
    HOURLY("時間帯"),
    MATRIX("ヒートマップ"),
    WEEKDAY("曜日"),
}

/**
 * ④ 視聴リズムカード（初期タブ＝「時間帯」、3 タブ切替・朝/昼/夜/深夜型バッジ）。
 */
@Composable
internal fun PlaybackStatsRhythmCard(
    periodKey: String,
    rhythm: PlaybackStatsRhythm,
    modifier: Modifier = Modifier,
) {
    val colors = HycoTheme.colors
    var selectedTab by remember { mutableStateOf(RhythmTab.HOURLY) }
    var selectedHour by remember(periodKey) { mutableStateOf<Int?>(null) }
    var selectedCell by remember(periodKey) { mutableStateOf<Pair<Int, Int>?>(null) }
    var selectedWeekday by remember(periodKey) { mutableStateOf<Int?>(null) }
    val hourlyProgress = rememberStatsBarProgress("rhythm_hourly")
    val weekdayProgress = rememberStatsBarProgress("rhythm_weekday")

    HycoCard(modifier = modifier) {
        Column(modifier = Modifier.fillMaxWidth()) {
            StatsCardHeader(
                title = "視聴リズム",
                trailing = rhythm.chronotype?.takeIf { rhythm.hasHourlyData }?.let { type ->
                    {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.primary.copy(alpha = 0.14f))
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        ) {
                            HycoText(
                                text = "${statsChronotypeLabel(type)}（${statsChronotypeRangeText(type)}）",
                                style = HycoTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = colors.primary,
                            )
                        }
                    }
                },
            )

            if (rhythm.hasHourlyData) {
                Spacer(modifier = Modifier.height(6.dp))
                HycoText(
                    text = "深夜割合（0〜4時）: ${formatStatsPercent(rhythm.lateNightRatio)}",
                    style = HycoTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RhythmTab.entries.forEach { tab ->
                    HycoFilterChip(
                        selected = selectedTab == tab,
                        onClick = { selectedTab = tab },
                        label = tab.label,
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            when (selectedTab) {
                RhythmTab.HOURLY -> {
                    if (!rhythm.hasHourlyData) {
                        HourlyUnavailableNotice()
                    } else {
                        StatsHourlyBarChart(
                            hourlyDurationsMs = rhythm.hourlyDurationsMs,
                            progress = hourlyProgress,
                            selectedHour = selectedHour,
                            onSelectHour = { hour ->
                                selectedHour = if (selectedHour == hour) null else hour
                            },
                        )
                        selectedHour?.let { hour ->
                            Spacer(modifier = Modifier.height(10.dp))
                            StatsDetailBanner(
                                text = "${hour}時台: ${formatStatsDuration(rhythm.hourlyDurationsMs.getOrElse(hour) { 0L })}",
                            )
                        }
                    }
                }

                RhythmTab.MATRIX -> {
                    if (!rhythm.hasHourlyData) {
                        HourlyUnavailableNotice()
                    } else {
                        StatsWeekdayHourMatrixChart(
                            rhythm = rhythm,
                            selectedCell = selectedCell,
                            onSelectCell = { day, block ->
                                val target = day to block
                                selectedCell = if (selectedCell == target) null else target
                            },
                        )
                        selectedCell?.let { (day, block) ->
                            val ms = rhythm.weekdayBlockMatrixMs
                                .getOrNull(day)?.getOrElse(block) { 0L } ?: 0L
                            val dayLabel = rhythm.weekdayTotals.getOrNull(day)?.dayOfWeek
                                ?.let { "${statsWeekdayLabel(it)}曜" } ?: ""
                            Spacer(modifier = Modifier.height(10.dp))
                            StatsDetailBanner(
                                text = "$dayLabel ${statsBlockRangeLabel(block)}: ${formatStatsDuration(ms)}",
                            )
                        }
                    }
                }

                RhythmTab.WEEKDAY -> {
                    StatsWeekdayBarChart(
                        rhythm = rhythm,
                        progress = weekdayProgress,
                        selectedWeekdayIndex = selectedWeekday,
                        onSelectWeekday = { idx ->
                            selectedWeekday = if (selectedWeekday == idx) null else idx
                        },
                    )
                    selectedWeekday?.let { idx ->
                        rhythm.weekdayTotals.getOrNull(idx)?.let { row ->
                            Spacer(modifier = Modifier.height(10.dp))
                            StatsDetailBanner(
                                text = "${statsWeekdayLabel(row.dayOfWeek)}曜日: ${formatStatsDuration(row.watchDurationMs)} ・ ${row.playCount}回再生",
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HourlyUnavailableNotice() {
    val colors = HycoTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(colors.surfaceContainer)
            .padding(horizontal = 12.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HycoIcon(
            imageVector = HycoIcons.Info,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        HycoText(
            text = "アップデート以降の視聴分から時間帯が集計されます",
            style = HycoTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )
    }
}
