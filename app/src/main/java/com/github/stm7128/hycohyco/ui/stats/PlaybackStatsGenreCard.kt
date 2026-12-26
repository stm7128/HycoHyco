package com.github.stm7128.hycohyco.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsGenreBreakdown
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.LocalIsDarkTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoProgressIndicator
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * ⑥ ジャンル別ドーナツカード（区切り・凡例タップ強調、未分類注記、補完中・再試行表示）。
 */
@Composable
internal fun PlaybackStatsGenreCard(
    periodKey: String,
    genres: PlaybackStatsGenreBreakdown,
    totalDurationMs: Long,
    isEnrichingMetadata: Boolean,
    metadataEnrichmentFailed: Boolean,
    onRetryMetadata: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HycoTheme.colors
    val isDark = LocalIsDarkTheme.current
    var selectedIndex by remember(periodKey) { mutableStateOf<Int?>(null) }
    val donutProgress = rememberStatsDonutProgress("genre_donut")
    val sliceColors = remember(genres.slices, isDark, colors.outline) {
        genres.slices.mapIndexed { index, slice ->
            statsGenreColor(slice, index, isDark, colors.outline)
        }
    }

    HycoCard(modifier = modifier) {
        Column(modifier = Modifier.fillMaxWidth()) {
            StatsCardHeader(
                title = "ジャンル内訳",
                trailing = if (isEnrichingMetadata) {
                    {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            HycoProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            HycoText(
                                text = "補完中",
                                style = HycoTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    null
                },
            )

            if (metadataEnrichmentFailed) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.surfaceContainer)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    HycoText(
                        text = "一部のジャンル・タグ情報を取得できませんでした",
                        style = HycoTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    HycoTextButton(
                        text = "再試行",
                        onClick = onRetryMetadata,
                    )
                }
            }

            if (genres.slices.isEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                HycoText(
                    text = "ジャンルデータがありません",
                    style = HycoTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            } else {
                Spacer(modifier = Modifier.height(14.dp))
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    StatsDonutChart(
                        slices = genres.slices,
                        sliceColors = sliceColors,
                        selectedIndex = selectedIndex,
                        progress = donutProgress,
                        totalDurationMs = totalDurationMs,
                        onSelectIndex = { idx ->
                            selectedIndex = if (selectedIndex == idx) null else idx
                        },
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    genres.slices.forEachIndexed { index, slice ->
                        val isSelected = selectedIndex == index
                        val dotColor = sliceColors.getOrElse(index) { colors.outline }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (isSelected) dotColor.copy(alpha = 0.14f) else colors.surfaceContainer.copy(alpha = 0f),
                                )
                                .clickable {
                                    selectedIndex = if (selectedIndex == index) null else index
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(dotColor),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            HycoText(
                                text = slice.name,
                                style = HycoTheme.typography.bodySmall,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            HycoText(
                                text = formatStatsDuration(slice.watchDurationMs),
                                style = HycoTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            HycoText(
                                text = formatStatsPercent(slice.ratio),
                                style = HycoTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (isSelected) dotColor else colors.onSurface,
                            )
                        }
                    }
                }
            }

            if (genres.isMostlyUnclassified) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.surfaceContainer)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HycoIcon(
                        imageVector = HycoIcons.Info,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    HycoText(
                        text = "未分類が過半数を占めています（オンライン時に順次補完されます）",
                        style = HycoTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
