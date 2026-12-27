package com.github.stm7128.hycohyco.player.danmaku

import android.graphics.Paint
import android.graphics.Typeface
import com.github.stm7128.hycohyco.domain.model.CommentFont

/**
 * レイアウト構築単位のローカル [Paint] で実フォント文字幅を計測するヘルパー。
 * 描画ループ（`onDraw`）からは呼ばず、スレッド間の共有状態も持たない。
 */
object DanmakuTextMeasurer {

    /**
     * [DanmakuFontRegistry] の現在フォント（既定: `DEFONT`=SANS_SERIF 太字、`GOTHIC`=SANS_SERIF 通常、`MINCHO`=SERIF 通常）で
     * ローカル [Paint] 幅計測関数を生成する。
     * 純粋 JVM テスト等で `Paint` が未モック（例外または空文字以外の非正値）の場合は推定幅へフォールバックする。
     */
    fun createPaintLineWidthMeasurer(): (String, Float, CommentFont) -> Float {
        val paint: Paint
        val defontTypeface: Typeface
        val gothicTypeface: Typeface
        val minchoTypeface: Typeface
        try {
            paint = Paint(Paint.ANTI_ALIAS_FLAG)
            defontTypeface = DanmakuFontRegistry.resolveTypeface(CommentFont.DEFONT)
            gothicTypeface = DanmakuFontRegistry.resolveTypeface(CommentFont.GOTHIC)
            minchoTypeface = DanmakuFontRegistry.resolveTypeface(CommentFont.MINCHO)
        } catch (_: Throwable) {
            return DanmakuScaleMetrics::estimateLineWidth
        }

        return { line, fontSize, font ->
            if (line.isEmpty() || fontSize <= 0f) {
                0f
            } else {
                try {
                    paint.typeface = when (font) {
                        CommentFont.DEFONT -> defontTypeface
                        CommentFont.GOTHIC -> gothicTypeface
                        CommentFont.MINCHO -> minchoTypeface
                    }
                    paint.textSize = fontSize
                    val measured = paint.measureText(line)
                    if (measured.isFinite() && measured > 0f) {
                        measured
                    } else {
                        DanmakuScaleMetrics.estimateLineWidth(line, fontSize, font)
                    }
                } catch (_: Throwable) {
                    DanmakuScaleMetrics.estimateLineWidth(line, fontSize, font)
                }
            }
        }
    }
}
