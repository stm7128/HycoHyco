package com.github.stm7128.hycohyco.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsRankingSort
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsVideoRankItem
import com.github.stm7128.hycohyco.ui.common.HycoAsyncImage
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText

/**
 * 1〜3 位の金・銀・銅表彰台（並び順: 2位・1位・3位）。
 */
@Composable
internal fun StatsPodium(
    items: List<PlaybackStatsVideoRankItem>,
    sort: PlaybackStatsRankingSort,
    progress: Float,
    onPlayVideo: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val first = items.getOrNull(0) ?: return
    val second = items.getOrNull(1)
    val third = items.getOrNull(2)

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        if (second != null) {
            PodiumSlot(
                item = second,
                sort = sort,
                medalColor = StatsMedalColors.Silver,
                pedestalHeight = 52.dp,
                progress = progress,
                delayFactor = 0.85f,
                onClick = { onPlayVideo(second.videoId) },
                modifier = Modifier.weight(1f),
            )
        } else {
            Spacer(modifier = Modifier.weight(1f))
        }

        PodiumSlot(
            item = first,
            sort = sort,
            medalColor = StatsMedalColors.Gold,
            pedestalHeight = 76.dp,
            progress = progress,
            delayFactor = 1f,
            onClick = { onPlayVideo(first.videoId) },
            modifier = Modifier.weight(1.12f),
        )

        if (third != null) {
            PodiumSlot(
                item = third,
                sort = sort,
                medalColor = StatsMedalColors.Bronze,
                pedestalHeight = 38.dp,
                progress = progress,
                delayFactor = 0.72f,
                onClick = { onPlayVideo(third.videoId) },
                modifier = Modifier.weight(1f),
            )
        } else {
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun PodiumSlot(
    item: PlaybackStatsVideoRankItem,
    sort: PlaybackStatsRankingSort,
    medalColor: Color,
    pedestalHeight: Dp,
    progress: Float,
    delayFactor: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HycoTheme.colors
    val metricText = when (sort) {
        PlaybackStatsRankingSort.DURATION -> formatStatsDuration(item.watchDurationMs)
        PlaybackStatsRankingSort.PLAY_COUNT -> "${item.playCount}回"
    }
    val anim = (progress * delayFactor).coerceIn(0f, 1.15f)
    val pedestalScaleY = anim.coerceAtLeast(0.05f)
    val liftOffset = (1f - progress.coerceIn(0f, 1f)) * 28f

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(top = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier.graphicsLayer {
                alpha = progress.coerceIn(0f, 1f)
                translationY = liftOffset
            },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(colors.surfaceContainer),
            ) {
                HycoAsyncImage(
                    url = item.thumbnailUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    targetMaxWidth = 240,
                    targetMaxHeight = 140,
                    modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(4.dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(medalColor),
                    contentAlignment = Alignment.Center,
                ) {
                    HycoText(
                        text = item.rank.toString(),
                        style = HycoTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            HycoText(
                text = item.title,
                style = HycoTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = colors.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
            Spacer(modifier = Modifier.height(2.dp))
            HycoText(
                text = metricText,
                style = HycoTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = colors.primary,
                maxLines = 1,
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(pedestalHeight)
                .graphicsLayer {
                    scaleY = pedestalScaleY
                    transformOrigin = TransformOrigin(0.5f, 1f)
                }
                .clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp))
                .background(medalColor.copy(alpha = 0.22f)),
            contentAlignment = Alignment.Center,
        ) {
            HycoText(
                text = "${item.rank}位",
                style = HycoTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = medalColor,
            )
        }
    }
}
