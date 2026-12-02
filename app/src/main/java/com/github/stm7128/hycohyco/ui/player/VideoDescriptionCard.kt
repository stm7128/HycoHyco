package com.github.stm7128.hycohyco.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.ContentTreeRelatives
import com.github.stm7128.hycohyco.domain.model.VideoDetail
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard

/**
 * 概要欄カード（動画ID/投稿日時ヘッダー、HTMLパース＆リンク直タップ、展開時の親作品・子作品表示）
 */
@Composable
internal fun DescriptionCard(
    detail: VideoDetail,
    textColor: Color,
    secondaryColor: Color,
    contentTree: ContentTreeRelatives?,
    isContentTreeLoading: Boolean,
    onPlayVideo: (String) -> Unit,
    onSeekTo: (Long) -> Unit,
    onUserClick: (Long) -> Unit,
    onMylistClick: (Long) -> Unit,
    onSeriesClick: (Long) -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenContentTreeMore: (isParents: Boolean) -> Unit,
) {
    var isExpanded by remember(detail.id) { mutableStateOf(false) }
    val linkColor = HycoTheme.colors.primary

    val annotatedDescription = remember(detail.description, linkColor) {
        DescriptionLinkParser.parseDescription(
            rawHtml = detail.description,
            handlers = DescriptionLinkHandlers(
                onPlayVideo = onPlayVideo,
                onSeekTo = onSeekTo,
                onUserClick = onUserClick,
                onMylistClick = onMylistClick,
                onSeriesClick = onSeriesClick,
                onOpenUrl = onOpenUrl
            ),
            linkColor = linkColor
        )
    }

    HycoCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = if (!isExpanded) ({ isExpanded = true }) else null,
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { isExpanded = !isExpanded },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = detail.id,
                        color = linkColor,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    if (detail.registeredAt.isNotBlank()) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = formatRegisteredDate(detail.registeredAt),
                            color = secondaryColor,
                            fontSize = 12.sp,
                        )
                    }
                }

                Icon(
                    imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = if (isExpanded) "折りたたむ" else "展開する",
                    tint = secondaryColor,
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = annotatedDescription,
                color = textColor,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                maxLines = if (isExpanded) Int.MAX_VALUE else 3,
                overflow = TextOverflow.Ellipsis,
            )

            if (isExpanded) {
                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = secondaryColor.copy(alpha = 0.2f))
                Spacer(modifier = Modifier.height(12.dp))
                ContentTreeSection(
                    contentTree = contentTree,
                    isLoading = isContentTreeLoading,
                    textColor = textColor,
                    secondaryColor = secondaryColor,
                    onPlayVideo = onPlayVideo,
                    onOpenUrl = onOpenUrl,
                    onOpenMore = onOpenContentTreeMore
                )
            }
        }
    }
}

/** 投稿日時文字列の簡易フォーマット */
private fun formatRegisteredDate(isoString: String): String {
    return isoString
        .replace("T", " ")
        .substringBefore("+")
        .substringBefore("Z")
        .take(16)
}
