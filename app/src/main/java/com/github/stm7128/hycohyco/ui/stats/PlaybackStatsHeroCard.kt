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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsSummary
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * ① サマリーカード（合計視聴時間カウントアップ・前期比・4 指標・ベストデー）。
 */
@Composable
internal fun PlaybackStatsHeroCard(
    periodLabel: String,
    summary: PlaybackStatsSummary,
    modifier: Modifier = Modifier,
) {
    val colors = HycoTheme.colors
    val animatedDurationMs = rememberStatsCountUp(summary.totalWatchDurationMs, "hero_duration")

    HycoCard(modifier = modifier) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                HycoText(
                    text = "$periodLabel の視聴時間",
                    style = HycoTheme.typography.labelLarge,
                    color = colors.onSurfaceVariant,
                )
                summary.previousDurationChangePercent?.let { percent ->
                    val badgeColor = if (percent >= 0.0) colors.primary else colors.warningAccent
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(badgeColor.copy(alpha = 0.14f))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        HycoText(
                            text = statsDeltaText(percent),
                            style = HycoTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = badgeColor,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            HycoText(
                text = formatStatsDuration(animatedDurationMs),
                style = HycoTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HeroMetricTile(
                    label = "再生回数",
                    value = "${summary.totalPlayCount}回",
                    modifier = Modifier.weight(1f),
                )
                HeroMetricTile(
                    label = "動画本数",
                    value = "${summary.uniqueVideoCount}本",
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HeroMetricTile(
                    label = "視聴日数",
                    value = "${summary.activeDays}日",
                    modifier = Modifier.weight(1f),
                )
                HeroMetricTile(
                    label = "最長連続",
                    value = "${summary.longestStreakDays}日",
                    modifier = Modifier.weight(1f),
                )
            }

            summary.bestDay?.let { bestDay ->
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.primary.copy(alpha = 0.10f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HycoIcon(
                        imageVector = HycoIcons.Star,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    HycoText(
                        text = "ベストデー: ${formatStatsDateShort(bestDay.date)}（${formatStatsDuration(bestDay.watchDurationMs)}）",
                        style = HycoTheme.typography.labelMedium,
                        color = colors.onSurface,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroMetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val colors = HycoTheme.colors
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surfaceContainer)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        HycoText(
            text = label,
            style = HycoTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
            maxLines = 1,
        )
        Spacer(modifier = Modifier.height(2.dp))
        HycoText(
            text = value,
            style = HycoTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** ② 振り返りストーリー誘導バナー（`canShowStory && onOpenStory != null` のみ表示）。 */
@Composable
internal fun PlaybackStatsStoryBanner(
    periodLabel: String,
    onOpenStory: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HycoTheme.colors
    HycoCard(
        onClick = onOpenStory,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(colors.primary.copy(alpha = 0.12f))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HycoIcon(
                imageVector = HycoIcons.Bolt,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                HycoText(
                    text = "$periodLabel の振り返りを見る",
                    style = HycoTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                )
                HycoText(
                    text = "5 枚のカードで視聴傾向をダイジェスト表示",
                    style = HycoTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
            }
            HycoIcon(
                imageVector = HycoIcons.ArrowForwardIos,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}
