package com.github.stm7128.hycohyco.player.danmaku

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.FrameRateCategory
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.preferredFrameRate
import androidx.core.graphics.withSave
import com.github.stm7128.hycohyco.domain.model.CommentFont
import com.github.stm7128.hycohyco.domain.model.CommentFork
import com.github.stm7128.hycohyco.domain.model.CommentPosition
import com.github.stm7128.hycohyco.domain.model.normalizeMaxVisibleComments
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

    // 描画ループ外で Typeface および Paint オブジェクトを事前生成し、毎フレームの Typeface.create() 生成負荷を完全根絶
    // 公式ウェイト準拠: DEFONT=SANS_SERIF 太字, GOTHIC=SANS_SERIF 通常, MINCHO=SERIF 通常
    val typefaceDefont = remember { Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) }
    val typefaceGothic = remember { Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL) }
    val typefaceMincho = remember { Typeface.create(Typeface.SERIF, Typeface.NORMAL) }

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

            // 公式 nvpc_next 準拠: EASY（最背面）→ MAIN（中間）→ OWNER（最前面）の 3 パス走査でゼロアロケーションのまま Z 順を厳密保証
            var drawnNormalCount = 0
            for (layerPass in 0 until 3) {
                val targetFork = when (layerPass) {
                    0 -> CommentFork.EASY
                    1 -> CommentFork.MAIN
                    else -> CommentFork.OWNER
                }
                for (i in startIndex until renderItems.size) {
                    val item = renderItems[i]
                    // 未来のコメントに達したら走査を早期終了
                    if (item.startMs > currentPositionMs) {
                        break
                    }
                    if (item.comment.fork != targetFork) {
                        continue
                    }

                    // 半開区間 [startMs, endMs) で表示判定し、再レイアウト完了前は appliedSpeedScale で一貫描画する
                    if (currentPositionMs >= item.endMs) {
                        continue
                    }

                    if (!shouldDrawDanmakuItem(item, settings, drawnNormalCount)) {
                        continue
                    }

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
                    val strokeWidth = realFontSize * DanmakuConfig.STROKE_WIDTH_RATIO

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

                    // 不透明度計算 (半透明コマンド _live 対応)
                    val commentAlpha = if (item.comment.isTranslucent) 0.5f else 1.0f
                    val finalAlpha = (globalAlpha * commentAlpha * 255f).roundToInt().coerceIn(0, 255)

                    // コメント色の相対輝度判定: 黒・暗色コメントは白縁取り、通常・明色コメントは黒縁取り
                    // ITU-R BT.601 相対輝度: (299*R + 587*G + 114*B) / 1000
                    val commentColor = item.comment.colorInt
                    val r = (commentColor shr 16) and 0xFF
                    val g = (commentColor shr 8) and 0xFF
                    val b = commentColor and 0xFF
                    val isDarkColor = ((r * 299 + g * 587 + b * 114) < 60000)

                    val targetStrokeColor = if (isDarkColor) android.graphics.Color.WHITE else android.graphics.Color.BLACK
                    if (strokePaint.color != targetStrokeColor) {
                        strokePaint.color = targetStrokeColor
                    }

                    // 縁取り (アウトライン)
                    strokePaint.textSize = realFontSize
                    strokePaint.strokeWidth = strokeWidth
                    strokePaint.alpha = finalAlpha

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

                    if (!isPriorityDanmakuComment(item)) {
                        drawnNormalCount++
                    }
                }
            }
        }
    }
}

/**
 * 同時表示上限のカウント対象外となる優先コメント（投稿者コメント・自コメント）かを判定する。
 */
internal fun isPriorityDanmakuComment(item: DanmakuRenderItem): Boolean =
    item.comment.isMyComment || item.comment.fork == CommentFork.OWNER

/**
 * 固定コメント表示設定と同時表示上限に基づき、このフレームで描画すべきかを判定する。
 * 優先コメントは上限に達していても描画し、上限カウンタには含めない。
 */
internal fun shouldDrawDanmakuItem(
    item: DanmakuRenderItem,
    settings: DanmakuDisplaySettings,
    drawnNormalCount: Int
): Boolean {
    if (!settings.showFixedComments && item.comment.position != CommentPosition.NAKA) {
        return false
    }
    val limit = normalizeMaxVisibleComments(settings.maxVisibleComments)
    if (limit > 0 && !isPriorityDanmakuComment(item) && drawnNormalCount >= limit) {
        return false
    }
    return true
}
