package com.github.stm7128.hycohyco.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoProgressIndicator
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSurface
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * コメント一覧のヘッダーバー
 *
 * コメント件数、自動スクロール（動画時間追従）ON/OFF トグル、弾幕・NG設定開閉ボタンを含む。
 */
@Composable
fun CommentListHeader(
    commentCount: Int,
    isLoading: Boolean,
    isSettingsExpanded: Boolean,
    isAutoScrollEnabled: Boolean,
    onToggleSettings: () -> Unit,
    onToggleAutoScroll: () -> Unit,
    textColor: Color,
    secondaryColor: Color,
    modifier: Modifier = Modifier,
    isPastLogActive: Boolean = false,
    onOpenPastLogPicker: () -> Unit = {},
    canFollow: Boolean = true,
    isSearchActive: Boolean = false,
    onToggleSearch: () -> Unit = {},
) {
    val arrowRotation by animateFloatAsState(
        targetValue = if (isSettingsExpanded) 180f else 0f,
        label = "ArrowRotation"
    )

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 1. 左側: コメント件数（タップで設定開閉）
        Row(
            modifier = Modifier
                .weight(1f)
                .clickable { onToggleSettings() }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HycoIcon(
                imageVector = HycoIcons.Comment,
                contentDescription = null,
                tint = HycoTheme.colors.primary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            HycoText(
                text = "コメント (${commentCount}件)",
                color = textColor,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (isLoading) {
                Spacer(modifier = Modifier.width(8.dp))
                HycoProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp
                )
            }
        }

        // 2. 右側: 過去ログボタン & 自動スクロールトグル & 弾幕・NG設定トグル
        Row(verticalAlignment = Alignment.CenterVertically) {
            val pastLogAccent = HycoTheme.colors.warningAccent
            // 過去ログ日時選択ボタン
            HycoSurface(
                shape = RoundedCornerShape(12.dp),
                color = if (isPastLogActive) pastLogAccent.copy(alpha = 0.16f) else Color.Transparent,
                modifier = Modifier.clickable { onOpenPastLogPicker() }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HycoIcon(
                        imageVector = HycoIcons.History,
                        contentDescription = "過去ログを表示",
                        tint = if (isPastLogActive) pastLogAccent else secondaryColor.copy(alpha = 0.7f),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    HycoText(
                        text = "過去ログ",
                        color = if (isPastLogActive) pastLogAccent else secondaryColor.copy(alpha = 0.7f),
                        fontSize = 11.sp,
                        fontWeight = if (isPastLogActive) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }

            if (canFollow) {
                Spacer(modifier = Modifier.width(6.dp))

                // 自動スクロール（動画時間追従）トグルボタン
                HycoSurface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isAutoScrollEnabled) HycoTheme.colors.primary.copy(alpha = 0.12f) else Color.Transparent,
                    modifier = Modifier.clickable { onToggleAutoScroll() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HycoIcon(
                            imageVector = if (isAutoScrollEnabled) HycoIcons.Sync else HycoIcons.SyncDisabled,
                            contentDescription = if (isAutoScrollEnabled) "自動追従中" else "自動追従オフ",
                            tint = if (isAutoScrollEnabled) HycoTheme.colors.primary else secondaryColor.copy(alpha = 0.6f),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        HycoText(
                            text = "追従",
                            color = if (isAutoScrollEnabled) HycoTheme.colors.primary else secondaryColor.copy(alpha = 0.6f),
                            fontSize = 11.sp,
                            fontWeight = if (isAutoScrollEnabled) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            HycoIconButton(onClick = onToggleSearch, modifier = Modifier.size(28.dp)) {
                HycoIcon(
                    imageVector = HycoIcons.Search,
                    contentDescription = "コメントを検索",
                    tint = if (isSearchActive) HycoTheme.colors.primary else secondaryColor,
                    modifier = Modifier.size(18.dp)
                )
            }

            // 弾幕・NG設定開閉ボタン
            HycoIconButton(
                onClick = onToggleSettings,
                modifier = Modifier.size(28.dp)
            ) {
                HycoIcon(
                    imageVector = HycoIcons.Tune,
                    contentDescription = "弾幕・NG設定",
                    tint = if (isSettingsExpanded) HycoTheme.colors.primary else secondaryColor,
                    modifier = Modifier.size(18.dp)
                )
            }

            HycoIcon(
                imageVector = HycoIcons.KeyboardArrowDown,
                contentDescription = null,
                tint = secondaryColor,
                modifier = Modifier
                    .size(20.dp)
                    .rotate(arrowRotation)
                    .clickable { onToggleSettings() }
            )
        }
    }
}

@Composable
internal fun CommentListFollowPill(visible: Boolean, modifier: Modifier, onResume: () -> Unit) {
    AnimatedVisibility(visible = visible, modifier = modifier) {
        val colors = HycoTheme.colors
        HycoSurface(
            shape = RoundedCornerShape(16.dp),
            color = colors.primary,
            shadowElevation = 4.dp,
            modifier = Modifier.clickable(onClick = onResume)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HycoIcon(HycoIcons.ArrowDownward, contentDescription = null, tint = colors.onPrimary, modifier = Modifier.size(14.dp))
                HycoText("再生位置へ追従", color = colors.onPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
