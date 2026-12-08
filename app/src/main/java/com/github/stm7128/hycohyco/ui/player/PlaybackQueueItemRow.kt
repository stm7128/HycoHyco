package com.github.stm7128.hycohyco.ui.player

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.ui.common.HycoAsyncImage
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSurface
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * 再生キュー編集シート内の 1 動画行コンポーザブル。
 */
@Composable
internal fun PlaybackQueueItemRow(
    index: Int,
    totalCount: Int,
    videoId: String,
    summary: VideoSummary?,
    isCurrent: Boolean,
    onPlay: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onMoveToNext: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HycoTheme.colors
    val containerColor = if (isCurrent) {
        colors.primary.copy(alpha = 0.14f)
    } else {
        colors.surfaceContainer
    }
    val borderStroke = if (isCurrent) BorderStroke(1.dp, colors.primary.copy(alpha = 0.55f)) else null

    HycoSurface(
        onClick = onPlay,
        modifier = modifier.fillMaxWidth(),
        enabled = !isCurrent,
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = borderStroke,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            QueueOrderIndicator(index = index, isCurrent = isCurrent)

            QueueThumbnail(videoId = videoId, summary = summary)

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                HycoText(
                    text = summary?.title?.takeIf { it.isNotBlank() } ?: videoId,
                    fontSize = 13.sp,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                    color = if (isCurrent) colors.primary else colors.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 17.sp,
                )
                val ownerName = summary?.ownerName?.takeIf { it.isNotBlank() }
                val subText = when {
                    isCurrent && ownerName != null -> "再生中 ・ $ownerName"
                    isCurrent -> "再生中 ・ $videoId"
                    ownerName != null -> ownerName
                    else -> "ID: $videoId"
                }
                HycoText(
                    text = subText,
                    fontSize = 11.sp,
                    color = if (isCurrent) colors.primary.copy(alpha = 0.85f) else colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(0.dp),
            ) {
                HycoIconButton(
                    onClick = onMoveUp,
                    enabled = index > 0,
                    modifier = Modifier.size(30.dp),
                ) {
                    HycoIcon(
                        imageVector = HycoIcons.KeyboardArrowUp,
                        contentDescription = "上へ移動",
                        tint = if (index > 0) colors.onSurface else colors.onSurfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier.size(18.dp),
                    )
                }
                HycoIconButton(
                    onClick = onMoveDown,
                    enabled = index < totalCount - 1,
                    modifier = Modifier.size(30.dp),
                ) {
                    HycoIcon(
                        imageVector = HycoIcons.KeyboardArrowDown,
                        contentDescription = "下へ移動",
                        tint = if (index < totalCount - 1) colors.onSurface else colors.onSurfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier.size(18.dp),
                    )
                }
                if (!isCurrent) {
                    HycoIconButton(
                        onClick = onMoveToNext,
                        modifier = Modifier.size(30.dp),
                    ) {
                        HycoIcon(
                            imageVector = HycoIcons.QueuePlayNext,
                            contentDescription = "次に再生へ移動",
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    HycoIconButton(
                        onClick = onRemove,
                        modifier = Modifier.size(30.dp),
                    ) {
                        HycoIcon(
                            imageVector = HycoIcons.Close,
                            contentDescription = "キューから削除",
                            tint = colors.error,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueOrderIndicator(index: Int, isCurrent: Boolean) {
    val colors = HycoTheme.colors
    Box(
        modifier = Modifier.width(22.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (isCurrent) {
            HycoIcon(
                imageVector = HycoIcons.PlayArrow,
                contentDescription = "再生中",
                tint = colors.primary,
                modifier = Modifier.size(16.dp),
            )
        } else {
            HycoText(
                text = "${index + 1}",
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun QueueThumbnail(videoId: String, summary: VideoSummary?) {
    val colors = HycoTheme.colors
    Box(
        modifier = Modifier
            .width(70.dp)
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(8.dp))
            .background(colors.surface),
        contentAlignment = Alignment.Center,
    ) {
        val thumbUrl = summary?.thumbnailUrl.orEmpty()
        if (thumbUrl.isNotBlank()) {
            HycoAsyncImage(
                url = thumbUrl,
                contentDescription = summary?.title ?: videoId,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            HycoIcon(
                imageVector = HycoIcons.Videocam,
                contentDescription = null,
                tint = colors.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(18.dp),
            )
        }
        if (summary != null && summary.lengthSeconds > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(3.dp)
                    .background(color = colors.overVideoScrim, shape = RoundedCornerShape(4.dp))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            ) {
                HycoText(
                    text = summary.formattedDuration,
                    color = colors.overVideoContent,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}
