package com.github.stm7128.hycohyco.player.danmaku

import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.domain.model.CommentPosition

/**
 * 事前レイアウト計算済みの描画用コメントアイテム
 *
 * @property comment 元のドメインコメント
 * @property lines 改行分割されたテキスト行
 * @property startMs 描画生存開始時刻 (ミリ秒・16:9 `NAKA` は `vStagingMs`、それ以外は `vStartMs`)
 * @property endMs 描画生存終了時刻 (ミリ秒・16:9 `NAKA` は `vRemoveMs`、それ以外は `vEndMs`)
 * @property fontSize 仮想座標系でのフォントサイズ (px)
 * @property lineHeight 仮想座標系での行高 (px)
 * @property textWidth 仮想座標系での最大行幅 (px)
 * @property totalHeight 仮想座標系での全行合計高さ (px)
 * @property appliedScale レイアウト計算時に適用済みのユーザー設定文字倍率
 * @property appliedSpeedScale レイアウト計算時に適用済みの流れる速度倍率
 * @property effectiveTextScale 自動縮小を含めた実効文字倍率（自コメント枠線等に使用）
 * @property moveStartX 流れるコメントの基準開始仮想 X 座標（16:9 は `597.5f`、縦型は `420f`）
 * @property moveTravelWidth 流れるコメントの基準移動幅（16:9 は `512f`、縦型は `480f`）
 * @property vStartMs 移動基準開始時刻 (ミリ秒・16:9 `NAKA` は `vposMs - preAppearMs`)
 * @property vEndMs 移動基準終了時刻 (ミリ秒・16:9 `NAKA` は `vStartMs + durationMs`)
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
    val vStartMs: Long = startMs,
    val vEndMs: Long = endMs,
) {
    /**
     * 指定された再生時刻 [currentMs] と速度倍率 [speedScale] における仮想 X 座標を算出する。
     * 公式 `nvpc_next` 準拠で `NAKA` は `vStartMs..vEndMs` 基準の等速直線運動（クランプなし外挿）を行う。
     */
    fun calculateVirtualX(currentMs: Long, speedScale: Float = appliedSpeedScale): Float {
        return when (comment.position) {
            CommentPosition.NAKA -> {
                val elapsed = currentMs - vStartMs
                val baseDuration = (vEndMs - vStartMs).coerceAtLeast(1L).toFloat()
                val targetSpeed = DanmakuScaleMetrics.normalizeSpeedScale(speedScale)
                val layoutSpeed = DanmakuScaleMetrics.normalizeSpeedScale(appliedSpeedScale)
                val relativeSpeed = (targetSpeed / layoutSpeed).coerceAtLeast(0.1f)
                val duration = (baseDuration / relativeSpeed).coerceAtLeast(1f)
                val progress = elapsed / duration
                val targetX = moveStartX - moveTravelWidth - textWidth
                moveStartX + (targetX - moveStartX) * progress
            }
            CommentPosition.UE, CommentPosition.SHITA -> {
                // 画面中央揃え
                (virtualCanvasWidth - textWidth) / 2f
            }
        }
    }
}
