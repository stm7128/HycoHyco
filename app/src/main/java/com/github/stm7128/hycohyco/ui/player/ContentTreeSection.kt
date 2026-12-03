package com.github.stm7128.hycohyco.ui.player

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
import com.github.stm7128.hycohyco.domain.model.ContentTreeItem
import com.github.stm7128.hycohyco.domain.model.ContentTreeRelatives
import com.github.stm7128.hycohyco.ui.common.HycoAsyncImage
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoProgressIndicator
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText

private const val PREVIEW_ITEM_LIMIT = 4

/**
 * 概要欄展開時に表示する「親作品・子作品（コンテンツツリー）」セクション
 */
@Composable
internal fun ContentTreeSection(
    contentTree: ContentTreeRelatives?,
    isLoading: Boolean,
    textColor: Color,
    secondaryColor: Color,
    onPlayVideo: (String) -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenMore: (isParents: Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        HycoText(
            text = "親作品・子作品",
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Bold,
            color = textColor
        )
        Spacer(modifier = Modifier.height(8.dp))

        when {
            isLoading && contentTree == null -> {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HycoProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    HycoText("コンテンツツリーを読み込み中...", fontSize = 12.sp, color = secondaryColor)
                }
            }

            contentTree == null || (contentTree.parentsTotal == 0 && contentTree.childrenTotal == 0 &&
                contentTree.parents.isEmpty() && contentTree.children.isEmpty()) -> {
                HycoText(
                    text = "登録されている親作品・子作品はありません",
                    fontSize = 12.sp,
                    color = secondaryColor
                )
            }

            else -> {
                val handleItemClick: (ContentTreeItem) -> Unit = { item ->
                    if (item.isPlayableVideo) {
                        onPlayVideo(item.globalId)
                    } else if (item.preferredExternalUrl.isNotBlank()) {
                        onOpenUrl(item.preferredExternalUrl)
                    }
                }

                if (contentTree.parentsTotal > 0 || contentTree.parents.isNotEmpty()) {
                    ContentTreeBucketBlock(
                        headerTitle = "この動画が親として登録している作品 (${contentTree.parentsTotal})",
                        items = contentTree.parents.take(PREVIEW_ITEM_LIMIT),
                        textColor = textColor,
                        secondaryColor = secondaryColor,
                        onItemClick = handleItemClick,
                        onMoreClick = { onOpenMore(true) }
                    )
                }

                if (contentTree.parentsTotal > 0 && contentTree.childrenTotal > 0) {
                    Spacer(modifier = Modifier.height(10.dp))
                }

                if (contentTree.childrenTotal > 0 || contentTree.children.isNotEmpty()) {
                    ContentTreeBucketBlock(
                        headerTitle = "この動画から生まれた作品 (${contentTree.childrenTotal})",
                        items = contentTree.children.take(PREVIEW_ITEM_LIMIT),
                        textColor = textColor,
                        secondaryColor = secondaryColor,
                        onItemClick = handleItemClick,
                        onMoreClick = { onOpenMore(false) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ContentTreeBucketBlock(
    headerTitle: String,
    items: List<ContentTreeItem>,
    textColor: Color,
    secondaryColor: Color,
    onItemClick: (ContentTreeItem) -> Unit,
    onMoreClick: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            HycoText(
                text = headerTitle,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = secondaryColor,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            HycoTextButton(
                text = "もっと見る",
                onClick = onMoreClick
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items.forEach { item ->
                ContentTreeItemRow(
                    item = item,
                    textColor = textColor,
                    secondaryColor = secondaryColor,
                    onClick = { onItemClick(item) }
                )
            }
        }
    }
}

@Composable
internal fun ContentTreeItemRow(
    item: ContentTreeItem,
    textColor: Color,
    secondaryColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(width = 72.dp, height = 40.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(HycoTheme.colors.surfaceContainer),
            contentAlignment = Alignment.Center
        ) {
            if (item.thumbnailUrl.isNotBlank()) {
                HycoAsyncImage(
                    url = item.thumbnailUrl,
                    contentDescription = item.title,
                    modifier = Modifier.matchParentSize()
                )
            } else {
                HycoText(
                    text = item.kindLabel,
                    fontSize = 10.sp,
                    color = secondaryColor
                )
            }
        }

        Spacer(modifier = Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
            HycoText(
                text = item.title,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
                color = textColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 16.sp
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                HycoText(
                    text = item.kindLabel,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (item.isPlayableVideo) HycoTheme.colors.primary else secondaryColor,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(
                            if (item.isPlayableVideo) HycoTheme.colors.primary.copy(alpha = 0.14f)
                            else secondaryColor.copy(alpha = 0.14f)
                        )
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                )
                HycoText(
                    text = item.globalId,
                    fontSize = 10.5.sp,
                    color = secondaryColor,
                    maxLines = 1
                )
            }
        }
    }
}
