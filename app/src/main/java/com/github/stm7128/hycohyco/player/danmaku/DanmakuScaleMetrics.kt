package com.github.stm7128.hycohyco.player.danmaku

import com.github.stm7128.hycohyco.domain.model.CommentFont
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

    /** 流れるコメントの基準開始前の描画生存余白時間（ミリ秒）を速度倍率に応じて算出する。 */
    fun resolveFrontAdjustStagingMs(speedScale: Float): Long =
        (DanmakuConfig.FLOW_FRONT_ADJUST_STAGING_MS / normalizeSpeedScale(speedScale)).toLong()

    /** 流れるコメントの基準終了後の描画生存余白時間（ミリ秒）を速度倍率に応じて算出する。 */
    fun resolveBehindAdjustViewMs(speedScale: Float): Long =
        (DanmakuConfig.FLOW_BEHIND_ADJUST_VIEW_MS / normalizeSpeedScale(speedScale)).toLong()

    /**
     * 2つの表示設定の間でレイアウト再計算が必要な変更（scale / speedScale）があるかを判定する
     */
    fun layoutKeyChanged(previous: DanmakuDisplaySettings, next: DanmakuDisplaySettings): Boolean =
        fromSettings(previous) != fromSettings(next)

    /**
     * コメント種別と速度倍率、`@秒数` 指定、画面向きに応じた表示時間（ミリ秒）を算出する
     */
    fun resolveDurationMs(
        position: CommentPosition,
        speedScale: Float,
        customDurationMs: Long? = null,
        isPortraitMode: Boolean = false,
    ): Long =
        if (position == CommentPosition.NAKA) {
            val safeSpeed = normalizeSpeedScale(speedScale)
            val defaultPostAppearMs = if (isPortraitMode) {
                DanmakuConfig.PORTRAIT_FLOW_POST_APPEAR_MS
            } else {
                DanmakuConfig.FLOW_POST_APPEAR_MS
            }
            val baseDurationMs = DanmakuConfig.FLOW_PRE_APPEAR_MS + (customDurationMs ?: defaultPostAppearMs)
            (baseDurationMs / safeSpeed).toLong().coerceAtLeast(1L)
        } else {
            val defaultFixedMs = if (isPortraitMode) {
                DanmakuConfig.PORTRAIT_FIXED_DURATION_MS
            } else {
                DanmakuConfig.FIXED_DURATION_MS
            }
            customDurationMs ?: defaultFixedMs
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
     * 文字倍率・臨界改行縮小および固定コメント横幅オートフィット（公式 `resizeSlotIfNeed` 準拠）を適用した仮想座標寸法を算出する
     */
    fun computeTextMetrics(
        lines: List<String>,
        size: CommentSize,
        position: CommentPosition,
        isPortraitMode: Boolean,
        textScale: Float,
        virtualWidth: Float,
        @Suppress("UNUSED_PARAMETER") usableHeight: Float,
        isFull: Boolean = false,
        isEnder: Boolean = false,
        font: CommentFont = CommentFont.DEFONT,
        measureLineWidth: (String, Float, CommentFont) -> Float = ::estimateLineWidth,
    ): ScaledTextMetrics {
        val safeTextScale = normalizeTextScale(textScale)
        val unresizedFontSize = DanmakuConfig.getFontSize(size, isPortraitMode)
        val rawFontSize = unresizedFontSize * safeTextScale
        val rawLineHeight = DanmakuConfig.getLineHeight(size, isPortraitMode) * safeTextScale

        // Step 1: 臨界改行縮小（!isEnder かつ 臨界行数以上）
        val isCriticalWrap = lines.size >= DanmakuConfig.getCriticalLineCount(size)
        val applyCriticalResize = isCriticalWrap && !isEnder
        val step1FontSize = if (applyCriticalResize) {
            DanmakuConfig.getResizedFontSize(size, isPortraitMode) * safeTextScale
        } else {
            rawFontSize
        }
        val step1LineHeight = if (applyCriticalResize) {
            DanmakuConfig.getResizedLineHeight(size, isPortraitMode) * safeTextScale
        } else {
            rawLineHeight
        }

        // Step 2: 固定コメント (UE / SHITA) の横幅オートフィット (16:9: full 683f / 通常 512f、縦型: full 360f / 通常 94%)
        val isFixed = position != CommentPosition.NAKA
        val maxSafeWidth = if (isPortraitMode) {
            if (isFull) virtualWidth else virtualWidth * MAX_FIXED_WIDTH_RATIO
        } else if (isFull) {
            DanmakuConfig.VIRTUAL_WIDTH
        } else {
            DanmakuConfig.NORMAL_FIXED_WIDTH_LIMIT
        }
        val step1TextWidth = calculateMaxLineWidth(lines, step1FontSize, font, measureLineWidth)
        val overflowAfterStep1 = step1TextWidth > maxSafeWidth && step1TextWidth > 0f
        val applyOfficialDRevert = overflowAfterStep1 && applyCriticalResize && isFixed

        val candidateFontSize: Float
        val candidateLineHeight: Float
        if (overflowAfterStep1 && isFixed) {
            if (applyOfficialDRevert) {
                // 公式 Z_ (`d` 補正): 臨界改行縮小後も幅超過した固定コメントは縮小前の幅を基準に元サイズへ ratio を掛ける
                val rawTextWidth = calculateMaxLineWidth(lines, rawFontSize, font, measureLineWidth)
                val widthRatio = if (rawTextWidth > 0f) maxSafeWidth / rawTextWidth else 1f
                candidateFontSize = rawFontSize * widthRatio
                candidateLineHeight = rawLineHeight * widthRatio
            } else {
                val widthRatio = maxSafeWidth / step1TextWidth
                candidateFontSize = step1FontSize * widthRatio
                candidateLineHeight = step1LineHeight * widthRatio
            }
        } else {
            candidateFontSize = step1FontSize
            candidateLineHeight = step1LineHeight
        }

        val minFontSize = minOf(DanmakuConfig.MIN_FONT_SIZE, rawFontSize)
        val fontSize = max(candidateFontSize, minFontSize)
        val lineHeight = if (fontSize > candidateFontSize && candidateFontSize > 0f) {
            candidateLineHeight * (fontSize / candidateFontSize)
        } else {
            candidateLineHeight
        }
        val charSize = fontSize / DanmakuConfig.CHAR_TO_FONT_SIZE_RATIO
        val totalHeight = if (lines.size > 1) {
            lineHeight * (lines.size - 1) + charSize
        } else {
            charSize
        }
        val textWidth = calculateMaxLineWidth(lines, fontSize, font, measureLineWidth)
        val effectiveTextScale = if (unresizedFontSize > 0f) fontSize / unresizedFontSize else safeTextScale
        return ScaledTextMetrics(
            fontSize = fontSize,
            lineHeight = lineHeight,
            textWidth = textWidth,
            totalHeight = totalHeight,
            effectiveTextScale = effectiveTextScale,
        )
    }

    /**
     * 1 行あたりの文字幅を推定する（全角: 1.0em, 半角: 0.55em）
     */
    fun estimateLineWidth(line: String, fontSize: Float, font: CommentFont = CommentFont.DEFONT): Float {
        var width = 0f
        for (ch in line) {
            width += if (ch.code <= 0x7F) {
                fontSize * 0.55f
            } else {
                fontSize * 1.0f
            }
        }
        return width
    }

    /**
     * テキスト行の最大幅を計測関数で算出する
     */
    fun calculateMaxLineWidth(
        lines: List<String>,
        fontSize: Float,
        font: CommentFont = CommentFont.DEFONT,
        measureLineWidth: (String, Float, CommentFont) -> Float = ::estimateLineWidth,
    ): Float {
        var maxWidth = 0f
        for (line in lines) {
            maxWidth = max(maxWidth, measureLineWidth(line, fontSize, font))
        }
        return maxWidth
    }
}
