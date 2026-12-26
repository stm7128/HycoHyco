package com.github.stm7128.hycohyco.ui.player

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.CommentNgFilter
import com.github.stm7128.hycohyco.player.model.durationMs
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSurface
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * [PlayerUiState] のコメントと動画長から盛り上がりピーク一覧を算出する。
 */
@Composable
internal fun rememberPlayerHighlightPeaks(uiState: PlayerUiState): List<DanmakuHighlightPeak> {
    val totalMs = (uiState.videoDetail?.durationSeconds ?: 0L) * 1000L
    val effectiveDurationMs = if (uiState.playbackState.durationMs > 0L) {
        uiState.playbackState.durationMs
    } else {
        totalMs
    }
    val filteredComments = remember(uiState.comments, uiState.ngConfig) {
        CommentNgFilter.filter(uiState.comments, uiState.ngConfig)
    }
    val heatmapDensity = remember(filteredComments, effectiveDurationMs) {
        DanmakuHeatmapHelper.calculateHeatmapDensity(filteredComments, effectiveDurationMs)
    }
    return remember(heatmapDensity, effectiveDurationMs) {
        DanmakuHeatmapHelper.extractHighlightPeaks(heatmapDensity, effectiveDurationMs)
    }
}

/**
 * コメント一覧上部に表示する横スクロール可能な盛り上がり時刻チップ行。
 */
@Composable
internal fun CommentListHighlightRow(
    highlightPeaks: List<DanmakuHighlightPeak>,
    onSeekTo: (Long) -> Unit,
    textColor: Color,
    secondaryColor: Color,
    modifier: Modifier = Modifier,
) {
    if (highlightPeaks.isEmpty()) return

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HycoText(
            text = "盛り上がり",
            color = secondaryColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
        )
        highlightPeaks.forEach { peak ->
            HycoSurface(
                onClick = { onSeekTo(peak.jumpPositionMs) },
                shape = RoundedCornerShape(16.dp),
                color = HycoTheme.colors.primary.copy(alpha = 0.14f),
                modifier = Modifier.heightIn(min = 30.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    HycoIcon(
                        imageVector = HycoIcons.Bolt,
                        contentDescription = null,
                        tint = HycoTheme.colors.primary,
                        modifier = Modifier.size(13.dp),
                    )
                    HycoText(
                        text = formatDuration(peak.jumpPositionMs),
                        color = textColor,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
}
