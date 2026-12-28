package com.github.stm7128.hycohyco.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.VideoStoryboard
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoProgressIndicator
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSurface
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * シークバードラッグ中に指の上へ追従表示するサムネイルプレビューポップアップ。
 * ストーリーボード非対応・取得失敗時は時刻ピル（盛り上がり近傍表示付き）へフォールバックする。
 */
@Composable
fun SeekBarPreviewPopup(
    isVisible: Boolean,
    dragRatio: Float,
    previewPositionMs: Long,
    durationMs: Long,
    barWidthPx: Float,
    storyboard: VideoStoryboard?,
    sheetCache: StoryboardSheetCache?,
    modifier: Modifier = Modifier,
    highlightPeaks: List<DanmakuHighlightPeak> = emptyList(),
    isFullscreen: Boolean = false,
) {
    if (!isVisible || barWidthPx <= 0f) return

    val frame = storyboard?.resolveFrame(previewPositionMs)
    if (frame != null && sheetCache != null) {
        LaunchedEffect(storyboard.videoId, frame.sheetIndex) {
            sheetCache.requestSheet(frame.sheetIndex)
        }
    }

    val sheetBitmap = if (frame != null && sheetCache != null) {
        sheetCache.getSheet(frame.sheetIndex)
    } else null
    val isCropInBounds = frame != null && sheetBitmap != null &&
        frame.srcX >= 0 && frame.srcY >= 0 &&
        frame.width > 0 && frame.height > 0 &&
        frame.srcX.toLong() + frame.width.toLong() <= sheetBitmap.width.toLong() &&
        frame.srcY.toLong() + frame.height.toLong() <= sheetBitmap.height.toLong()
    val isFailed = frame != null && sheetCache != null && sheetCache.isSheetFailed(frame.sheetIndex)
    val showCard = frame != null && sheetCache != null && !isFailed && (sheetBitmap == null || isCropInBounds)

    val highlightToleranceMs = maxOf(2_500L, durationMs / 60L)
    val isNearHighlight = highlightPeaks.any { peak ->
        abs(peak.peakPositionMs - previewPositionMs) <= highlightToleranceMs
    }

    val cardWidthDp = if (isFullscreen) 168.dp else 144.dp
    val aspectRatio = if (storyboard != null && storyboard.thumbnailWidth > 0 && storyboard.thumbnailHeight > 0) {
        (storyboard.thumbnailWidth.toFloat() / storyboard.thumbnailHeight.toFloat()).coerceIn(0.56f, 2.2f)
    } else {
        16f / 9f
    }
    val cardHeightDp = cardWidthDp / aspectRatio
    val cardShape = RoundedCornerShape(8.dp)

    // 高さを親ボックスに伝播させずにバー直上へオーバーレイ配置し、左右端ではみ出しを防ぐ
    Layout(
        modifier = modifier,
        content = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (showCard) {
                    Box(
                        modifier = Modifier
                            .width(cardWidthDp)
                            .height(cardHeightDp)
                            .shadow(elevation = 6.dp, shape = cardShape)
                            .clip(cardShape)
                            .background(Color.Black)
                            .border(0.75.dp, Color.White.copy(alpha = 0.55f), cardShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (sheetBitmap != null && isCropInBounds) {
                            Canvas(modifier = Modifier.matchParentSize()) {
                                val dstW = size.width.roundToInt().coerceAtLeast(1)
                                val dstH = size.height.roundToInt().coerceAtLeast(1)
                                drawImage(
                                    image = sheetBitmap,
                                    srcOffset = IntOffset(frame.srcX, frame.srcY),
                                    srcSize = IntSize(frame.width, frame.height),
                                    dstOffset = IntOffset.Zero,
                                    dstSize = IntSize(dstW, dstH),
                                )
                            }
                        } else {
                            HycoProgressIndicator(
                                color = Color.White.copy(alpha = 0.8f),
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }

                SeekBarPreviewTimePill(
                    previewPositionMs = previewPositionMs,
                    durationMs = durationMs,
                    showDuration = !showCard,
                    isNearHighlight = isNearHighlight,
                )
            }
        }
    ) { measurables, constraints ->
        val placeable = measurables.first().measure(
            Constraints(
                minWidth = 0,
                maxWidth = constraints.maxWidth,
                minHeight = 0,
                maxHeight = Constraints.Infinity,
            )
        )
        val desiredCenterX = dragRatio.coerceIn(0f, 1f) * barWidthPx
        val halfWidth = placeable.width / 2f
        val maxCenterX = (barWidthPx - halfWidth).coerceAtLeast(halfWidth)
        val clampedCenterX = desiredCenterX.coerceIn(halfWidth, maxCenterX)
        val x = (clampedCenterX - halfWidth).roundToInt()
        val gapPx = with(this) { 8.dp.roundToPx() }
        layout(0, 0) {
            placeable.placeRelative(x = x, y = -(placeable.height + gapPx))
        }
    }
}

@Composable
private fun SeekBarPreviewTimePill(
    previewPositionMs: Long,
    durationMs: Long,
    showDuration: Boolean,
    isNearHighlight: Boolean,
) {
    val label = if (showDuration && durationMs > 0L) {
        "${formatDuration(previewPositionMs)} / ${formatDuration(durationMs)}"
    } else {
        formatDuration(previewPositionMs)
    }

    HycoSurface(
        shape = RoundedCornerShape(12.dp),
        color = Color.Black.copy(alpha = 0.85f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (isNearHighlight) {
                HycoIcon(
                    imageVector = HycoIcons.Bolt,
                    contentDescription = "盛り上がり区間",
                    tint = HycoTheme.colors.primary,
                    modifier = Modifier.size(13.dp),
                )
            }
            HycoText(
                text = label,
                color = Color.White,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Medium,
            )
            if (isNearHighlight && showDuration) {
                HycoText(
                    text = "盛り上がり",
                    color = HycoTheme.colors.primary,
                    fontSize = 10.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
