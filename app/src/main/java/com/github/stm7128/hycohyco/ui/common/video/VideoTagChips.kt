package com.github.stm7128.hycohyco.ui.common.video

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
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
import com.github.stm7128.hycohyco.domain.model.VideoTag
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSurface
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun VideoTagChip(
    tag: VideoTag,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onNicodicClick: () -> Unit
) {
    val colors = HycoTheme.colors
    val shape = RoundedCornerShape(12.dp)
    val bgColor = if (tag.isLocked) colors.primary.copy(alpha = 0.11f) else colors.surfaceContainer
    val borderColor = if (tag.isLocked) {
        colors.primary.copy(alpha = 0.45f)
    } else {
        colors.outline.copy(alpha = 0.45f)
    }

    HycoSurface(
        shape = shape,
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .heightIn(min = 36.dp)
            .clip(shape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (tag.isLocked) {
                HycoIcon(
                    imageVector = HycoIcons.Lock,
                    contentDescription = "ロックタグ",
                    tint = colors.primary,
                    modifier = Modifier.size(12.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
            }

            HycoText(
                text = tag.name,
                fontSize = 12.sp,
                fontWeight = if (tag.isLocked) FontWeight.SemiBold else FontWeight.Normal,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (tag.isNicodicArticleExists) {
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color(0xFFB7282E))
                        .clickable(onClick = onNicodicClick)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    HycoText(
                        text = "百",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        lineHeight = 12.sp
                    )
                }
            }
        }
    }
}

@Composable
internal fun AddTagChip(
    enabled: Boolean,
    onClick: () -> Unit
) {
    val colors = HycoTheme.colors
    val shape = RoundedCornerShape(12.dp)

    HycoSurface(
        shape = shape,
        color = Color.Transparent,
        border = BorderStroke(1.dp, colors.primary.copy(alpha = if (enabled) 0.65f else 0.3f)),
        modifier = Modifier
            .heightIn(min = 36.dp)
            .clip(shape)
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HycoIcon(
                imageVector = HycoIcons.Add,
                contentDescription = "タグを追加",
                tint = colors.primary,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(3.dp))
            HycoText(
                text = "タグ追加",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.primary
            )
        }
    }
}
