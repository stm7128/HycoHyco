package com.github.stm7128.hycohyco.ui.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText

/**
 * アクティビティ／時間帯／曜日で共通利用するアニメーション付き棒グラフ。
 * `onDraw` 内でオブジェクトを生成せず、タップ位置から選択インデックスを通知する。
 */
@Composable
internal fun StatsBarChart(
    values: List<Long>,
    labels: List<String>,
    progress: Float,
    selectedIndex: Int?,
    highlightedIndex: Int? = null,
    labelStep: Int = 1,
    scrollableWhenMany: Boolean = false,
    scrollThreshold: Int = 24,
    barWidthDp: Dp = 20.dp,
    barGapDp: Dp = 6.dp,
    chartHeight: Dp = 148.dp,
    contentDescriptionText: String,
    scrollResetKey: Any? = null,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (values.isEmpty()) return
    val colors = HycoTheme.colors
    val maxVal = remember(values) { values.maxOrNull()?.coerceAtLeast(1L) ?: 1L }
    val activeColor = colors.primary
    val selectedColor = colors.ownerAccent
    val mutedColor = colors.primary.copy(alpha = 0.42f)
    val zeroColor = colors.outline.copy(alpha = 0.45f)
    val baselineColor = colors.outline.copy(alpha = 0.55f)
    val needsScroll = scrollableWhenMany && values.size > scrollThreshold
    val scrollState = rememberScrollState()

    LaunchedEffect(needsScroll, values.size, scrollResetKey) {
        if (needsScroll) {
            scrollState.scrollTo(scrollState.maxValue)
        }
    }

    val canvasModifier = if (needsScroll) {
        val totalWidth = (barWidthDp + barGapDp) * values.size
        Modifier.width(totalWidth)
    } else {
        Modifier.fillMaxWidth()
    }
    val containerModifier = if (needsScroll) {
        modifier.fillMaxWidth().horizontalScroll(scrollState)
    } else {
        modifier.fillMaxWidth()
    }

    Column(
        modifier = containerModifier.semantics { contentDescription = contentDescriptionText },
    ) {
        Canvas(
            modifier = canvasModifier
                .height(chartHeight)
                .pointerInput(values.size) {
                    detectTapGestures { offset ->
                        val step = size.width.toFloat() / values.size.coerceAtLeast(1)
                        val index = (offset.x / step).toInt().coerceIn(0, values.lastIndex)
                        onSelectIndex(index)
                    }
                },
        ) {
            val count = values.size
            val slotWidth = size.width / count
            val gap = (slotWidth * 0.24f).coerceAtMost(12f)
            val barWidth = (slotWidth - gap).coerceAtLeast(2f)
            val radius = CornerRadius((barWidth / 2f).coerceAtMost(10f))
            val usableHeight = (size.height - 6f).coerceAtLeast(4f)
            val baselineY = size.height - 1f

            drawLine(
                color = baselineColor,
                start = Offset(0f, baselineY),
                end = Offset(size.width, baselineY),
                strokeWidth = 1f,
            )

            val anim = progress.coerceIn(0f, 1f)
            for (i in 0 until count) {
                val raw = values[i].coerceAtLeast(0L)
                val barX = i * slotWidth + gap / 2f
                val isSelected = selectedIndex == i
                val isHighlighted = highlightedIndex == i
                val barColor = when {
                    raw == 0L -> zeroColor
                    isSelected -> selectedColor
                    isHighlighted -> activeColor
                    selectedIndex != null -> mutedColor
                    else -> activeColor
                }
                val barHeight = if (raw == 0L) {
                    3f
                } else {
                    (usableHeight * (raw.toFloat() / maxVal.toFloat()) * anim).coerceAtLeast(4f)
                }
                drawRoundRect(
                    color = barColor,
                    topLeft = Offset(barX, baselineY - barHeight),
                    size = Size(barWidth, barHeight),
                    cornerRadius = radius,
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = canvasModifier,
            horizontalArrangement = Arrangement.Start,
        ) {
            for (i in labels.indices) {
                val showLabel = i % labelStep == 0 || i == labels.lastIndex
                HycoText(
                    text = if (showLabel) labels[i] else "",
                    style = HycoTheme.typography.labelSmall,
                    color = if (selectedIndex == i) colors.onSurface else colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    modifier = if (needsScroll) Modifier.width(barWidthDp + barGapDp) else Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * 設定画面入口カード用の静止ミニ棒グラフ（直近 14 日間）。
 * `onDraw` 内ゼロアロケーション。
 */
@Composable
fun StatsMiniBarChart(
    values: List<Long>,
    contentDescriptionText: String,
    modifier: Modifier = Modifier,
) {
    val colors = HycoTheme.colors
    val maxVal = remember(values) { values.maxOrNull()?.coerceAtLeast(1L) ?: 1L }
    val activeColor = colors.primary
    val zeroColor = colors.outline.copy(alpha = 0.4f)

    Canvas(
        modifier = modifier.semantics { contentDescription = contentDescriptionText },
    ) {
        if (values.isEmpty()) return@Canvas
        val count = values.size
        val slotWidth = size.width / count
        val gap = (slotWidth * 0.28f).coerceAtLeast(2f)
        val barWidth = (slotWidth - gap).coerceAtLeast(2f)
        val radius = CornerRadius(barWidth / 2f)

        for (i in 0 until count) {
            val raw = values[i].coerceAtLeast(0L)
            val barHeight = if (raw == 0L) {
                (size.height * 0.08f).coerceAtLeast(2f)
            } else {
                (size.height * (raw.toFloat() / maxVal.toFloat())).coerceAtLeast(4f)
            }
            drawRoundRect(
                color = if (raw > 0L) activeColor else zeroColor,
                topLeft = Offset(i * slotWidth + gap / 2f, size.height - barHeight),
                size = Size(barWidth, barHeight),
                cornerRadius = radius,
            )
        }
    }
}
