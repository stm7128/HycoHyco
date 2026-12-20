package com.github.stm7128.hycohyco.ui.guide

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons
import kotlin.math.roundToInt

/**
 * デモ 6：設定検索（本物の TextField や IME を一切使わない表示文字列デモ）。
 */
@Composable
internal fun GuideSettingsSearchDemo(
    progress: Float,
    modifier: Modifier = Modifier,
) {
    val frame = computeSettingsSearchDemoFrame(progress)
    val colors = HycoTheme.colors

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
                .padding(10.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.surfaceContainer)
                        .border(
                            width = if (frame.showSearchSheet) 1.5.dp else 1.dp,
                            color = if (frame.showSearchSheet) colors.primary else colors.outline.copy(alpha = 0.4f),
                            shape = RoundedCornerShape(8.dp),
                        )
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    HycoIcon(HycoIcons.Search, contentDescription = null, tint = colors.primary, modifier = Modifier.size(14.dp))
                    HycoText(
                        text = frame.queryText.ifEmpty { "設定を検索" },
                        fontSize = 11.sp,
                        fontWeight = if (frame.queryText.isNotEmpty()) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (frame.queryText.isNotEmpty()) colors.onSurface else colors.onSurfaceVariant,
                    )
                }

                if (frame.showSearchSheet) {
                    if (frame.resultVisible) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.primary.copy(alpha = 0.14f))
                                .border(1.dp, colors.primary, RoundedCornerShape(8.dp))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            HycoText("モバイルデータ通信時の画質", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = colors.primary)
                            HycoIcon(HycoIcons.ArrowForwardIos, contentDescription = null, tint = colors.primary, modifier = Modifier.size(12.dp))
                        }
                    } else {
                        HycoText("キーワードを入力（表示例）", fontSize = 10.sp, color = colors.onSurfaceVariant, modifier = Modifier.padding(4.dp))
                    }
                } else {
                    val shiftDp = (-frame.scrollFraction * 20f).dp
                    Column(
                        modifier = Modifier.offset { IntOffset(0, shiftDp.toPx().roundToInt()) },
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        FakeSettingRow("Wi-Fi 接続時の画質", highlighted = false)
                        FakeSettingRow(
                            title = "モバイルデータ通信時の画質",
                            highlighted = frame.targetHighlight > 0.2f,
                        )
                        FakeSettingRow("自動再生", highlighted = false)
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
            if (frame.unchangedBadgeVisible) {
                GuideStatusPill(text = "値は変わりません", highlighted = true)
            }
        }
    }
}

@Composable
private fun FakeSettingRow(
    title: String,
    highlighted: Boolean,
) {
    val colors = HycoTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(7.dp))
            .background(if (highlighted) colors.primary.copy(alpha = 0.16f) else colors.surfaceContainer)
            .border(
                width = if (highlighted) 1.5.dp else 1.dp,
                color = if (highlighted) colors.primary else colors.outline.copy(alpha = 0.3f),
                shape = RoundedCornerShape(7.dp),
            )
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        HycoText(
            text = title,
            fontSize = 10.sp,
            fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Normal,
            color = if (highlighted) colors.primary else colors.onSurface,
        )
        HycoText("360p", fontSize = 10.sp, color = colors.onSurfaceVariant)
    }
}
