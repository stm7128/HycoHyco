package com.github.stm7128.hycohyco.player.danmaku

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.FrameRateCategory
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.preferredFrameRate
import androidx.core.graphics.withSave
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.stm7128.hycohyco.domain.model.CommentFont
import com.github.stm7128.hycohyco.domain.model.CommentPosition
import kotlin.math.roundToInt

/**
 * 120fps 対応のゼロアロケーション弾幕描画 Canvas
 *
 * 描画ループ (onDraw) 内でのオブジェクト生成を一切行わず、
 * 事前確保した [Paint] インスタンスを使い回して、黒縁取り＋本体色の 2 パス描画を行う。
 *
 * @param renderItems 事前レイアウト計算済みのコメントアイテム一覧
 * @param positionProvider 描画時に現在の動画再生位置 (ミリ秒) を取得する
 * @param settings 弾幕描画設定 (表示有無、不透明度、スケール)
 * @param modifier 修飾子
 */
@Composable
fun DanmakuCanvas(
    renderItems: List<DanmakuRenderItem>,
    positionProvider: () -> Long,
    settings: DanmakuDisplaySettings,
    modifier: Modifier = Modifier,
    isPortraitMode: Boolean = false,
    isAnimating: Boolean = true,
) {
    if (!settings.isEnabled || renderItems.isEmpty()) {
        return
    }

    // 描画ループ外で Typeface および Paint オブジェクトを事前生成し、毎フレームの生成負荷を完全根絶
    // DanmakuFontRegistry の revision 変化時のみ再解決する
    val fontRevision by DanmakuFontRegistry.revision.collectAsStateWithLifecycle()
    val typefaceDefont = remember(fontRevision) { DanmakuFontRegistry.resolveTypeface(CommentFont.DEFONT) }
    val typefaceGothic = remember(fontRevision) { DanmakuFontRegistry.resolveTypeface(CommentFont.GOTHIC) }
    val typefaceMincho = remember(fontRevision) { DanmakuFontRegistry.resolveTypeface(CommentFont.MINCHO) }

    val fillPaint = remember(typefaceDefont) {
        Paint().apply {
            isAntiAlias = true
            style = Paint.Style.FILL
            typeface = typefaceDefont
        }
    }

    val strokePaint = remember(typefaceDefont) {
        Paint().apply {
            isAntiAlias = true
            style = Paint.Style.STROKE
            strokeJoin = Paint.Join.ROUND
            color = android.graphics.Color.BLACK
            typeface = typefaceDefont
        }
    }

    // 自分のコメント強調用の黄色ボーダー枠 Paint (ゼロアロケーションキャッシュ)
    val myBorderPaint = remember {
        Paint().apply {
            isAntiAlias = true
            style = Paint.Style.STROKE
            color = 0xFFFFEE00.toInt() // 公式準拠のイエロー (#FFEE00)
        }
    }
    val fontMetrics = remember { Paint.FontMetrics() }
    val frameScratch = remember { DanmakuFrameScratch() }
    val maxItemDurationMs = remember(renderItems) {
        renderItems.maxOfOrNull { (it.endMs - it.startMs).coerceAtLeast(0L) } ?: 0L
    }

    val canvasModifier = if (isAnimating) {
        modifier.fillMaxSize().preferredFrameRate(FrameRateCategory.High)
    } else {
        modifier.fillMaxSize()
    }

    Canvas(modifier = canvasModifier) {
        val currentPositionMs = positionProvider()
        val canvasWidth = size.width
        val canvasHeight = size.height

        if (canvasWidth <= 0f || canvasHeight <= 0f) return@Canvas

        // 仮想キャンバス (16:9 または縦型 9:16) と実キャンバスのアスペクト比を比較し、余白オフセットを算出
        val virtualWidth = if (isPortraitMode) DanmakuConfig.PORTRAIT_VIRTUAL_WIDTH else DanmakuConfig.VIRTUAL_WIDTH
        val virtualHeight = if (isPortraitMode) DanmakuConfig.PORTRAIT_VIRTUAL_HEIGHT else DanmakuConfig.VIRTUAL_HEIGHT
        val virtualAspect = virtualWidth / virtualHeight
        val canvasAspect = canvasWidth / canvasHeight

        val scale: Float
        val offsetX: Float
        val offsetY: Float

        if (canvasAspect >= virtualAspect) {
            scale = canvasHeight / virtualHeight
            val scaledWidth = virtualWidth * scale
            offsetX = (canvasWidth - scaledWidth) / 2f
            offsetY = 0f
        } else {
            scale = canvasWidth / virtualWidth
            val scaledHeight = virtualHeight * scale
            offsetX = 0f
            offsetY = (canvasHeight - scaledHeight) / 2f
        }

        val globalAlpha = settings.alpha.coerceIn(0f, 1f)

        drawContext.canvas.nativeCanvas.withSave {
            clipRect(0f, 0f, canvasWidth, canvasHeight)

            // 二分探索で現在の再生位置に関連する範囲のみを高速走査 (I-04)
            val minStartMs = currentPositionMs - maxItemDurationMs
            var low = 0
            var high = renderItems.size - 1
            var startIndex = renderItems.size
            while (low <= high) {
                val mid = (low + high) ushr 1
                if (renderItems[mid].startMs >= minStartMs) {
                    startIndex = mid
                    high = mid - 1
                } else {
                    low = mid + 1
                }
            }

            // 公式準拠の FIFO 押し出し（最新優先）＆ Z 順（OWNER 背面 → MAIN/EASY 前面、vposMs → no 昇順）をゼロアロケーション選定
            selectVisibleFrameIndices(
                renderItems = renderItems,
                startIndex = startIndex,
                currentPositionMs = currentPositionMs,
                settings = settings,
                scratch = frameScratch,
            )
            val visibleIndices = frameScratch.indices
            for (v in 0 until frameScratch.size) {
                val item = renderItems[visibleIndices[v]]

                val realTextWidth = item.textWidth * scale
                val realX = if (item.comment.position != CommentPosition.NAKA) {
                    offsetX + ((virtualWidth * scale) - realTextWidth) / 2f
                } else {
                    val virtualX = item.calculateVirtualX(currentPositionMs, item.appliedSpeedScale)
                    offsetX + (virtualX * scale)
                }
                val baseRealY = offsetY + (item.virtualY * scale)

                // 画面外（左右にはみ出しすぎている場合）はクリップして描画負荷を低減
                if (realX + realTextWidth < -50f || realX > canvasWidth + 50f) {
                    continue
                }

                val realFontSize = item.fontSize * scale
                val realLineHeight = item.lineHeight * scale
                val strokeWidth = DanmakuConfig.STROKE_THICKNESS * scale

                // フォント設定 (defont / gothic / mincho) のキャッシュ適用 (同一インスタンス時は再代入をスキップ)
                val targetTypeface = when (item.comment.font) {
                    CommentFont.DEFONT -> typefaceDefont
                    CommentFont.GOTHIC -> typefaceGothic
                    CommentFont.MINCHO -> typefaceMincho
                }
                if (fillPaint.typeface !== targetTypeface) {
                    fillPaint.typeface = targetTypeface
                    strokePaint.typeface = targetTypeface
                }

                // 不透明度計算 (半透明コマンド _live および 8 桁 HEX のアルファ値に対応)
                val commentColor = item.comment.colorInt
                val colorAlpha = android.graphics.Color.alpha(commentColor) / 255f
                val commentAlpha = if (item.comment.isTranslucent) 0.5f else 1.0f
                val finalAlpha = (globalAlpha * commentAlpha * colorAlpha * 255f).roundToInt().coerceIn(0, 255)
                val strokeAlpha = (finalAlpha * DanmakuConfig.STROKE_ALPHA_RATIO).roundToInt().coerceIn(0, 255)

                // 公式 getShadowColor 準拠: 純黒 (#000000) のみ白縁取り、それ以外は黒縁取り
                val isPureBlack = (commentColor and 0x00FFFFFF) == 0
                val targetStrokeColor = if (isPureBlack) android.graphics.Color.WHITE else android.graphics.Color.BLACK
                if (strokePaint.color != targetStrokeColor) {
                    strokePaint.color = targetStrokeColor
                }

                // 縁取り (アウトライン: 公式準拠 2.8px・alpha 0.4)
                strokePaint.textSize = realFontSize
                strokePaint.strokeWidth = strokeWidth
                strokePaint.alpha = strokeAlpha

                // 本体塗りつぶし色
                fillPaint.textSize = realFontSize
                fillPaint.color = commentColor
                fillPaint.alpha = finalAlpha

                // 複数行コメント (CA) の行ごとの描画（公式 measureHeight の charSize 基準で垂直中央補正＋インデックスループ）
                fillPaint.getFontMetrics(fontMetrics)
                val realCharSize = realFontSize / DanmakuConfig.CHAR_TO_FONT_SIZE_RATIO
                var currentLineY = baseRealY + (realCharSize - (fontMetrics.ascent + fontMetrics.descent)) / 2f
                for (lineIndex in 0 until item.lines.size) {
                    val line = item.lines[lineIndex]
                    drawText(line, realX, currentLineY, strokePaint)
                    drawText(line, realX, currentLineY, fillPaint)
                    currentLineY += realLineHeight
                }

                // パス 3: 自分が投稿したコメントの場合は黄色い枠線を描画（自動縮小を含む実効倍率に連動）
                if (item.comment.isMyComment) {
                    val myPadScale = DanmakuScaleMetrics.resolveMyCommentBorderScale(scale, item.effectiveTextScale)
                    val padX = 4f * myPadScale
                    val padY = 2f * myPadScale
                    val boxLeft = realX - padX
                    val boxTop = baseRealY - padY
                    val boxRight = realX + realTextWidth + padX
                    val boxBottom = baseRealY + (item.totalHeight * scale) + padY
                    myBorderPaint.strokeWidth = 2.5f * myPadScale
                    myBorderPaint.alpha = finalAlpha
                    drawRect(boxLeft, boxTop, boxRight, boxBottom, myBorderPaint)
                }
            }
        }
    }
}
