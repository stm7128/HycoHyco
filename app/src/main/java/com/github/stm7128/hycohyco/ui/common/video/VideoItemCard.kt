package com.github.stm7128.hycohyco.ui.common.video

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.ui.common.HycoAsyncImage
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.LocalAppThemeMode
import com.github.stm7128.hycohyco.ui.designsystem.components.hycoBounceClick
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSurface
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * 動画一覧・検索結果・ランキング・ライブラリ表示用の共通統一動画カード
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoItemCard(
    video: VideoSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    progressFraction: Float? = null,
    progressDurationText: String? = null,
    trailingAction: @Composable (() -> Unit)? = null
) {
    val themeMode = LocalAppThemeMode.current
    val isHyperOs = themeMode == AppThemeMode.HYPER_OS

    val cardCornerRadius = if (isHyperOs) 18.dp else 12.dp
    val thumbnailCornerRadius = if (isHyperOs) 14.dp else 8.dp
    val cardBg = if (isHyperOs) HycoTheme.colors.surfaceContainer else HycoTheme.colors.surface
    val cardBorder = if (isHyperOs) {
        BorderStroke(0.5.dp, HycoTheme.colors.outline.copy(alpha = 0.25f))
    } else {
        BorderStroke(1.dp, HycoTheme.colors.outline.copy(alpha = 0.55f))
    }

    val titleColor = HycoTheme.colors.onSurface
    val subtitleColor = HycoTheme.colors.onSurfaceVariant

    HycoSurface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(cardCornerRadius))
            .hycoBounceClick(onClick = onClick),
        shape = RoundedCornerShape(cardCornerRadius),
        color = cardBg,
        border = cardBorder,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(136.dp)
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(thumbnailCornerRadius))
            ) {
                HycoAsyncImage(
                    url = video.thumbnailUrl,
                    contentDescription = video.title,
                    modifier = Modifier.fillMaxWidth()
                )

                if (video.lengthSeconds > 0) {
                    val badgeShape = if (isHyperOs) RoundedCornerShape(percent = 50) else RoundedCornerShape(4.dp)
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(4.dp)
                            .background(color = HycoTheme.colors.overVideoScrim, shape = badgeShape)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        HycoText(
                            text = video.formattedDuration,
                            color = HycoTheme.colors.overVideoContent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                if (progressFraction != null && progressFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(Color.Black.copy(alpha = 0.5f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progressFraction.coerceIn(0f, 1f))
                                .height(3.dp)
                                .background(Color(0xFFE53935))
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 1.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                HycoText(
                    text = video.title,
                    style = HycoTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 17.sp
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = titleColor,
                    fontSize = 13.5.sp
                )

                if (video.ownerName.isNotBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        HycoIcon(
                            imageVector = HycoIcons.Person,
                            contentDescription = "投稿者",
                            modifier = Modifier.size(12.dp),
                            tint = subtitleColor
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        HycoText(
                            text = video.ownerName,
                            fontSize = 11.sp,
                            color = subtitleColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                FlowRow(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        HycoIcon(
                            imageVector = HycoIcons.PlayArrow,
                            contentDescription = "再生数",
                            modifier = Modifier.size(12.dp),
                            tint = subtitleColor
                        )
                        Spacer(modifier = Modifier.width(1.dp))
                        HycoText(text = video.formattedViewCount, fontSize = 10.5.sp, color = subtitleColor)
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        HycoIcon(
                            imageVector = HycoIcons.Comment,
                            contentDescription = "コメント数",
                            modifier = Modifier.size(11.dp),
                            tint = subtitleColor
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        HycoText(text = video.formattedCommentCount, fontSize = 10.5.sp, color = subtitleColor)
                    }

                    if (video.likeCounter > 0) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            HycoIcon(
                                imageVector = HycoIcons.ThumbUp,
                                contentDescription = "いいね数",
                                modifier = Modifier.size(10.5.dp),
                                tint = subtitleColor
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            HycoText(text = video.formattedLikeCount, fontSize = 10.5.sp, color = subtitleColor)
                        }
                    }

                    if (video.mylistCounter > 0) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            HycoIcon(
                                imageVector = HycoIcons.Bookmark,
                                contentDescription = "マイリスト数",
                                modifier = Modifier.size(10.5.dp),
                                tint = subtitleColor
                            )
                            Spacer(modifier = Modifier.width(1.dp))
                            HycoText(text = video.formattedMylistCount, fontSize = 10.5.sp, color = subtitleColor)
                        }
                    }

                    if (!progressDurationText.isNullOrBlank()) {
                        HycoText(
                            text = progressDurationText,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFFE53935),
                            maxLines = 1,
                            softWrap = false
                        )
                    } else if (video.formattedRelativeTime.isNotBlank()) {
                        HycoText(
                            text = video.formattedRelativeTime,
                            fontSize = 10.sp,
                            color = subtitleColor.copy(alpha = 0.8f),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            trailingAction?.let { action ->
                Spacer(modifier = Modifier.width(4.dp))
                Box(
                    modifier = Modifier.align(Alignment.CenterVertically),
                    contentAlignment = Alignment.Center
                ) {
                    action()
                }
            }
        }
    }
}
