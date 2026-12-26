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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsRankingSort
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsVideoRankItem
import com.github.stm7128.hycohyco.ui.common.HycoAsyncImage
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoFilterChip
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoHorizontalDivider
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton

private const val INITIAL_RANKING_LIMIT = 10
private const val PODIUM_COUNT = 3

/**
 * ⑧ 動画ランキングカード（視聴時間順/再生回数順・表彰台・4位以下リスト）。
 */
@Composable
internal fun PlaybackStatsRankingCard(
    periodKey: String,
    ranking: List<PlaybackStatsVideoRankItem>,
    sort: PlaybackStatsRankingSort,
    onSelectSort: (PlaybackStatsRankingSort) -> Unit,
    onPlayVideo: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HycoTheme.colors
    var isExpanded by remember(periodKey) { mutableStateOf(false) }
    val podiumProgress = rememberStatsPodiumProgress("podium:${sort.name}")
    val podiumItems = remember(ranking) { ranking.take(PODIUM_COUNT) }
    val listItems = remember(ranking, isExpanded) {
        val tail = ranking.drop(PODIUM_COUNT)
        if (isExpanded) tail else tail.take(INITIAL_RANKING_LIMIT - PODIUM_COUNT)
    }
    val hasMore = ranking.size > INITIAL_RANKING_LIMIT

    HycoCard(modifier = modifier) {
        Column(modifier = Modifier.fillMaxWidth()) {
            StatsCardHeader(
                title = "動画ランキング",
                subtitle = if (ranking.isNotEmpty()) "Top ${ranking.size}" else null,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HycoFilterChip(
                    selected = sort == PlaybackStatsRankingSort.DURATION,
                    onClick = { onSelectSort(PlaybackStatsRankingSort.DURATION) },
                    label = "視聴時間順",
                )
                HycoFilterChip(
                    selected = sort == PlaybackStatsRankingSort.PLAY_COUNT,
                    onClick = { onSelectSort(PlaybackStatsRankingSort.PLAY_COUNT) },
                    label = "再生回数順",
                )
            }

            if (ranking.isEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                HycoText(
                    text = "ランキング対象の動画がありません",
                    style = HycoTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            } else {
                Spacer(modifier = Modifier.height(14.dp))
                StatsPodium(
                    items = podiumItems,
                    sort = sort,
                    progress = podiumProgress,
                    onPlayVideo = onPlayVideo,
                )

                if (listItems.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    HycoHorizontalDivider(color = colors.outline.copy(alpha = 0.45f))
                    Spacer(modifier = Modifier.height(6.dp))
                    listItems.forEach { item ->
                        RankingListRow(
                            item = item,
                            sort = sort,
                            onClick = { onPlayVideo(item.videoId) },
                        )
                    }
                }

                if (hasMore) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        HycoTextButton(
                            text = if (isExpanded) "折りたたむ" else "もっと見る（全${ranking.size}件）",
                            onClick = { isExpanded = !isExpanded },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RankingListRow(
    item: PlaybackStatsVideoRankItem,
    sort: PlaybackStatsRankingSort,
    onClick: () -> Unit,
) {
    val colors = HycoTheme.colors
    val primaryMetric = when (sort) {
        PlaybackStatsRankingSort.DURATION -> formatStatsDuration(item.watchDurationMs)
        PlaybackStatsRankingSort.PLAY_COUNT -> "${item.playCount}回"
    }
    val subMetric = when (sort) {
        PlaybackStatsRankingSort.DURATION -> "${item.playCount}回再生"
        PlaybackStatsRankingSort.PLAY_COUNT -> formatStatsDuration(item.watchDurationMs)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HycoText(
            text = item.rank.toString(),
            style = HycoTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(24.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        HycoAsyncImage(
            url = item.thumbnailUrl,
            contentDescription = item.title,
            contentScale = ContentScale.Crop,
            targetMaxWidth = 180,
            targetMaxHeight = 108,
            modifier = Modifier
                .width(64.dp)
                .height(36.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(colors.surfaceContainer),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            HycoText(
                text = item.title,
                style = HycoTheme.typography.bodySmall,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            HycoText(
                text = if (item.ownerName.isNotBlank()) "${item.ownerName} ・ $subMetric" else subMetric,
                style = HycoTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        HycoText(
            text = primaryMetric,
            style = HycoTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = colors.primary,
            maxLines = 1,
        )
    }
}
