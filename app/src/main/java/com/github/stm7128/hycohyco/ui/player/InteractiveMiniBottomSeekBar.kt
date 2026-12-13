package com.github.stm7128.hycohyco.ui.player

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSurface
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import kotlin.math.abs

/**
 * コントロール非表示時でも直接タップ・ドラッグでシークできるインタラクティブ極細シークバー
 */
@Composable
fun InteractiveMiniBottomSeekBar(
    currentPositionMs: Long,
    durationMs: Long,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier,
    bufferedPositionMs: Long = 0L
) {
    val safeDuration = durationMs.coerceAtLeast(1L).toFloat()
    var isDragging by remember { mutableStateOf(false) }
    var dragRatio by remember { mutableFloatStateOf(0f) }

    val actualRatio = (currentPositionMs.toFloat() / safeDuration).coerceIn(0f, 1f)
    val bufferedRatio = (bufferedPositionMs.toFloat() / safeDuration).coerceIn(0f, 1f)
    val displayRatio = if (isDragging) dragRatio else actualRatio

    val barHeight by animateDpAsState(
        targetValue = if (isDragging) 5.dp else 2.5.dp,
        label = "MiniBarHeight"
    )
    val primaryColor = HycoTheme.colors.primary

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.BottomCenter
    ) {
        // ドラッグ中のプレビュー時刻ピル（22.dp タッチ領域の外に出して縦潰れを防止）
        if (isDragging) {
            val previewMs = (dragRatio * safeDuration).toLong()
            HycoSurface(
                shape = RoundedCornerShape(12.dp),
                color = Color.Black.copy(alpha = 0.85f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 16.dp)
            ) {
                HycoText(
                    text = "${formatDuration(previewMs)} / ${formatDuration(durationMs)}",
                    color = Color.White,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp)
                .align(Alignment.BottomCenter)
                .hycoSeekBarSemantics(
                    positionProvider = {
                        if (isDragging) (dragRatio * safeDuration).toLong() else currentPositionMs
                    },
                    durationMs = durationMs,
                    onSeekTo = onSeekTo,
                )
                .pointerInput(safeDuration) {
                    val touchSlop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var horizontalConfirmed = false

                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    if (horizontalConfirmed) change.consume()
                                    break
                                }
                                val dx = change.position.x - down.position.x
                                val dy = change.position.y - down.position.y
                                if (!horizontalConfirmed) {
                                    // ナビバー引き出し等の縦スワイプや誤タップは奪わず、明確な横ドラッグのみシーク開始
                                    if (abs(dy) > touchSlop && abs(dy) >= abs(dx)) {
                                        return@awaitEachGesture
                                    }
                                    if (abs(dx) > touchSlop && abs(dx) > abs(dy) * 1.25f) {
                                        horizontalConfirmed = true
                                        isDragging = true
                                        dragRatio = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                                        change.consume()
                                    }
                                } else {
                                    change.consume()
                                    dragRatio = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                                }
                            }

                            if (horizontalConfirmed) {
                                val targetMs = (dragRatio * safeDuration).toLong()
                                onSeekTo(targetMs)
                            }
                        } finally {
                            isDragging = false
                        }
                    }
                },
            contentAlignment = Alignment.BottomCenter
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(barHeight)
            ) {
                val width = size.width
                val height = size.height

                // 1. 背景
                drawRect(
                    color = Color.White.copy(alpha = 0.25f),
                    size = Size(width, height)
                )

                // 2. バッファ進捗
                if (bufferedRatio > 0f) {
                    drawRect(
                        color = Color.White.copy(alpha = 0.45f),
                        size = Size(width * bufferedRatio, height)
                    )
                }

                // 3. 再生進捗
                drawRect(
                    color = primaryColor,
                    size = Size(width * displayRatio, height)
                )

                // 4. ドラッグ時のサム
                if (isDragging) {
                    val thumbRadius = 5.dp.toPx()
                    val thumbCenterX = (width * displayRatio).coerceIn(thumbRadius, width - thumbRadius)
                    drawCircle(
                        color = Color.White,
                        radius = thumbRadius,
                        center = Offset(thumbCenterX, height / 2f)
                    )
                }
            }
        }
    }
}
