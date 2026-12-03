package com.github.stm7128.hycohyco.ui.shorts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoModalBottomSheet
import com.github.stm7128.hycohyco.ui.player.CommentRowItem
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoHorizontalDivider
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSurface
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * ショートプレイヤー用のコメント一覧＆投稿トリガーボトムシート
 */
@Composable
fun ShortsCommentSheet(
    visible: Boolean,
    comments: List<CommentItem>,
    onDismiss: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleNicoru: (CommentItem) -> Unit,
    onOpenCommentInput: () -> Unit,
    modifier: Modifier = Modifier,
    onDismissFinished: () -> Unit = {}
) {
    val colors = HycoTheme.colors

    HycoModalBottomSheet(
        visible = visible,
        onDismissRequest = onDismiss,
        onDismissFinished = onDismissFinished,
        allowPartialExpand = true,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                HycoText(
                    text = "コメント (${comments.size})",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface
                )
                HycoIconButton(onClick = onDismiss) {
                    HycoIcon(
                        imageVector = HycoIcons.Close,
                        contentDescription = "閉じる",
                        tint = colors.onSurfaceVariant
                    )
                }
            }

            HycoHorizontalDivider(color = colors.onSurfaceVariant.copy(alpha = 0.15f))

            if (comments.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    HycoText(
                        text = "コメントはまだありません",
                        color = colors.onSurfaceVariant,
                        fontSize = 13.sp
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    items(comments, key = { it.id }) { comment ->
                        CommentRowItem(
                            comment = comment,
                            onSeekTo = { vpos ->
                                onSeekTo(vpos)
                                onDismiss()
                            },
                            onLongClick = {},
                            onToggleNicoru = onToggleNicoru,
                            textColor = colors.onSurface,
                            secondaryColor = colors.onSurfaceVariant
                        )
                    }
                }
            }

            HycoHorizontalDivider(color = colors.onSurfaceVariant.copy(alpha = 0.15f))
            Spacer(modifier = Modifier.height(8.dp))

            // 下部コメント投稿バー
            HycoSurface(
                color = colors.surfaceContainer,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .clickable(onClick = onOpenCommentInput)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    HycoText(
                        text = "コメントを追加...",
                        color = colors.onSurfaceVariant,
                        fontSize = 14.sp
                    )
                    HycoIcon(
                        imageVector = HycoIcons.Send,
                        contentDescription = "投稿",
                        tint = colors.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
