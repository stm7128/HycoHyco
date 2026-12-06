package com.github.stm7128.hycohyco.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.VideoDetail
import com.github.stm7128.hycohyco.ui.common.HycoAsyncImage
import com.github.stm7128.hycohyco.ui.common.HycoFollowButton
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoCard
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * 視聴画面の投稿者カード（アイコン・ニックネーム・ユーザーID・フォローボタン）
 */
@Composable
fun VideoOwnerCard(
    detail: VideoDetail,
    isFollowed: Boolean,
    isFollowSubmitting: Boolean,
    onToggleFollow: () -> Unit,
    onOwnerClick: (Long, String) -> Unit,
    textColor: Color,
    secondaryColor: Color,
    modifier: Modifier = Modifier,
    isSelfUser: Boolean = false
) {
    HycoCard(
        modifier = modifier.fillMaxWidth(),
        onClick = {
            if (detail.ownerId > 0L) {
                onOwnerClick(detail.ownerId, detail.ownerName)
            }
        }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 投稿者アイコン
            if (detail.ownerIconUrl.isNotBlank()) {
                HycoAsyncImage(
                    url = detail.ownerIconUrl,
                    contentDescription = "投稿者アイコン",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(HycoTheme.colors.primary.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    HycoIcon(
                        imageVector = HycoIcons.AccountCircle,
                        contentDescription = "投稿者",
                        tint = HycoTheme.colors.primary,
                        modifier = Modifier.size(32.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            // ニックネーム & ユーザーID
            Column(
                modifier = Modifier.weight(1f)
            ) {
                HycoText(
                    text = detail.ownerName,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = textColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (detail.ownerId > 0L) {
                    HycoText(
                        text = "ユーザーID: ${detail.ownerId}",
                        fontSize = 12.sp,
                        color = secondaryColor,
                        maxLines = 1
                    )
                }
            }

            // 右側フォローボタン（自投稿以外 かつ ownerId が存在する場合のみ表示）
            if (detail.ownerId > 0L && !isSelfUser) {
                Spacer(modifier = Modifier.width(8.dp))
                HycoFollowButton(
                    isFollowed = isFollowed,
                    isSubmitting = isFollowSubmitting,
                    onClick = onToggleFollow
                )
            }
        }
    }
}
