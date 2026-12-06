package com.github.stm7128.hycohyco.ui.designsystem.components

import androidx.compose.runtime.Immutable
import kotlin.math.abs

internal const val MIN_SHEET_HEIGHT_FRACTION_PORTRAIT = 0.38f
internal const val MIN_SHEET_HEIGHT_FRACTION_LANDSCAPE = 0.42f
internal const val PARTIAL_SHEET_HEIGHT_FRACTION_PORTRAIT = 0.60f
internal const val PARTIAL_SHEET_HEIGHT_FRACTION_LANDSCAPE = 0.64f
internal const val EXPANDED_SHEET_HEIGHT_FRACTION = 0.94f
internal const val SHEET_SNAP_VELOCITY_THRESHOLD = 550f
internal const val SHEET_DISMISS_VELOCITY_THRESHOLD = 1200f
internal const val BASE_PARTIAL_DIM_ALPHA = 0.20f
internal const val MAX_PARTIAL_DIM_ALPHA = 0.36f

/**
 * 部分展開対応シートの最小・中間（初期・動画可視）・最大高さ（px）。
 */
@Immutable
internal data class HycoSheetHeightBounds(
    val minHeightPx: Float,
    val partialHeightPx: Float,
    val expandedHeightPx: Float
)

/**
 * 画面サイズから部分展開対応シートの最小・初期中間・最大高さを算出する純粋関数。
 *
 * 縦画面時の初期中間高さ（60%）は、上部のステータスバー＋16:9動画エリアを隠さず視認できるよう設定している。
 */
internal fun resolveSheetHeightBounds(
    maxHeightPx: Float,
    maxWidthPx: Float
): HycoSheetHeightBounds {
    val safeMax = maxHeightPx.coerceAtLeast(1f)
    val isPortrait = maxHeightPx >= maxWidthPx
    val minFraction = if (isPortrait) MIN_SHEET_HEIGHT_FRACTION_PORTRAIT else MIN_SHEET_HEIGHT_FRACTION_LANDSCAPE
    val partialFraction = if (isPortrait) PARTIAL_SHEET_HEIGHT_FRACTION_PORTRAIT else PARTIAL_SHEET_HEIGHT_FRACTION_LANDSCAPE
    return HycoSheetHeightBounds(
        minHeightPx = safeMax * minFraction,
        partialHeightPx = safeMax * partialFraction,
        expandedHeightPx = safeMax * EXPANDED_SHEET_HEIGHT_FRACTION
    )
}

/**
 * 指を離した際のシート目標高さを解決する純粋関数。
 *
 * - 強めのフリック時のみ段階（最小 / 中間 / 最大）へスナップ
 * - ゆっくりドラッグして離した場合は上下端付近を除き現在高さのままフリー停止させる
 */
internal fun resolveSheetTargetHeight(
    currentHeightPx: Float,
    velocityY: Float,
    bounds: HycoSheetHeightBounds,
    edgeSnapTolerancePx: Float
): Float {
    val clamped = currentHeightPx.coerceIn(bounds.minHeightPx, bounds.expandedHeightPx)
    return when {
        velocityY < -SHEET_SNAP_VELOCITY_THRESHOLD -> {
            if (clamped < bounds.partialHeightPx - edgeSnapTolerancePx) {
                bounds.partialHeightPx
            } else {
                bounds.expandedHeightPx
            }
        }

        velocityY > SHEET_SNAP_VELOCITY_THRESHOLD -> {
            if (clamped > bounds.partialHeightPx + edgeSnapTolerancePx) {
                bounds.partialHeightPx
            } else {
                bounds.minHeightPx
            }
        }

        abs(bounds.expandedHeightPx - clamped) <= edgeSnapTolerancePx -> bounds.expandedHeightPx
        abs(clamped - bounds.minHeightPx) <= edgeSnapTolerancePx -> bounds.minHeightPx
        else -> clamped
    }
}

/**
 * シートの現在高さおよび閉じドラッグ量に応じた背景暗幕（Dim）アルファを算出する。
 */
internal fun resolvePartialSheetDimAlpha(
    currentHeightPx: Float,
    dismissOffsetPx: Float,
    bounds: HycoSheetHeightBounds
): Float {
    if (dismissOffsetPx > 0f) {
        val ratio = (1f - dismissOffsetPx / bounds.minHeightPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
        return BASE_PARTIAL_DIM_ALPHA * ratio
    }
    val span = (bounds.expandedHeightPx - bounds.partialHeightPx).coerceAtLeast(1f)
    val expandProgress = ((currentHeightPx - bounds.partialHeightPx) / span).coerceIn(0f, 1f)
    return BASE_PARTIAL_DIM_ALPHA + (MAX_PARTIAL_DIM_ALPHA - BASE_PARTIAL_DIM_ALPHA) * expandProgress
}

/**
 * 閉鎖ドラッグ終了時にシートを閉じるべきかを判定する純粋関数。
 */
internal fun shouldDismissSheetOnRelease(
    dismissOffsetPx: Float,
    velocityY: Float,
    dismissThresholdPx: Float
): Boolean = dismissOffsetPx > dismissThresholdPx || velocityY > SHEET_DISMISS_VELOCITY_THRESHOLD

/**
 * 画面回転やウィンドウサイズ変更時に現在の高さ比率を引き継ぎつつ、新しい境界内へ収める。
 */
internal fun rescaleSheetHeightOnBoundsChange(
    currentHeightPx: Float,
    previousMaxHeightPx: Float,
    newMaxHeightPx: Float,
    bounds: HycoSheetHeightBounds
): Float {
    if (previousMaxHeightPx <= 1f || abs(previousMaxHeightPx - newMaxHeightPx) < 1f) {
        return currentHeightPx.coerceIn(bounds.minHeightPx, bounds.expandedHeightPx)
    }
    val fraction = (currentHeightPx / previousMaxHeightPx).coerceIn(0f, 1f)
    return (fraction * newMaxHeightPx).coerceIn(bounds.minHeightPx, bounds.expandedHeightPx)
}

/**
 * シートの実描画高さが現在の上限キャップより小さく、内容全体がすでに収まっているかを判定する。
 */
internal fun hasReachedIntrinsicMaxHeight(
    sheetHeightPx: Float,
    renderedSheetHeightPx: Float,
    tolerancePx: Float = 2f
): Boolean = renderedSheetHeightPx > 1f && renderedSheetHeightPx < sheetHeightPx - tolerancePx
