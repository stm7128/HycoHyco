package com.github.stm7128.hycohyco.player.danmaku

import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.domain.model.CommentPosition

/**
 * 事前レイアウト計算済みの描画用コメントアイテム
 *
 * @property comment 元のドメインコメント
 * @property lines 改行分割されたテキスト行
 * @property startMs 表示開始時刻 (ミリ秒)
 * @property endMs 表示終了時刻 (ミリ秒)
 * @property fontSize 仮想座標系でのフォントサイズ (px)
 * @property lineHeight 仮想座標系での行高 (px)
 * @property textWidth 仮想座標系での最大行幅 (px)
 * @property totalHeight 仮想座標系での全行合計高さ (px)
 * @property appliedScale レイアウト計算時に適用済みのユーザー設定文字倍率
 * @property appliedSpeedScale レイアウト計算時に適用済みの流れる速度倍率
 * @property effectiveTextScale 自動縮小を含めた実効文字倍率（自コメント枠線等に使用）
 * @property moveStartX 流れるコメントの開始仮想 X 座標（16:9 は `683f`、縦型は `420f`）
 * @property moveTravelWidth 流れるコメントの基準移動幅（16:9 は `683f`、縦型は `480f`）
 */
data class DanmakuRenderItem(
    val comment: CommentItem,
    val lines: List<String>,
    val startMs: Long,
    val endMs: Long,
    val fontSize: Float,
    val lineHeight: Float,
    val textWidth: Float,
    val totalHeight: Float,
    val virtualY: Float,
    val virtualCanvasWidth: Float = DanmakuConfig.VIRTUAL_WIDTH,
    val appliedScale: Float = DanmakuScaleMetrics.DEFAULT_SCALE,
    val appliedSpeedScale: Float = DanmakuScaleMetrics.DEFAULT_SCALE,
    val effectiveTextScale: Float = appliedScale,
    val moveStartX: Float = virtualCanvasWidth,
    val moveTravelWidth: Float = virtualCanvasWidth,
) {
    /**
     * 指定された再生時刻 [currentMs] と速度倍率 [speedScale] における仮想 X 座標を算出する
     */
    fun calculateVirtualX(currentMs: Long, speedScale: Float = appliedSpeedScale): Float {
        return when (comment.position) {
            CommentPosition.NAKA -> {
                val elapsed = currentMs - startMs
                val baseDuration = (endMs - startMs).coerceAtLeast(1L).toFloat()
                val targetSpeed = DanmakuScaleMetrics.normalizeSpeedScale(speedScale)
                val layoutSpeed = DanmakuScaleMetrics.normalizeSpeedScale(appliedSpeedScale)
                val relativeSpeed = (targetSpeed / layoutSpeed).coerceAtLeast(0.1f)
                val duration = (baseDuration / relativeSpeed).coerceAtLeast(1f)
                val progress = (elapsed / duration).coerceIn(0f, 1f)
                val totalDistance = moveTravelWidth + textWidth
                moveStartX - (totalDistance * progress)
            }
            CommentPosition.UE, CommentPosition.SHITA -> {
                // 画面中央揃え
                (virtualCanvasWidth - textWidth) / 2f
            }
        }
    }
}
