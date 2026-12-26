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
     * `SANS_SERIF` / `SERIF` 太字のローカル [Paint] を使う幅計測関数を生成する。
     * 純粋 JVM テスト等で `Paint` が未モック（例外または空文字以外の非正値）の場合は推定幅へフォールバックする。
     */
    fun createPaintLineWidthMeasurer(): (String, Float, CommentFont) -> Float {
        val (paint, sansTypeface, serifTypeface) = try {
            Triple(
                Paint(Paint.ANTI_ALIAS_FLAG),
                Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD),
                Typeface.create(Typeface.SERIF, Typeface.BOLD),
            )
        } catch (_: Throwable) {
            return DanmakuScaleMetrics::estimateLineWidth
        }

        return { line, fontSize, font ->
            if (line.isEmpty() || fontSize <= 0f) {
                0f
            } else {
                try {
                    paint.typeface = when (font) {
                        CommentFont.MINCHO -> serifTypeface
                        CommentFont.DEFONT -> sansTypeface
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
