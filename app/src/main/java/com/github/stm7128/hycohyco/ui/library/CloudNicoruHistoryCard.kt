package com.github.stm7128.hycohyco.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.NicoruHistoryItem
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.common.HycoAsyncImage
import com.github.stm7128.hycohyco.ui.player.formatDuration
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSurface
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

internal fun resolveNicoruChildClick(isSelectionMode: Boolean, onClick: () -> Unit): (() -> Unit)? =
    if (isSelectionMode) null else onClick

/**
 * ニコられた / ニコった 履歴1件分のカードコンポーネント
 */
@Composable
internal fun NicoruHistoryCard(
    item: NicoruHistoryItem,
    isPassive: Boolean,
    onPlayVideo: () -> Unit,
    onPlayAtCommentTime: () -> Unit,
    onDeleteClick: (() -> Unit)?,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    onToggleSelect: (() -> Unit)? = null,
) {
    val gold = HycoTheme.colors.nicoruAccent

    HycoCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = if (isSelectionMode) ({ onToggleSelect?.invoke(); Unit }) else onPlayAtCommentTime,
        contentPadding = PaddingValues(12.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (isPassive && (item.isVideoOwnerNicoru || item.isFeatured)) {
                Row(
                    modifier = Modifier.padding(bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (item.isVideoOwnerNicoru) {
                        val ownerLabel = if (item.video.ownerName.isNotBlank()) "投稿者 ${item.video.ownerName} さんがニコる" else "動画投稿者がニコる"
                        StatusPill(text = ownerLabel, color = HycoTheme.colors.ownerAccent)
                    }
                    if (item.isFeatured) {
                        StatusPill(text = "注目コメント!", color = gold)
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                HycoText(
                    text = item.commentBody,
                    color = HycoTheme.colors.onSurface,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                HycoSurface(shape = RoundedCornerShape(12.dp), color = gold.copy(alpha = 0.16f)) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HycoIcon(HycoIcons.SentimentSatisfiedAlt, contentDescription = null, tint = gold, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(3.dp))
                        HycoText("${item.nicoruCount}", color = gold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
                if (isSelectionMode) {
                    HycoIcon(
                        imageVector = if (isSelected) HycoIcons.CheckCircle else HycoIcons.SentimentSatisfiedAlt,
                        contentDescription = null,
                        tint = if (isSelected) HycoTheme.colors.primary else HycoTheme.colors.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                } else if (onDeleteClick != null) {
                    HycoIconButton(onClick = onDeleteClick) {
                        HycoIcon(HycoIcons.DeleteOutline, contentDescription = "履歴から削除", tint = HycoTheme.colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                }
            }

            val dateParts = buildList {
                if (item.formattedCreatedDate.isNotBlank()) add("${if (isPassive) "ニコられた日" else "ニコった日"}: ${item.formattedCreatedDate}")
                if (isPassive && item.formattedCommentDate.isNotBlank()) add("投稿: ${item.formattedCommentDate}")
            }
            if (dateParts.isNotEmpty()) {
                HycoText(
                    text = dateParts.joinToString(" • "),
                    fontSize = 11.sp,
                    color = HycoTheme.colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 3.dp)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(HycoTheme.colors.surface.copy(alpha = 0.65f))
                    .padding(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val playVideoAction = resolveNicoruChildClick(isSelectionMode, onPlayVideo)
                val playAtCommentAction = resolveNicoruChildClick(isSelectionMode, onPlayAtCommentTime)
                HycoAsyncImage(
                    url = item.video.thumbnailUrl,
                    contentDescription = item.video.title,
                    modifier = Modifier
                        .width(80.dp)
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(6.dp))
                        .let { m -> if (playVideoAction != null) m.clickable(onClick = playVideoAction) else m }
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    HycoText(
                        text = item.video.title,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = HycoTheme.colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = if (playVideoAction != null) Modifier.clickable(onClick = playVideoAction) else Modifier
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    HycoSurface(
                        shape = RoundedCornerShape(10.dp),
                        color = HycoTheme.colors.primary.copy(alpha = 0.14f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .let { m -> if (playAtCommentAction != null) m.clickable(onClick = playAtCommentAction) else m }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            HycoIcon(HycoIcons.PlayArrow, contentDescription = null, tint = HycoTheme.colors.primary, modifier = Modifier.size(13.dp))
                            Spacer(modifier = Modifier.width(2.dp))
                            HycoText(
                                text = "コメント時間 (${formatDuration(item.commentVposMs)}) から再生",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = HycoTheme.colors.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusPill(text: String, color: Color) {
    HycoSurface(shape = RoundedCornerShape(8.dp), color = color.copy(alpha = 0.14f)) {
        Row(modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            HycoIcon(HycoIcons.Star, contentDescription = null, tint = color, modifier = Modifier.size(11.dp))
            Spacer(modifier = Modifier.width(3.dp))
            HycoText(text = text, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = color)
        }
    }
}
