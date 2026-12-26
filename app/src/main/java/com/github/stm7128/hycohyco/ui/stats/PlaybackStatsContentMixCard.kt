package com.github.stm7128.hycohyco.ui.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsContentMix
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText

/**
 * ⑤ 通常動画 vs ニコニコショート比率バー。
 * `onDraw` 内ゼロアロケーション。
 */
@Composable
internal fun PlaybackStatsContentMixCard(
    contentMix: PlaybackStatsContentMix,
    modifier: Modifier = Modifier,
) {
    val colors = HycoTheme.colors
    val longColor = colors.primary
    val shortColor = colors.ownerAccent
    val trackColor = colors.surfaceContainer
    val barProgress = rememberStatsBarProgress("content_mix")
    val longRatio = contentMix.longRatio.toFloat().coerceIn(0f, 1f)
    val shortRatio = contentMix.shortRatio.toFloat().coerceIn(0f, 1f)

    HycoCard(modifier = modifier) {
        Column(modifier = Modifier.fillMaxWidth()) {
            StatsCardHeader(title = "通常動画 vs ショート")
            Spacer(modifier = Modifier.height(12.dp))

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .semantics {
                        contentDescription = "通常動画${formatStatsPercent(contentMix.longRatio)}、ショート${formatStatsPercent(contentMix.shortRatio)}"
                    },
            ) {
                drawRect(color = trackColor, topLeft = Offset.Zero, size = size)
                val totalReveal = size.width * barProgress.coerceIn(0f, 1f)
                val longW = totalReveal * longRatio
                val shortW = totalReveal * shortRatio
                if (longW > 0f) {
                    drawRect(color = longColor, topLeft = Offset.Zero, size = Size(longW, size.height))
                }
                if (shortW > 0f) {
                    drawRect(color = shortColor, topLeft = Offset(longW, 0f), size = Size(shortW, size.height))
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MixLegendItem(
                    label = "通常動画",
                    dotColor = longColor,
                    ratioText = formatStatsPercent(contentMix.longRatio),
                    detailText = "${formatStatsDuration(contentMix.longDurationMs)} ・ ${contentMix.longVideoCount}本",
                    modifier = Modifier.weight(1f),
                )
                MixLegendItem(
                    label = "ショート",
                    dotColor = shortColor,
                    ratioText = formatStatsPercent(contentMix.shortRatio),
                    detailText = "${formatStatsDuration(contentMix.shortDurationMs)} ・ ${contentMix.shortVideoCount}本",
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun MixLegendItem(
    label: String,
    dotColor: Color,
    ratioText: String,
    detailText: String,
    modifier: Modifier = Modifier,
) {
    val colors = HycoTheme.colors
    Column(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Spacer(modifier = Modifier.width(6.dp))
            HycoText(
                text = label,
                style = HycoTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.width(6.dp))
            HycoText(
                text = ratioText,
                style = HycoTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        HycoText(
            text = detailText,
            style = HycoTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
        )
    }
}
