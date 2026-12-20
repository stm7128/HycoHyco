package com.github.stm7128.hycohyco.ui.guide

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * デモ 2：再生中の動画長押し 2 倍速（元の速度 1.25× へ復帰する例）。
 */
@Composable
internal fun GuideLongPressDemo(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val frame = computeLongPressDemoFrame(progress)
    val colors = HycoTheme.colors

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(126.dp)
                .clip(RoundedCornerShape(10.dp)),
        ) {
            GuideMiniVideoArt(
                commentScrollFraction = if (frame.isSpeed2x) (progress * 1.9f) % 1f else (progress * 0.9f) % 1f,
            )

            // 上部ピル HUD（実アプリ M32 準拠）
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 8.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        if (frame.isSpeed2x) colors.primary else colors.overVideoScrim.copy(alpha = 0.78f)
                    )
                    .border(
                        width = if (frame.isSpeed2x) 1.5.dp else 1.dp,
                        color = if (frame.isSpeed2x) colors.onPrimary.copy(alpha = 0.9f) else Color.White.copy(alpha = 0.28f),
                        shape = RoundedCornerShape(999.dp),
                    )
                    .padding(horizontal = 10.dp, vertical = 3.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (frame.isSpeed2x) {
                        HycoIcon(
                            imageVector = HycoIcons.FastForward,
                            contentDescription = null,
                            tint = colors.onPrimary,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                    HycoText(
                        text = frame.displayedSpeed,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (frame.isSpeed2x) colors.onPrimary else Color.White,
                    )
                }
            }

            GuideFingerOverlay(
                xFraction = frame.fingerX,
                yFraction = frame.fingerY,
                visible = frame.fingerVisible,
                isPressing = frame.isHolding,
                rippleFraction = frame.rippleFraction,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HycoText(frame.statusLabel, fontSize = 10.sp, color = colors.onSurfaceVariant)
            GuideStatusPill(
                text = if (frame.isSpeed2x) "一時 2×" else "元 1.25×",
                highlighted = frame.isSpeed2x,
            )
        }
    }
}

/**
 * デモ 3：中央上下スワイプによる全画面切替 ＋ 左右音量・輝度補足図（モード連動）。
 */
@Composable
internal fun GuideFullscreenDemo(
    progress: Float,
    gestureMode: PlayerGestureMode?,
    modifier: Modifier = Modifier,
) {
    val frame = computeFullscreenDemoFrame(progress)
    val colors = HycoTheme.colors
    val heightFraction = 0.56f + frame.expansionFraction * 0.44f
    val widthFraction = 0.68f + frame.expansionFraction * 0.32f

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(132.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.surface)
                .padding(6.dp),
            contentAlignment = Alignment.Center,
        ) {
            // 動画エリア（通常サイズから全画面相当へ拡大）
            Box(
                modifier = Modifier
                    .fillMaxWidth(widthFraction)
                    .fillMaxHeight(heightFraction)
                    .clip(RoundedCornerShape(8.dp))
                    .border(
                        width = if (frame.expansionFraction > 0.7f) 1.5.dp else 1.dp,
                        color = if (frame.expansionFraction > 0.7f) colors.primary else colors.outline.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(8.dp),
                    ),
            ) {
                GuideMiniVideoArt(commentScrollFraction = (progress * 0.7f) % 1f)

                // 中央 30%〜70% 操作帯のガイド表示
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth(0.40f)
                        .fillMaxHeight()
                        .background(colors.primary.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    val arrowIcon = when {
                        frame.swipeDirection < 0 -> HycoIcons.KeyboardArrowUp
                        frame.swipeDirection > 0 -> HycoIcons.KeyboardArrowDown
                        frame.expansionFraction > 0.5f -> HycoIcons.FullscreenExit
                        else -> HycoIcons.Fullscreen
                    }
                    HycoIcon(
                        imageVector = arrowIcon,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }

            GuideFingerOverlay(
                xFraction = frame.fingerX,
                yFraction = frame.fingerY,
                visible = frame.fingerVisible,
                isPressing = frame.isPressing,
            )
        }

        // 状況テキスト
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HycoText(frame.statusLabel, fontSize = 10.sp, color = colors.onSurfaceVariant)
            GuideStatusPill(
                text = if (frame.expansionFraction > 0.5f) "全画面" else "通常",
                highlighted = frame.expansionFraction > 0.5f,
            )
        }

        // 音量・輝度補足図（PlayerGestureMode 連動）
        val modeLabel = when (gestureMode) {
            PlayerGestureMode.ALWAYS -> "常に有効"
            PlayerGestureMode.FULLSCREEN_ONLY -> "全画面のみ"
            PlayerGestureMode.DISABLED -> "無効"
            null -> "設定に連動"
        }
        val isActiveTint = gestureMode != PlayerGestureMode.DISABLED
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(colors.surface)
                .border(1.dp, colors.outline.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                HycoIcon(
                    HycoIcons.BrightnessHigh,
                    contentDescription = null,
                    tint = if (isActiveTint) colors.primary else colors.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
                HycoText("左：輝度", fontSize = 10.sp, color = colors.onSurface)
            }
            GuideStatusPill(text = modeLabel, highlighted = gestureMode == PlayerGestureMode.ALWAYS)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                HycoText("右：音量", fontSize = 10.sp, color = colors.onSurface)
                HycoIcon(
                    HycoIcons.VolumeUp,
                    contentDescription = null,
                    tint = if (isActiveTint) colors.primary else colors.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}
