package com.github.stm7128.hycohyco.player.danmaku

import com.github.stm7128.hycohyco.domain.model.CommentPosition
import com.github.stm7128.hycohyco.domain.model.CommentSize
import kotlin.math.max

/**
 * 弾幕レイアウト計算に反映する正規化済みスケール・速度仕様
 */
data class DanmakuLayoutScaleSpec(
    val textScale: Float = DanmakuScaleMetrics.DEFAULT_SCALE,
    val speedScale: Float = DanmakuScaleMetrics.DEFAULT_SCALE,
    val areaMode: DanmakuAreaMode = DanmakuAreaMode.ALL,
)

/**
 * スケール・安全枠調整後の仮想座標テキスト寸法
 */
data class ScaledTextMetrics(
    val fontSize: Float,
    val lineHeight: Float,
    val textWidth: Float,
    val totalHeight: Float,
    val effectiveTextScale: Float = DanmakuScaleMetrics.DEFAULT_SCALE,
)

/**
 * 弾幕の文字倍率・速度倍率の正規化および仮想座標寸法計算ヘルパー
 */
object DanmakuScaleMetrics {
    const val MIN_SCALE = 0.5f
    const val MAX_SCALE = 2.0f
    const val DEFAULT_SCALE = 1.0f
    const val MIN_EFFECTIVE_BORDER_SCALE = 0.15f
    const val MIN_VALID_SPEED_THRESHOLD = 0.1f
    const val MAX_MULTI_LINE_HEIGHT_RATIO = 0.95f
    const val MAX_FIXED_WIDTH_RATIO = 0.94f
    const val MAX_LANE_COUNT = 32

    /** 文字倍率・設定安全下限（0.15f）を考慮した自コメント枠線の実描画倍率を算出する。 */
    fun resolveMyCommentBorderScale(canvasScale: Float, effectiveTextScale: Float): Float {
        val safeEffective = if (effectiveTextScale.isFinite()) {
            effectiveTextScale.coerceAtLeast(MIN_EFFECTIVE_BORDER_SCALE)
        } else {
            DEFAULT_SCALE
        }
        return canvasScale * safeEffective
    }

    /** 文字サイズ倍率を安全な範囲（0.5f〜2.0f）へ正規化する */
    fun normalizeTextScale(scale: Float): Float =
        if (scale.isFinite()) scale.coerceIn(MIN_SCALE, MAX_SCALE) else DEFAULT_SCALE

    /**
     * 流れる速度倍率を安全な範囲（0.5f〜2.0f）へ正規化する
     */
    fun normalizeSpeedScale(speedScale: Float): Float =
        if (!speedScale.isFinite() || speedScale <= MIN_VALID_SPEED_THRESHOLD) {
            DEFAULT_SCALE
        } else {
            speedScale.coerceIn(MIN_SCALE, MAX_SCALE)
        }

    /**
     * 表示設定からレイアウト計算に影響する仕様（文字倍率・速度倍率）だけを抽出する
     */
    fun fromSettings(settings: DanmakuDisplaySettings): DanmakuLayoutScaleSpec =
        DanmakuLayoutScaleSpec(
            textScale = normalizeTextScale(settings.scale),
            speedScale = normalizeSpeedScale(settings.speedScale),
            areaMode = settings.areaMode,
        )

    /** 画面向きと表示領域モードから単一の使用可能上下境界 `(usableTop, usableBottom)` を算出する。 */
    fun resolveUsableBounds(isPortraitMode: Boolean, areaMode: DanmakuAreaMode): Pair<Float, Float> {
        val virtualHeight = if (isPortraitMode) DanmakuConfig.PORTRAIT_VIRTUAL_HEIGHT else DanmakuConfig.VIRTUAL_HEIGHT
        val baseTop = if (isPortraitMode) DanmakuConfig.PORTRAIT_SAFE_TOP_MARGIN else 0f
        val baseBottom = if (isPortraitMode) virtualHeight * DanmakuConfig.PORTRAIT_SAFE_BOTTOM_RATIO else virtualHeight
        val bottom = when (areaMode) {
            DanmakuAreaMode.ALL -> baseBottom
            DanmakuAreaMode.TOP_HALF -> baseTop + (baseBottom - baseTop) * 0.5f
            DanmakuAreaMode.AVOID_SUBTITLE -> minOf(baseBottom, virtualHeight * 0.82f)
        }
        return baseTop to bottom.coerceAtLeast(baseTop + 1f)
    }

    /** 流れるコメントの先行出現時間（ミリ秒）を速度倍率に応じて算出する。 */
    fun resolvePreAppearMs(speedScale: Float): Long =
        (DanmakuConfig.FLOW_PRE_APPEAR_MS / normalizeSpeedScale(speedScale)).toLong()

    /**
     * 2つの表示設定の間でレイアウト再計算が必要な変更（scale / speedScale）があるかを判定する
     */
    fun layoutKeyChanged(previous: DanmakuDisplaySettings, next: DanmakuDisplaySettings): Boolean =
        fromSettings(previous) != fromSettings(next)

    /**
     * コメント種別と速度倍率に応じた表示時間（ミリ秒）を算出する
     */
    fun resolveDurationMs(position: CommentPosition, speedScale: Float): Long =
        if (position == CommentPosition.NAKA) {
            val safeSpeed = normalizeSpeedScale(speedScale)
            (DanmakuConfig.FLOW_DURATION_MS / safeSpeed).toLong().coerceAtLeast(1L)
        } else {
            DanmakuConfig.FIXED_DURATION_MS
        }

    /**
     * 標準サイズ基準の1レーン仮想高さ（px）を算出する
     */
    fun resolveBaseLaneHeight(textScale: Float, isPortraitMode: Boolean): Float =
        DanmakuConfig.getLineHeight(CommentSize.MEDIUM, isPortraitMode) * normalizeTextScale(textScale)

    /**
     * 安全領域の高さと基準レーン高さから重複しないレーン数を算出する
     */
    fun resolveLaneCount(usableHeight: Float, baseLaneHeight: Float): Int =
        (usableHeight / baseLaneHeight.coerceAtLeast(1f)).toInt().coerceIn(1, MAX_LANE_COUNT)

    /**
     * 文字倍率および画面縦横安全枠（95%高さ / 固定94%幅）を適用した仮想座標寸法を算出する
     */
    fun computeTextMetrics(
        lines: List<String>,
        size: CommentSize,
        position: CommentPosition,
        isPortraitMode: Boolean,
        textScale: Float,
        virtualWidth: Float,
        usableHeight: Float,
    ): ScaledTextMetrics {
        val safeTextScale = normalizeTextScale(textScale)
        val rawFontSize = DanmakuConfig.getFontSize(size, isPortraitMode) * safeTextScale
        val rawLineHeight = DanmakuConfig.getLineHeight(size, isPortraitMode) * safeTextScale
        val rawTotalHeight = lines.size * rawLineHeight

        // 1. 複数行 CA の高さ縮小計算 (安全領域の95%を超える場合は等倍リサイズ)
        val maxSafeHeight = usableHeight * MAX_MULTI_LINE_HEIGHT_RATIO
        val heightScale = if (rawTotalHeight > maxSafeHeight && rawTotalHeight > 0f) {
            maxSafeHeight / rawTotalHeight
        } else {
            1.0f
        }

        // 2. 固定コメント (UE / SHITA) の横幅オートフィット (仮想幅の94%を超える長文のはみ出し防止)
        val initialFontSize = rawFontSize * heightScale
        val initialTextWidth = calculateMaxLineWidth(lines, initialFontSize)
        val maxSafeWidth = virtualWidth * MAX_FIXED_WIDTH_RATIO
        val widthScale = if (position != CommentPosition.NAKA && initialTextWidth > maxSafeWidth && initialTextWidth > 0f) {
            maxSafeWidth / initialTextWidth
        } else {
            1.0f
        }

        val finalScale = heightScale * widthScale
        val fontSize = rawFontSize * finalScale
        val lineHeight = rawLineHeight * finalScale
        val totalHeight = rawTotalHeight * finalScale
        val textWidth = calculateMaxLineWidth(lines, fontSize)
        return ScaledTextMetrics(
            fontSize = fontSize,
            lineHeight = lineHeight,
            textWidth = textWidth,
            totalHeight = totalHeight,
            effectiveTextScale = safeTextScale * finalScale,
        )
    }

    /**
     * テキスト行の最大幅を算出する（全角: 1.0em, 半角: 0.55em）
     */
    fun calculateMaxLineWidth(lines: List<String>, fontSize: Float): Float {
        var maxWidth = 0f
        for (line in lines) {
            var width = 0f
            for (ch in line) {
                width += if (ch.code <= 0x7F) {
                    fontSize * 0.55f
                } else {
                    fontSize * 1.0f
                }
            }
            maxWidth = max(maxWidth, width)
        }
        return maxWidth
    }
}
