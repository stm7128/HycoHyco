package com.github.stm7128.hycohyco.ui.common.video

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.ui.common.HycoAsyncImage
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * [VideoItemCard] 用のサムネイル領域（再生時間バッジ・視聴進捗バー・選択チェック表示）。
 */
@Composable
internal fun VideoItemThumbnail(
    video: VideoSummary,
    progressFraction: Float?,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val thumbnailCornerRadius = 10.dp
    Box(
        modifier = modifier
            .width(136.dp)
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(thumbnailCornerRadius)),
    ) {
        HycoAsyncImage(
            url = video.thumbnailUrl,
            contentDescription = video.title,
            modifier = Modifier.fillMaxWidth(),
        )

        if (isSelectionMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(
                        if (isSelected) HycoTheme.colors.primary else Color.Black.copy(alpha = 0.55f),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (isSelected) {
                    HycoIcon(
                        imageVector = HycoIcons.Check,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }

        if (video.lengthSeconds > 0) {
            val badgeShape = RoundedCornerShape(6.dp)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
                    .background(color = HycoTheme.colors.overVideoScrim, shape = badgeShape)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                HycoText(
                    text = video.formattedDuration,
                    color = HycoTheme.colors.overVideoContent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        if (progressFraction != null && progressFraction > 0f) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(Color.Black.copy(alpha = 0.5f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progressFraction.coerceIn(0f, 1f))
                        .height(3.dp)
                        .background(Color(0xFFE53935)),
                )
            }
        }
    }
}
