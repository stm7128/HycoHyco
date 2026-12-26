package com.github.stm7128.hycohyco.ui.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsGenreSlice
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * ジャンル別ドーナツチャート（一周アニメーション・区切りタップ強調・中央テキスト切替）。
 * `onDraw` 内ゼロアロケーション。
 */
@Composable
internal fun StatsDonutChart(
    slices: List<PlaybackStatsGenreSlice>,
    sliceColors: List<Color>,
    selectedIndex: Int?,
    progress: Float,
    totalDurationMs: Long,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HycoTheme.colors
    val trackColor = colors.surfaceContainer
    val normalStroke = remember { Stroke(width = 40f, cap = StrokeCap.Butt) }
    val selectedStroke = remember { Stroke(width = 50f, cap = StrokeCap.Butt) }

    val sweepAngles = remember(slices) {
        FloatArray(slices.size) { i -> (slices[i].ratio.toFloat().coerceIn(0f, 1f)) * 360f }
    }
    val startAngles = remember(sweepAngles) {
        FloatArray(sweepAngles.size).also { starts ->
            var acc = -90f
            for (i in sweepAngles.indices) {
                starts[i] = acc
                acc += sweepAngles[i]
            }
        }
    }
    val summaryText = remember(slices) {
        slices.take(3).joinToString("、") { "${it.name} ${formatStatsPercent(it.ratio)}" }
            .ifBlank { "ジャンルデータなし" }
    }

    val selectedSlice = selectedIndex?.let { slices.getOrNull(it) }
    Box(
        modifier = modifier
            .size(176.dp)
            .semantics { contentDescription = "ジャンル別視聴割合: $summaryText" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(sweepAngles) {
                    detectTapGestures { offset ->
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val dx = offset.x - cx
                        val dy = offset.y - cy
                        val distance = hypot(dx, dy)
                        val minDim = minOf(size.width, size.height).toFloat()
                        val minRadius = minDim * 0.22f
                        val maxRadius = minDim * 0.50f
                        if (distance !in minRadius..maxRadius) return@detectTapGestures

                        var angle = (atan2(dy, dx) * 180.0 / PI).toFloat() + 90f
                        if (angle < 0f) angle += 360f
                        var acc = 0f
                        for (i in sweepAngles.indices) {
                            acc += sweepAngles[i]
                            if (angle <= acc) {
                                onSelectIndex(i)
                                break
                            }
                        }
                    }
                },
        ) {
            val strokePad = 32f
            val arcSize = Size(size.width - strokePad * 2f, size.height - strokePad * 2f)
            val arcTopLeft = Offset(strokePad, strokePad)

            drawArc(
                color = trackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = normalStroke,
            )

            val anim = progress.coerceIn(0f, 1f)
            val maxRevealAngle = 360f * anim
            for (i in slices.indices) {
                val rawStart = startAngles[i] - (-90f)
                if (rawStart >= maxRevealAngle) break
                val rawSweep = sweepAngles[i].coerceAtMost(maxRevealAngle - rawStart)
                if (rawSweep <= 0.5f) continue
                val isSelected = selectedIndex == i
                val baseColor = sliceColors.getOrElse(i) { colors.outline }
                val drawColor = when {
                    selectedIndex == null || isSelected -> baseColor
                    else -> baseColor.copy(alpha = 0.32f)
                }
                drawArc(
                    color = drawColor,
                    startAngle = startAngles[i],
                    sweepAngle = rawSweep,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = if (isSelected) selectedStroke else normalStroke,
                )
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (selectedSlice != null) {
                HycoText(
                    text = selectedSlice.name,
                    style = HycoTheme.typography.labelMedium,
                    color = colors.onSurface,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
                HycoText(
                    text = formatStatsPercent(selectedSlice.ratio),
                    style = HycoTheme.typography.titleMedium,
                    color = colors.primary,
                    fontWeight = FontWeight.Bold,
                )
                HycoText(
                    text = formatStatsDuration(selectedSlice.watchDurationMs),
                    style = HycoTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
            } else {
                HycoText(
                    text = "合計",
                    style = HycoTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
                HycoText(
                    text = formatStatsDuration(totalDurationMs),
                    style = HycoTheme.typography.labelLarge,
                    color = colors.onSurface,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
