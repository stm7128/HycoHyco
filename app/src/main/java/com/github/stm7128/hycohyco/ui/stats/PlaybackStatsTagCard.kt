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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsTagStat
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText

/**
 * ⑦ よく見るタグ（上位 10 件・割合バー・タップでタグ検索）。
 */
@Composable
internal fun PlaybackStatsTagCard(
    tags: List<PlaybackStatsTagStat>,
    onSearchTag: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HycoTheme.colors
    val barProgress = rememberStatsBarProgress("top_tags")
    val maxDuration = remember(tags) {
        tags.maxOfOrNull { it.watchDurationMs }?.coerceAtLeast(1L) ?: 1L
    }

    HycoCard(modifier = modifier) {
        Column(modifier = Modifier.fillMaxWidth()) {
            StatsCardHeader(
                title = "よく見るタグ",
                subtitle = if (tags.isNotEmpty()) "タップで検索" else null,
            )
            Spacer(modifier = Modifier.height(10.dp))

            if (tags.isEmpty()) {
                HycoText(
                    text = "タグ情報がまだありません",
                    style = HycoTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    tags.forEach { tag ->
                        val ratioToMax = (tag.watchDurationMs.toFloat() / maxDuration.toFloat())
                            .coerceIn(0f, 1f) * barProgress.coerceIn(0f, 1f)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSearchTag(tag.label) }
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                HycoText(
                                    text = "#${tag.label}",
                                    style = HycoTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                HycoText(
                                    text = "${tag.videoCount}本 ・ ${formatStatsDuration(tag.watchDurationMs)}",
                                    style = HycoTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(colors.surfaceContainer),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(ratioToMax.coerceAtLeast(0.02f))
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(colors.primary),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
