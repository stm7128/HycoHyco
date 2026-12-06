package com.github.stm7128.hycohyco.ui.common

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoProgressIndicator
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSurface
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * 視聴画面投稿者カード・ユーザー詳細画面共通のフォロー / フォロー中トグルボタン。
 */
@Composable
fun HycoFollowButton(
    isFollowed: Boolean,
    isSubmitting: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val buttonBackground = if (isFollowed) {
        HycoTheme.colors.background
    } else {
        HycoTheme.colors.primary
    }
    val contentColor = if (isFollowed) {
        HycoTheme.colors.onSurface
    } else {
        HycoTheme.colors.onPrimary
    }
    val border = if (isFollowed) {
        BorderStroke(1.dp, HycoTheme.colors.outline.copy(alpha = 0.7f))
    } else {
        null
    }

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .clickable(enabled = !isSubmitting, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        HycoSurface(
            shape = RoundedCornerShape(20.dp),
            color = buttonBackground,
            contentColor = contentColor,
            border = border,
            shadowElevation = if (isFollowed) 0.dp else 1.dp,
            modifier = Modifier
                .animateContentSize()
                .height(34.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
            when {
                isSubmitting -> {
                    HycoProgressIndicator(
                        color = contentColor,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                isFollowed -> {
                    HycoIcon(
                        imageVector = HycoIcons.Check,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                }
                else -> {
                    HycoIcon(
                        imageVector = HycoIcons.Add,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                }
            }

            HycoText(
                text = if (isFollowed) "フォロー中" else "フォロー",
                color = contentColor,
                fontSize = 13.sp,
                fontWeight = if (isFollowed) FontWeight.Medium else FontWeight.Bold
            )
            }
        }
    }
}
