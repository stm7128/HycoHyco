package com.github.stm7128.hycohyco.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSurface
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

private val LIKE_PINK = Color(0xFFFF4081)

enum class FullscreenSidePanelTab {
    OVERVIEW,
    COMMENTS,
    RECOMMENDS
}

@Composable
internal fun SidePanelHeader(
    activeTab: FullscreenSidePanelTab,
    recommendCount: Int,
    commentCount: Int,
    isLiked: Boolean,
    onSelectTab: (FullscreenSidePanelTab) -> Unit,
    onToggleLike: () -> Unit,
    onOpenCommentInput: () -> Unit,
    onClosePanel: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            SidePanelTabChip(
                label = "概要",
                selected = activeTab == FullscreenSidePanelTab.OVERVIEW,
                onClick = { onSelectTab(FullscreenSidePanelTab.OVERVIEW) }
            )
            SidePanelTabChip(
                label = if (commentCount > 0) "コメ ($commentCount)" else "コメ",
                selected = activeTab == FullscreenSidePanelTab.COMMENTS,
                onClick = { onSelectTab(FullscreenSidePanelTab.COMMENTS) }
            )
            SidePanelTabChip(
                label = if (recommendCount > 0) "関連 ($recommendCount)" else "関連",
                selected = activeTab == FullscreenSidePanelTab.RECOMMENDS,
                onClick = { onSelectTab(FullscreenSidePanelTab.RECOMMENDS) }
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            HycoIconButton(onClick = onToggleLike, modifier = Modifier.size(34.dp)) {
                HycoIcon(
                    imageVector = HycoIcons.ThumbUp,
                    contentDescription = "いいね",
                    tint = if (isLiked) LIKE_PINK else Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(18.dp)
                )
            }
            HycoIconButton(onClick = onOpenCommentInput, modifier = Modifier.size(34.dp)) {
                HycoIcon(
                    imageVector = HycoIcons.Edit,
                    contentDescription = "コメント投稿",
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(18.dp)
                )
            }
            HycoIconButton(onClick = onClosePanel, modifier = Modifier.size(34.dp)) {
                HycoIcon(
                    imageVector = HycoIcons.Close,
                    contentDescription = "パネルを閉じる",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun SidePanelTabChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    HycoSurface(
        shape = RoundedCornerShape(50),
        color = if (selected) HycoTheme.colors.primary else Color.White.copy(alpha = 0.1f),
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
    ) {
        HycoText(
            text = label,
            color = Color.White,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}
