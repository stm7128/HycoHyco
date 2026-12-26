package com.github.stm7128.hycohyco.ui.player

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.CommentItem
import kotlin.math.abs

/**
 * 弾幕ヒートマップから抽出された盛り上がりピーク情報
 *
 * @property bucketIndex ヒートマップ密度配列内のバケットインデックス
 * @property peakPositionMs ピーク中心の再生時刻 (ミリ秒)
 * @property jumpPositionMs ジャンプ着地時刻 (ピークの 2 秒前、0ms 以上)
 * @property density 正規化済み密度 (0.0f 〜 1.0f)
 */
data class DanmakuHighlightPeak(
    val bucketIndex: Int,
    val peakPositionMs: Long,
    val jumpPositionMs: Long,
    val density: Float
)

/**
 * 弾幕盛り上がりヒートマップの集計・正規化および波形描画ヘルパー
 */
object DanmakuHeatmapHelper {

    /** ヒートマップの分割バケット数 (横解像度) */
    const val BUCKET_COUNT = 60

    /** ピーク候補として採用する最小密度しきい値 */
    const val HIGHLIGHT_MIN_DENSITY = 0.55f

    /** 抽出するピークの最大件数 */
    const val HIGHLIGHT_MAX_COUNT = 5

    /** ピーク間の最小間隔下限 (ミリ秒) */
    const val HIGHLIGHT_MIN_GAP_MS = 15_000L

    /** ピーク時刻から手前へ着地させるオフセット (ミリ秒) */
    const val HIGHLIGHT_PRE_JUMP_MS = 2_000L

    /** 次のピーク探索時に現在位置へ加算する先読み余裕 (ミリ秒) */
    const val HIGHLIGHT_NEXT_LOOKAHEAD_MS = 2_000L

    private const val HIGHLIGHT_GAP_DIVISOR = 10L

    /**
     * コメント一覧と動画長から、0.0f〜1.0f に正規化されたヒートマップ密度配列を計算する
     */
    fun calculateHeatmapDensity(comments: List<CommentItem>, durationMs: Long): FloatArray {
        if (comments.isEmpty() || durationMs <= 0L) return FloatArray(0)

        val rawCounts = IntArray(BUCKET_COUNT)
        val bucketDuration = durationMs.toFloat() / BUCKET_COUNT

        for (comment in comments) {
            val idx = (comment.vposMs / bucketDuration).toInt().coerceIn(0, BUCKET_COUNT - 1)
            rawCounts[idx]++
        }

        // 3点移動平均によるスムージング
        val smoothed = FloatArray(BUCKET_COUNT)
        for (i in 0 until BUCKET_COUNT) {
            val prev = if (i > 0) rawCounts[i - 1].toFloat() else rawCounts[i].toFloat()
            val curr = rawCounts[i].toFloat()
            val next = if (i < BUCKET_COUNT - 1) rawCounts[i + 1].toFloat() else rawCounts[i].toFloat()
            smoothed[i] = (prev * 0.25f) + (curr * 0.5f) + (next * 0.25f)
        }

        val maxVal = smoothed.maxOrNull() ?: 0f
        if (maxVal <= 0f) return FloatArray(0)

        return FloatArray(BUCKET_COUNT) { i ->
            (smoothed[i] / maxVal).coerceIn(0f, 1f)
        }
    }

    /**
     * 正規化済みヒートマップ密度配列から盛り上がりピークを最大 5 件抽出する
     *
     * 局所最大（前後バケット以上）かつ [HIGHLIGHT_MIN_DENSITY] 以上のバケットを候補とし、
     * 密度降順に並べて最小間隔 [HIGHLIGHT_MIN_GAP_MS] または動画長の 1/10 のうち大きい方未満の
     * 近接候補を除外しながら採用し、最後に時刻昇順で返す。
     */
    fun extractHighlightPeaks(density: FloatArray, durationMs: Long): List<DanmakuHighlightPeak> {
        if (density.isEmpty() || durationMs <= 0L) return emptyList()

        val bucketDurationMs = durationMs.toFloat() / density.size
        val candidates = ArrayList<DanmakuHighlightPeak>()
        for (i in density.indices) {
            val curr = density[i]
            if (!curr.isFinite() || curr < HIGHLIGHT_MIN_DENSITY) continue
            val gePrev = i == 0 || curr >= density[i - 1]
            val geNext = i == density.lastIndex || curr >= density[i + 1]
            if (!gePrev || !geNext) continue
            val peakPositionMs = ((i + 0.5f) * bucketDurationMs).toLong().coerceIn(0L, durationMs)
            val jumpPositionMs = (peakPositionMs - HIGHLIGHT_PRE_JUMP_MS).coerceAtLeast(0L)
            candidates.add(
                DanmakuHighlightPeak(
                    bucketIndex = i,
                    peakPositionMs = peakPositionMs,
                    jumpPositionMs = jumpPositionMs,
                    density = curr
                )
            )
        }
        if (candidates.isEmpty()) return emptyList()

        candidates.sortWith(
            compareByDescending<DanmakuHighlightPeak> { it.density }
                .thenBy { it.bucketIndex }
        )

        val minGapMs = maxOf(HIGHLIGHT_MIN_GAP_MS, durationMs / HIGHLIGHT_GAP_DIVISOR)
        val selected = ArrayList<DanmakuHighlightPeak>(HIGHLIGHT_MAX_COUNT)
        for (candidate in candidates) {
            if (selected.size >= HIGHLIGHT_MAX_COUNT) break
            val isTooClose = selected.any { abs(it.peakPositionMs - candidate.peakPositionMs) < minGapMs }
            if (!isTooClose) {
                selected.add(candidate)
            }
        }
        selected.sortBy { it.peakPositionMs }
        return selected
    }

    /**
     * 現在再生位置から次にジャンプすべき盛り上がりピークの着地時刻を返す
     *
     * 末尾付近で該当ピークがない場合は先頭ピークへ循環する。
     */
    fun findNextHighlightJumpMs(
        peaks: List<DanmakuHighlightPeak>,
        currentPositionMs: Long
    ): Long? {
        if (peaks.isEmpty()) return null
        return peaks.firstOrNull {
            it.jumpPositionMs - currentPositionMs > HIGHLIGHT_NEXT_LOOKAHEAD_MS
        }?.jumpPositionMs ?: peaks.first().jumpPositionMs
    }

    private val cachedPath = Path()
    private var cachedBrush: Brush? = null
    private var cachedBrushAccentColor: Color = Color.Unspecified
    private var cachedBrushTopY: Float = Float.NaN
    private var cachedBrushBottomY: Float = Float.NaN

    private fun resolvePlayedWaveBrush(accentColor: Color, topY: Float, bottomY: Float): Brush {
        val current = cachedBrush
        if (current != null &&
            cachedBrushAccentColor == accentColor &&
            cachedBrushTopY == topY &&
            cachedBrushBottomY == bottomY
        ) {
            return current
        }
        val created = Brush.verticalGradient(
            colors = listOf(
                lerp(accentColor, Color.White, 0.25f).copy(alpha = 0.70f),
                accentColor.copy(alpha = 0.45f)
            ),
            startY = topY,
            endY = bottomY
        )
        cachedBrush = created
        cachedBrushAccentColor = accentColor
        cachedBrushTopY = topY
        cachedBrushBottomY = bottomY
        return created
    }

    /**
     * シークバー上部に滑らかな弾幕盛り上がり波形を描画する
     *
     * @param density 0.0f〜1.0f の密度配列
     * @param playedRatio 再生済み割合 (0.0f〜1.0f)
     * @param topY 波形の上端 Y 座標
     * @param bottomY 波形の下端 (シークバー上端) Y 座標
     * @param accentColor 再生済み領域のベースアクセント色
     * @param highlightPeaks 波形頂点へ重ねて描画する盛り上がりピーク一覧
     */
    fun DrawScope.drawHeatmapWave(
        density: FloatArray,
        playedRatio: Float,
        topY: Float,
        bottomY: Float,
        accentColor: Color,
        highlightPeaks: List<DanmakuHighlightPeak> = emptyList()
    ) {
        val count = minOf(density.size, BUCKET_COUNT)
        if (count < 2) return

        val width = size.width
        val maxHeight = bottomY - topY
        if (maxHeight <= 0f || width <= 0f) return

        val stepX = width / (count - 1).toFloat()

        // 1. 再利用 Path インスタンスでゼロアロケーション描画
        val fullPath = cachedPath.apply {
            reset()
            moveTo(0f, bottomY)
            for (i in 0 until count) {
                val x = i * stepX
                val h = density[i] * maxHeight
                val y = bottomY - h
                lineTo(x, y)
            }
            lineTo(width, bottomY)
            close()
        }

        // 全体波形 (控えめな白半透明)
        drawPath(
            path = fullPath,
            color = Color.White.copy(alpha = 0.22f)
        )

        // 2. 再生済み領域のクリップ＆鮮やかなアクセント色描画 (Brush キャッシュ再利用)
        if (playedRatio > 0.001f) {
            val playedWidth = (width * playedRatio).coerceIn(0f, width)
            drawContext.canvas.save()
            drawContext.canvas.clipRect(
                left = 0f,
                top = topY,
                right = playedWidth,
                bottom = bottomY
            )
            drawPath(
                path = fullPath,
                brush = resolvePlayedWaveBrush(accentColor, topY, bottomY)
            )
            drawContext.canvas.restore()
        }

        // 3. 盛り上がりピーク頂点への控えめなハイライト点描画 (ゼロアロケーション)
        if (highlightPeaks.isNotEmpty()) {
            val outlineRadius = 3.5.dp.toPx()
            val innerRadius = 2.2.dp.toPx()
            val outlineColor = accentColor.copy(alpha = 0.85f)
            val innerColor = Color.White.copy(alpha = 0.92f)
            for (i in 0 until highlightPeaks.size) {
                val idx = highlightPeaks[i].bucketIndex
                if (idx < 0 || idx >= count) continue
                val center = Offset(idx * stepX, bottomY - (density[idx] * maxHeight))
                drawCircle(color = outlineColor, radius = outlineRadius, center = center)
                drawCircle(color = innerColor, radius = innerRadius, center = center)
            }
        }
    }
}
