package com.github.stm7128.hycohyco.ui.guide

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons
import kotlin.math.roundToInt

/**
 * デモ 4：再生キュー（再生中 A のまま C を「次に再生へ移動」し A → C → B にする）。
 */
@Composable
internal fun GuideQueueDemo(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val frame = computeQueueDemoFrame(progress)
    val colors = HycoTheme.colors
    val stepDp = 36f

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(126.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.surface)
                .padding(horizontal = 10.dp, vertical = 10.dp),
        ) {
            QueueDemoRow(
                label = "動画 A（再生中）",
                isCurrent = true,
                highlightAction = false,
                lifted = false,
                modifier = Modifier.offset { IntOffset(0, 0) },
            )
            QueueDemoRow(
                label = "動画 B",
                isCurrent = false,
                highlightAction = false,
                lifted = false,
                modifier = Modifier.offset { IntOffset(0, (frame.rowBSlot * stepDp.dp.toPx()).roundToInt()) },
            )
            QueueDemoRow(
                label = "動画 C",
                isCurrent = false,
                highlightAction = frame.highlightNextButton > 0.2f,
                lifted = frame.itemCLift > 0.1f,
                modifier = Modifier
                    .offset { IntOffset(0, (frame.rowCSlot * stepDp.dp.toPx()).roundToInt()) }
                    .zIndex(if (frame.itemCLift > 0.1f) 2f else 0f),
            )

            GuideFingerOverlay(
                xFraction = frame.fingerX,
                yFraction = frame.fingerY,
                visible = frame.fingerVisible,
                isPressing = frame.isPressing,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HycoText(frame.statusLabel, fontSize = 10.sp, color = colors.onSurfaceVariant)
            GuideStatusPill(
                text = if (frame.isReordered) "A → C → B" else "A → B → C",
                highlighted = frame.isReordered,
            )
        }
    }
}

@Composable
private fun QueueDemoRow(
    label: String,
    isCurrent: Boolean,
    highlightAction: Boolean,
    lifted: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = HycoTheme.colors
    val bg = when {
        isCurrent -> colors.primary.copy(alpha = 0.14f)
        lifted -> colors.primary.copy(alpha = 0.18f)
        else -> colors.surfaceContainer
    }
    val border = when {
        isCurrent || lifted -> colors.primary
        else -> colors.outline.copy(alpha = 0.35f)
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(30.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(bg)
            .border(if (lifted || isCurrent) 1.5.dp else 1.dp, border, RoundedCornerShape(7.dp))
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        HycoIcon(
            imageVector = if (isCurrent) HycoIcons.PlayArrow else HycoIcons.QueueMusic,
            contentDescription = null,
            tint = if (isCurrent || lifted) colors.primary else colors.onSurfaceVariant,
            modifier = Modifier.size(15.dp),
        )
        HycoText(
            text = label,
            fontSize = 11.sp,
            fontWeight = if (isCurrent || lifted) FontWeight.Bold else FontWeight.Medium,
            color = if (isCurrent || lifted) colors.primary else colors.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (!isCurrent) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(5.dp))
                    .background(if (highlightAction) colors.primary else colors.surface)
                    .padding(horizontal = 5.dp, vertical = 2.dp),
            ) {
                HycoIcon(
                    imageVector = HycoIcons.QueuePlayNext,
                    contentDescription = null,
                    tint = if (highlightAction) colors.onPrimary else colors.onSurfaceVariant,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
    }
}

/**
 * デモ 5：オフライン保存（操作例であり実ダウンロードではない）。
 */
@Composable
internal fun GuideOfflineDemo(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val frame = computeOfflineDemoFrame(progress)
    val colors = HycoTheme.colors

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(132.dp)
                .clip(RoundedCornerShape(10.dp)),
        ) {
            GuideMiniVideoArt(commentScrollFraction = (progress * 0.5f) % 1f)

            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp)
                    .size(26.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (frame.menuVisible) colors.primary else colors.overVideoScrim.copy(alpha = 0.72f)),
                contentAlignment = Alignment.Center,
            ) {
                HycoIcon(
                    imageVector = HycoIcons.Settings,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(15.dp),
                )
            }

            if (frame.menuVisible) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(9.dp))
                        .background(colors.surface)
                        .border(1.5.dp, colors.primary, RoundedCornerShape(9.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        HycoIcon(HycoIcons.Download, contentDescription = null, tint = colors.primary, modifier = Modifier.size(16.dp))
                        HycoText("オフライン保存（例）", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = colors.onSurface)
                    }
                }
            }

            if (frame.progressVisible) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth(0.78f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.surface.copy(alpha = 0.96f))
                        .border(1.dp, if (frame.isCompleted) colors.primary else colors.outline, RoundedCornerShape(10.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        HycoText(
                            text = if (frame.isCompleted) "保存完了（操作例）" else "保存中（操作例）",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (frame.isCompleted) colors.primary else colors.onSurface,
                        )
                        if (frame.isCompleted) {
                            HycoIcon(HycoIcons.DownloadDone, contentDescription = null, tint = colors.primary, modifier = Modifier.size(15.dp))
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(colors.surfaceContainer),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(frame.downloadFraction.coerceIn(0.02f, 1f))
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(3.dp))
                                .background(colors.primary),
                        )
                    }
                }
            }

            GuideFingerOverlay(
                xFraction = frame.fingerX,
                yFraction = frame.fingerY,
                visible = frame.fingerVisible,
                isPressing = frame.isPressing,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HycoText(frame.statusLabel, fontSize = 10.sp, color = colors.onSurfaceVariant)
            GuideStatusPill(
                text = "ライブラリ ＞ ダウンロード",
                highlighted = frame.destinationHighlight > 0.3f,
            )
        }
    }
}
