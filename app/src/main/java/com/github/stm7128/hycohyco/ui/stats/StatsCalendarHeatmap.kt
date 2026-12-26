package com.github.stm7128.hycohyco.ui.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsCalendarDay
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsPeriodKind
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsPeriodSelection
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

private val WEEKDAY_HEADERS = listOf("月", "火", "水", "木", "金", "土", "日")
private const val HEAT_LEVEL_COUNT = 5
private const val YEAR_MAX_WEEKS = 53
private const val DAYS_IN_WEEK = 7

/** 月間（7列カレンダー）と年間（53週×7日ヒートマップ）を切り替えて描画する。 */
@Composable
internal fun StatsCalendarHeatmap(
    period: PlaybackStatsPeriodSelection,
    calendarDays: Map<LocalDate, PlaybackStatsCalendarDay>,
    selectedDate: LocalDate?,
    onSelectDate: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (period.kind == PlaybackStatsPeriodKind.YEAR) {
            YearHeatmapGrid(period.startDate.year, calendarDays, selectedDate, onSelectDate)
        } else {
            MonthCalendarGrid(YearMonth.from(period.startDate), calendarDays, selectedDate, onSelectDate)
        }
        Spacer(modifier = Modifier.height(10.dp))
        HeatmapLegend()
    }
}

@Composable
private fun MonthCalendarGrid(
    month: YearMonth,
    calendarDays: Map<LocalDate, PlaybackStatsCalendarDay>,
    selectedDate: LocalDate?,
    onSelectDate: (LocalDate) -> Unit,
) {
    val colors = HycoTheme.colors
    val firstDay = month.atDay(1)
    val leadingBlanks = firstDay.dayOfWeek.value - 1
    val daysInMonth = month.lengthOfMonth()
    val totalCells = ((leadingBlanks + daysInMonth + 6) / 7) * 7
    val activeDaysCount = remember(month, calendarDays) {
        (1..daysInMonth).count { (calendarDays[month.atDay(it)]?.watchDurationMs ?: 0L) > 0L }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                contentDescription = "${month.year}年${month.monthValue}月のカレンダー。視聴日数${activeDaysCount}日"
            },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            WEEKDAY_HEADERS.forEach { label ->
                HycoText(
                    text = label,
                    style = HycoTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        for (rowStart in 0 until totalCells step DAYS_IN_WEEK) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (col in 0 until DAYS_IN_WEEK) {
                    val cellIndex = rowStart + col
                    val dayNum = cellIndex - leadingBlanks + 1
                    if (dayNum in 1..daysInMonth) {
                        val date = month.atDay(dayNum)
                        val dayData = calendarDays[date]
                        val level = dayData?.intensityLevel ?: 0
                        val isSelected = selectedDate == date
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(statsHeatColor(level, colors))
                                .clickable { onSelectDate(date) },
                            contentAlignment = Alignment.Center,
                        ) {
                            HycoText(
                                text = dayNum.toString(),
                                style = HycoTheme.typography.labelSmall,
                                color = if (level >= 3) colors.onPrimary else colors.onSurface,
                                maxLines = 1,
                            )
                            if (isSelected) {
                                Box(
                                    modifier = Modifier
                                        .matchParentSize()
                                        .background(colors.onSurface.copy(alpha = 0.14f)),
                                )
                            }
                        }
                    } else {
                        Spacer(modifier = Modifier.weight(1f).aspectRatio(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun YearHeatmapGrid(
    year: Int,
    calendarDays: Map<LocalDate, PlaybackStatsCalendarDay>,
    selectedDate: LocalDate?,
    onSelectDate: (LocalDate) -> Unit,
) {
    val colors = HycoTheme.colors
    val startOfYear = remember(year) { LocalDate.of(year, 1, 1) }
    val endOfYear = remember(year) { LocalDate.of(year, 12, 31) }
    val gridStart = remember(startOfYear) {
        startOfYear.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    }
    val levelColors = remember(colors) { Array(HEAT_LEVEL_COUNT) { statsHeatColor(it, colors) } }
    val selectionStroke = remember { Stroke(width = 3f) }
    val selectionColor = colors.onSurface
    val emptyOutsideColor = colors.outline.copy(alpha = 0.15f)
    val levelGrid = remember(gridStart, startOfYear, endOfYear, calendarDays) {
        IntArray(YEAR_MAX_WEEKS * DAYS_IN_WEEK) { idx ->
            val week = idx / DAYS_IN_WEEK
            val dow = idx % DAYS_IN_WEEK
            val date = gridStart.plusDays((week * DAYS_IN_WEEK + dow).toLong())
            if (date.isBefore(startOfYear) || date.isAfter(endOfYear)) -1
            else (calendarDays[date]?.intensityLevel ?: 0).coerceIn(0, HEAT_LEVEL_COUNT - 1)
        }
    }
    val activeDaysCount = remember(year, calendarDays) {
        calendarDays.entries.count { it.key.year == year && it.value.watchDurationMs > 0L }
    }
    val selectedCellIndex = remember(selectedDate, gridStart) {
        if (selectedDate == null) -1
        else ChronoUnit.DAYS.between(gridStart, selectedDate).toInt()
    }

    val scrollState = rememberScrollState()
    LaunchedEffect(year) {
        scrollState.scrollTo(scrollState.maxValue)
    }

    val cellDp = 12.dp
    val gapDp = 3.dp
    val canvasWidth = (cellDp + gapDp) * YEAR_MAX_WEEKS
    val canvasHeight = (cellDp + gapDp) * DAYS_IN_WEEK

    Row(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.width(18.dp).height(canvasHeight),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            WEEKDAY_HEADERS.forEach { label ->
                HycoText(
                    text = label,
                    style = HycoTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
        Spacer(modifier = Modifier.width(4.dp))
        Box(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(scrollState)
                .semantics {
                    contentDescription = "${year}年の視聴ヒートマップ。視聴日数${activeDaysCount}日"
                },
        ) {
            Canvas(
                modifier = Modifier
                    .width(canvasWidth)
                    .height(canvasHeight)
                    .pointerInput(gridStart, startOfYear, endOfYear) {
                        detectTapGestures { offset ->
                            val step = size.width.toFloat() / YEAR_MAX_WEEKS
                            val week = (offset.x / step).toInt().coerceIn(0, YEAR_MAX_WEEKS - 1)
                            val dow = (offset.y / (size.height.toFloat() / DAYS_IN_WEEK)).toInt()
                                .coerceIn(0, DAYS_IN_WEEK - 1)
                            val date = gridStart.plusDays((week * DAYS_IN_WEEK + dow).toLong())
                            if (!date.isBefore(startOfYear) && !date.isAfter(endOfYear)) {
                                onSelectDate(date)
                            }
                        }
                    },
            ) {
                val cellStepX = size.width / YEAR_MAX_WEEKS
                val cellStepY = size.height / DAYS_IN_WEEK
                val cellW = (cellStepX - 3f).coerceAtLeast(4f)
                val cellH = (cellStepY - 3f).coerceAtLeast(4f)
                val radius = CornerRadius(3f)

                for (week in 0 until YEAR_MAX_WEEKS) {
                    val x = week * cellStepX
                    for (dow in 0 until DAYS_IN_WEEK) {
                        val idx = week * DAYS_IN_WEEK + dow
                        val level = levelGrid[idx]
                        val y = dow * cellStepY
                        drawRoundRect(
                            color = if (level < 0) emptyOutsideColor else levelColors[level],
                            topLeft = Offset(x, y),
                            size = Size(cellW, cellH),
                            cornerRadius = radius,
                        )
                        if (idx == selectedCellIndex && level >= 0) {
                            drawRoundRect(
                                color = selectionColor,
                                topLeft = Offset(x, y),
                                size = Size(cellW, cellH),
                                cornerRadius = radius,
                                style = selectionStroke,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeatmapLegend() {
    val colors = HycoTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HycoText("少", style = HycoTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        Spacer(modifier = Modifier.width(4.dp))
        for (level in 0 until HEAT_LEVEL_COUNT) {
            Box(
                modifier = Modifier
                    .padding(horizontal = 2.dp)
                    .size(10.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(statsHeatColor(level, colors)),
            )
        }
        Spacer(modifier = Modifier.width(4.dp))
        HycoText("多", style = HycoTheme.typography.labelSmall, color = colors.onSurfaceVariant)
    }
}
