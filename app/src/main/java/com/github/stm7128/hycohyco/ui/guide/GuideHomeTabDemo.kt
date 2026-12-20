package com.github.stm7128.hycohyco.ui.guide

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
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

private val HOME_DEMO_TITLES = listOf("おすすめ", "ランキング", "フォロー新着", "ショート")
private const val HOME_ROW_HEIGHT_DP = 28f
private const val HOME_ROW_GAP_DP = 4f
private const val HOME_ROW_STEP_DP = HOME_ROW_HEIGHT_DP + HOME_ROW_GAP_DP

/**
 * デモ 1：ホームのタブ編集（ドラッグ並べ替え → 保存）。
 */
@Composable
internal fun GuideHomeTabDemo(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val frame = computeHomeTabDemoFrame(progress)
    val colors = HycoTheme.colors

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(172.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(colors.surface)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            HOME_DEMO_TITLES.forEachIndexed { index, title ->
                val isRanking = index == 1
                val slotOffset = frame.rowOffsets[index]
                val lift = if (isRanking) frame.rankingLift else 0f
                val elevationDp = (lift * 6f).dp
                val borderColor = if (isRanking && lift > 0.05f) {
                    colors.primary
                } else {
                    colors.outline.copy(alpha = 0.4f)
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(HOME_ROW_HEIGHT_DP.dp)
                        .offset {
                            IntOffset(
                                x = 0,
                                y = (slotOffset * HOME_ROW_STEP_DP.dp.toPx()).roundToInt(),
                            )
                        }
                        .zIndex(if (isRanking && lift > 0.05f) 2f else 0f)
                        .graphicsLayer {
                            scaleX = 1f + lift * 0.03f
                            scaleY = 1f + lift * 0.03f
                        }
                        .shadow(elevation = elevationDp, shape = RoundedCornerShape(7.dp))
                        .clip(RoundedCornerShape(7.dp))
                        .background(
                            if (isRanking && lift > 0.05f) colors.primary.copy(alpha = 0.14f)
                            else colors.surfaceContainer
                        )
                        .border(if (isRanking && lift > 0.05f) 1.5.dp else 1.dp, borderColor, RoundedCornerShape(7.dp))
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        HycoIcon(
                            imageVector = HycoIcons.DragHandle,
                            contentDescription = null,
                            tint = if (isRanking && lift > 0.05f) colors.primary else colors.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                        HycoText(
                            text = title,
                            fontSize = 11.sp,
                            fontWeight = if (isRanking) FontWeight.Bold else FontWeight.Medium,
                            color = if (isRanking && lift > 0.05f) colors.primary else colors.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            modifier = Modifier
                                .size(width = 22.dp, height = 12.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(colors.primary.copy(alpha = 0.65f)),
                        )
                    }
                }
            }

            // 下部フッター（操作状況・保存ボタン例）
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                HycoText(
                    text = frame.statusLabel,
                    fontSize = 10.sp,
                    color = colors.onSurfaceVariant,
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (frame.saveHighlight > 0.2f) colors.primary
                            else colors.primary.copy(alpha = 0.18f)
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        if (frame.isSaved) {
                            HycoIcon(
                                imageVector = HycoIcons.Check,
                                contentDescription = null,
                                tint = colors.onPrimary,
                                modifier = Modifier.size(12.dp),
                            )
                        }
                        HycoText(
                            text = if (frame.isSaved) "保存済" else "保存",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (frame.saveHighlight > 0.2f) colors.onPrimary else colors.primary,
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
    }
}
