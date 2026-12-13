package com.github.stm7128.hycohyco.ui.shorts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIcon
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoIconButton
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoSurface
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText
import com.github.stm7128.hycohyco.ui.player.hycoSeekBarSemantics
import com.github.stm7128.hycohyco.ui.designsystem.icons.HycoIcons

/**
 * ショートプレイヤー上部のバッジ＆閉じる・弾幕切替バー
 */
@Composable
internal fun ShortsTopBar(
    isOverlayMode: Boolean,
    isDanmakuEnabled: Boolean,
    onClose: () -> Unit,
    onToggleDanmaku: () -> Unit,
    onOpenDetail: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(104.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent)
                    )
                )
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isOverlayMode) {
                    HycoIconButton(onClick = onClose) {
                        HycoIcon(
                            imageVector = HycoIcons.Close,
                            contentDescription = "閉じる",
                            tint = Color.White
                        )
                    }
                }
                HycoSurface(
                    color = Color.Black.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HycoIcon(
                            imageVector = HycoIcons.Bolt,
                            contentDescription = null,
                            tint = Color(0xFF38BDF8),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        HycoText(
                            text = "ニコニコショート",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                HycoIconButton(onClick = onOpenDetail) {
                    HycoIcon(
                        imageVector = HycoIcons.Info,
                        contentDescription = "概要・詳細",
                        tint = Color.White
                    )
                }
                HycoIconButton(onClick = onToggleDanmaku) {
                    HycoIcon(
                        imageVector = if (isDanmakuEnabled) HycoIcons.Comment else HycoIcons.CommentsDisabled,
                        contentDescription = if (isDanmakuEnabled) "弾幕ON" else "弾幕OFF",
                        tint = if (isDanmakuEnabled) Color.White else Color.White.copy(alpha = 0.5f)
                    )
                }
            }
        }
    }
}

/**
 * ショート画面右側の縦アクションボタン
 */
@Composable
internal fun ShortActionButton(
    icon: ImageVector,
    label: String,
    tint: Color = Color.White,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp)
    ) {
        HycoIcon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(26.dp)
        )
        Spacer(modifier = Modifier.height(3.dp))
        HycoText(
            text = label,
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

/**
 * ショート画面最下部の極細シークバー
 */
@Composable
internal fun ShortsBottomSeekBar(
    positionProvider: () -> Long,
    durationMs: Long,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val safeDuration = durationMs.coerceAtLeast(1L)
    var isDragging by remember { mutableStateOf(false) }
    var dragRatio by remember { mutableFloatStateOf(0f) }
    Box(
        modifier = modifier
            .height(26.dp)
            .hycoSeekBarSemantics(
                positionProvider = {
                    if (isDragging) (dragRatio * safeDuration).toLong() else positionProvider()
                },
                durationMs = durationMs,
                onSeekTo = onSeekTo,
            )
            .pointerInput(safeDuration) {
                detectTapGestures { offset ->
                    val ratio = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    onSeekTo((ratio * safeDuration).toLong())
                }
            }
            .pointerInput(safeDuration) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        dragRatio = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        dragRatio = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    },
                    onDragEnd = {
                        isDragging = false
                        onSeekTo((dragRatio * safeDuration).toLong())
                    },
                    onDragCancel = { isDragging = false }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(26.dp)) {
            val displayRatio = if (isDragging) {
                dragRatio
            } else {
                (positionProvider().toFloat() / safeDuration).coerceIn(0f, 1f)
            }
            val centerY = size.height / 2f
            val trackHeight = if (isDragging) 4.dp.toPx() else 2.5.dp.toPx()
            val radius = trackHeight / 2f
            drawRoundRect(
                color = Color.White.copy(alpha = 0.3f),
                topLeft = Offset(0f, centerY - radius),
                size = Size(size.width, trackHeight),
                cornerRadius = CornerRadius(radius, radius)
            )
            val activeWidth = (size.width * displayRatio).coerceIn(0f, size.width)
            if (activeWidth > 0f) {
                drawRoundRect(
                    color = Color(0xFF38BDF8),
                    topLeft = Offset(0f, centerY - radius),
                    size = Size(activeWidth, trackHeight),
                    cornerRadius = CornerRadius(radius, radius)
                )
            }
            val thumbRadius = if (isDragging) 6.dp.toPx() else 4.dp.toPx()
            drawCircle(
                color = Color.White,
                radius = thumbRadius,
                center = Offset(activeWidth, centerY)
            )
        }
    }
}

internal fun formatCompactNumber(value: Long): String = when {
    value >= 100_000_000L -> String.format(java.util.Locale.ROOT, "%.1f億", value / 100_000_000f)
    value >= 10_000L -> String.format(java.util.Locale.ROOT, "%.1f万", value / 10_000f)
    else -> value.toString()
}
