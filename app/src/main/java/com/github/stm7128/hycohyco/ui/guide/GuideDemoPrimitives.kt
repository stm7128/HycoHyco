package com.github.stm7128.hycohyco.ui.guide

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoText

/**
 * 操作デモ内で使う架空の動画サムネイル・風景背景。
 *
 * 外部画像や実動画を一切使わず、描画ループ内のオブジェクト生成も抑える。
 */
@Composable
internal fun GuideMiniVideoArt(
    modifier: Modifier = Modifier,
    commentScrollFraction: Float = 0.3f,
    showPlayBar: Boolean = true,
) {
    val colors = HycoTheme.colors
    val skyColor = colors.primary.copy(alpha = 0.24f)
    val farHillColor = colors.primary.copy(alpha = 0.42f)
    val nearHillColor = colors.primary.copy(alpha = 0.68f)
    val sunColor = colors.onPrimary.copy(alpha = 0.85f)
    val commentColor = colors.overVideoContent.copy(alpha = 0.72f)
    val barTrackColor = colors.overVideoContent.copy(alpha = 0.30f)
    val barFillColor = colors.primary
    val hillPath = remember { Path() }
    val farPath = remember { Path() }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        drawRect(color = colors.overVideoScrim.copy(alpha = 0.86f))
        drawRect(color = skyColor, size = Size(w, h * 0.72f))
        drawCircle(
            color = sunColor,
            radius = minOf(w, h) * 0.12f,
            center = Offset(w * 0.76f, h * 0.28f),
        )

        farPath.reset()
        farPath.moveTo(0f, h)
        farPath.lineTo(0f, h * 0.68f)
        farPath.lineTo(w * 0.32f, h * 0.46f)
        farPath.lineTo(w * 0.64f, h * 0.64f)
        farPath.lineTo(w, h * 0.50f)
        farPath.lineTo(w, h)
        farPath.close()
        drawPath(farPath, color = farHillColor)

        hillPath.reset()
        hillPath.moveTo(0f, h)
        hillPath.lineTo(0f, h * 0.78f)
        hillPath.lineTo(w * 0.45f, h * 0.58f)
        hillPath.lineTo(w, h * 0.74f)
        hillPath.lineTo(w, h)
        hillPath.close()
        drawPath(hillPath, color = nearHillColor)

        // 弾幕をイメージした簡略ライン
        val offset1 = ((1f - commentScrollFraction) * 1.1f - 0.15f) * w
        drawRoundRect(
            color = commentColor,
            topLeft = Offset(offset1, h * 0.22f),
            size = Size(w * 0.26f, h * 0.05f),
            cornerRadius = CornerRadius(4f, 4f),
        )
        val offset2 = ((1f - ((commentScrollFraction + 0.45f) % 1f)) * 1.1f - 0.15f) * w
        drawRoundRect(
            color = commentColor.copy(alpha = 0.55f),
            topLeft = Offset(offset2, h * 0.36f),
            size = Size(w * 0.18f, h * 0.045f),
            cornerRadius = CornerRadius(4f, 4f),
        )

        if (showPlayBar) {
            val barY = h - 6.dp.toPx()
            val pad = 8.dp.toPx()
            val barW = (w - pad * 2f).coerceAtLeast(1f)
            drawRoundRect(
                color = barTrackColor,
                topLeft = Offset(pad, barY),
                size = Size(barW, 3.dp.toPx()),
                cornerRadius = CornerRadius(3f, 3f),
            )
            drawRoundRect(
                color = barFillColor,
                topLeft = Offset(pad, barY),
                size = Size(barW * 0.42f, 3.dp.toPx()),
                cornerRadius = CornerRadius(3f, 3f),
            )
        }
    }
}

/**
 * 操作デモ上で指の位置と押下・長押し波紋を示すインジケーター。
 */
@Composable
internal fun GuideFingerOverlay(
    xFraction: Float,
    yFraction: Float,
    visible: Boolean,
    isPressing: Boolean,
    rippleFraction: Float = 0f,
    modifier: Modifier = Modifier,
) {
    if (!visible) return
    val colors = HycoTheme.colors
    val fill = colors.primary.copy(alpha = if (isPressing) 0.52f else 0.30f)
    val ring = colors.primary.copy(alpha = if (isPressing) 0.92f else 0.72f)
    val rippleColor = colors.primary.copy(alpha = (1f - rippleFraction).coerceIn(0f, 0.55f))
    val whiteRing = Color.White.copy(alpha = 0.92f)

    Canvas(modifier = modifier.fillMaxSize()) {
        val center = Offset(size.width * xFraction, size.height * yFraction)
        val baseRadius = 11.dp.toPx()
        val ringStroke = 2.dp.toPx()
        val rippleStroke = 2.dp.toPx()

        if (isPressing) {
            val rippleRadius = baseRadius + 14.dp.toPx() * (0.35f + rippleFraction * 0.65f)
            drawCircle(
                color = rippleColor,
                radius = rippleRadius,
                center = center,
                style = Stroke(width = rippleStroke),
            )
        }
        drawCircle(
            color = fill,
            radius = if (isPressing) baseRadius * 0.92f else baseRadius,
            center = center,
        )
        drawCircle(
            color = whiteRing,
            radius = if (isPressing) baseRadius * 0.92f else baseRadius,
            center = center,
            style = Stroke(width = ringStroke + 1.dp.toPx()),
        )
        drawCircle(
            color = ring,
            radius = if (isPressing) baseRadius * 0.92f else baseRadius,
            center = center,
            style = Stroke(width = ringStroke),
        )
    }
}

/**
 * デモ内の小さな強調チップ（操作例・2×・完了など）。
 */
@Composable
internal fun GuideStatusPill(
    text: String,
    highlighted: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = HycoTheme.colors
    val bg = if (highlighted) colors.primary else colors.surfaceContainer
    val fg = if (highlighted) colors.onPrimary else colors.onSurfaceVariant
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 7.dp, vertical = 2.dp),
    ) {
        HycoText(
            text = text,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = fg,
        )
    }
}
