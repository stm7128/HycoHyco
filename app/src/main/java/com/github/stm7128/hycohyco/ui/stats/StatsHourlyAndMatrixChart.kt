package com.github.stm7128.hycohyco.ui.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsRhythm
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import java.time.DayOfWeek

private val BLOCK_LABELS = listOf("0", "3", "6", "9", "12", "15", "18", "21")
private val BLOCK_RANGES = listOf("0〜2時", "3〜5時", "6〜8時", "9〜11時", "12〜14時", "15〜17時", "18〜20時", "21〜23時")
private val WEEKDAY_SHORT = listOf("月", "火", "水", "木", "金", "土", "日")
private const val HOURS_COUNT = 24
private const val BLOCKS_COUNT = 8
private const val WEEKDAYS_COUNT = 7
private const val HEAT_LEVELS = 5

/** 24 時間別の視聴時間棒グラフ。 */
@Composable
internal fun StatsHourlyBarChart(
    hourlyDurationsMs: List<Long>,
    progress: Float,
    selectedHour: Int?,
    onSelectHour: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val safeValues = remember(hourlyDurationsMs) {
        List(HOURS_COUNT) { idx -> hourlyDurationsMs.getOrElse(idx) { 0L }.coerceAtLeast(0L) }
    }
    val labels = remember {
        List(HOURS_COUNT) { hour -> if (hour == 0 || hour == 6 || hour == 12 || hour == 18 || hour == 23) "${hour}" else "" }
    }
    val peakHour = remember(safeValues) {
        safeValues.indices.maxByOrNull { safeValues[it] }?.takeIf { safeValues[it] > 0L }
    }
    val description = if (peakHour != null) {
        "時間帯別視聴時間。最多は${peakHour}時台で${formatStatsDuration(safeValues[peakHour])}"
    } else {
        "時間帯別視聴時間。データなし"
    }

    StatsBarChart(
        values = safeValues,
        labels = labels,
        progress = progress,
        selectedIndex = selectedHour,
        highlightedIndex = peakHour,
        labelStep = 1,
        chartHeight = 132.dp,
        contentDescriptionText = description,
        onSelectIndex = onSelectHour,
        modifier = modifier,
    )
}

/** 曜日（7行）× 3 時間ブロック（8列）のヒートマップ。`onDraw` 内ゼロアロケーション。 */
@Composable
internal fun StatsWeekdayHourMatrixChart(
    rhythm: PlaybackStatsRhythm,
    selectedCell: Pair<Int, Int>?,
    onSelectCell: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HycoTheme.colors
    val levelColors = remember(colors) { Array(HEAT_LEVELS) { statsHeatColor(it, colors) } }
    val selectionStroke = remember { Stroke(width = 3f) }
    val selectionColor = colors.onSurface
    val levelMatrix = remember(rhythm.weekdayBlockMatrixMs) {
        var maxVal = 0L
        for (d in 0 until WEEKDAYS_COUNT) {
            val row = rhythm.weekdayBlockMatrixMs.getOrNull(d) ?: continue
            for (b in 0 until BLOCKS_COUNT) {
                val v = row.getOrElse(b) { 0L }.coerceAtLeast(0L)
                if (v > maxVal) maxVal = v
            }
        }
        IntArray(WEEKDAYS_COUNT * BLOCKS_COUNT) { idx ->
            val d = idx / BLOCKS_COUNT
            val b = idx % BLOCKS_COUNT
            val v = rhythm.weekdayBlockMatrixMs.getOrNull(d)?.getOrElse(b) { 0L }?.coerceAtLeast(0L) ?: 0L
            if (v <= 0L || maxVal <= 0L) 0
            else {
                val ratio = v.toDouble() / maxVal.toDouble()
                when {
                    ratio <= 0.25 -> 1
                    ratio <= 0.50 -> 2
                    ratio <= 0.75 -> 3
                    else -> 4
                }
            }
        }
    }
    val selectedIdx = selectedCell?.let { (d, b) -> d * BLOCKS_COUNT + b } ?: -1

    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                contentDescription = "曜日と3時間ブロックの視聴ヒートマップ。月曜から日曜、0時から23時"
            },
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Spacer(modifier = Modifier.width(22.dp))
            BLOCK_LABELS.forEach { label ->
                HycoText(
                    text = label,
                    style = HycoTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.width(22.dp).height(148.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                WEEKDAY_SHORT.forEach { label ->
                    HycoText(
                        text = label,
                        style = HycoTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .height(148.dp)
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            val block = (offset.x / (size.width.toFloat() / BLOCKS_COUNT))
                                .toInt().coerceIn(0, BLOCKS_COUNT - 1)
                            val day = (offset.y / (size.height.toFloat() / WEEKDAYS_COUNT))
                                .toInt().coerceIn(0, WEEKDAYS_COUNT - 1)
                            onSelectCell(day, block)
                        }
                    },
            ) {
                val cellW = size.width / BLOCKS_COUNT
                val cellH = size.height / WEEKDAYS_COUNT
                val gap = 4f
                val drawW = (cellW - gap).coerceAtLeast(4f)
                val drawH = (cellH - gap).coerceAtLeast(4f)
                val radius = CornerRadius(5f)

                for (d in 0 until WEEKDAYS_COUNT) {
                    val y = d * cellH + gap / 2f
                    for (b in 0 until BLOCKS_COUNT) {
                        val idx = d * BLOCKS_COUNT + b
                        val x = b * cellW + gap / 2f
                        drawRoundRect(
                            color = levelColors[levelMatrix[idx]],
                            topLeft = Offset(x, y),
                            size = Size(drawW, drawH),
                            cornerRadius = radius,
                        )
                        if (idx == selectedIdx) {
                            drawRoundRect(
                                color = selectionColor,
                                topLeft = Offset(x, y),
                                size = Size(drawW, drawH),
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

internal fun statsBlockRangeLabel(blockIndex: Int): String =
    BLOCK_RANGES.getOrElse(blockIndex) { "" }

/** 7 曜日別の視聴時間棒グラフ。 */
@Composable
internal fun StatsWeekdayBarChart(
    rhythm: PlaybackStatsRhythm,
    progress: Float,
    selectedWeekdayIndex: Int?,
    onSelectWeekday: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val values = remember(rhythm.weekdayTotals) {
        rhythm.weekdayTotals.map { it.watchDurationMs.coerceAtLeast(0L) }
    }
    val labels = remember(rhythm.weekdayTotals) {
        rhythm.weekdayTotals.map { statsWeekdayLabel(it.dayOfWeek) }
    }
    val highlightedIndex = remember(rhythm.mostActiveWeekday) {
        rhythm.mostActiveWeekday?.let { DayOfWeek.entries.indexOf(it) }?.takeIf { it >= 0 }
    }
    val topLabel = rhythm.mostActiveWeekday?.let { "${statsWeekdayLabel(it)}曜日" } ?: "なし"
    val description = "曜日別視聴時間。最多曜日は$topLabel"

    StatsBarChart(
        values = values,
        labels = labels,
        progress = progress,
        selectedIndex = selectedWeekdayIndex,
        highlightedIndex = highlightedIndex,
        labelStep = 1,
        chartHeight = 132.dp,
        contentDescriptionText = description,
        onSelectIndex = onSelectWeekday,
        modifier = modifier,
    )
}
