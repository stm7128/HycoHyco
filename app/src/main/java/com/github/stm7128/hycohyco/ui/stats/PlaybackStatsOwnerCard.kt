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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsOwnerRankItem
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * ⑨ 推し投稿者 Top 10 カード。
 * `ownerId > 0` の行のみタップ可能で、投稿者ページへ遷移する。
 */
@Composable
internal fun PlaybackStatsOwnerCard(
    owners: List<PlaybackStatsOwnerRankItem>,
    onOpenUser: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HycoTheme.colors

    HycoCard(modifier = modifier) {
        Column(modifier = Modifier.fillMaxWidth()) {
            StatsCardHeader(
                title = "よく見る投稿者",
                subtitle = if (owners.isNotEmpty()) "Top ${owners.size}" else null,
            )
            Spacer(modifier = Modifier.height(10.dp))

            if (owners.isEmpty()) {
                HycoText(
                    text = "投稿者情報がまだありません",
                    style = HycoTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    owners.forEach { owner ->
                        val canOpen = owner.ownerId > 0L
                        val initial = owner.ownerName.firstOrNull()?.toString() ?: "?"
                        val rowModifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .let { base ->
                                if (canOpen) base.clickable { onOpenUser(owner.ownerId) } else base
                            }
                            .padding(horizontal = 6.dp, vertical = 7.dp)

                        Row(
                            modifier = rowModifier,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(colors.primary.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                HycoText(
                                    text = initial,
                                    style = HycoTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.primary,
                                    maxLines = 1,
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                HycoText(
                                    text = owner.ownerName,
                                    style = HycoTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                HycoText(
                                    text = "${owner.videoCount}本 ・ ${formatStatsDuration(owner.watchDurationMs)}",
                                    style = HycoTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                            if (canOpen) {
                                HycoIcon(
                                    imageVector = HycoIcons.ArrowForwardIos,
                                    contentDescription = "投稿者ページを開く",
                                    tint = colors.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
