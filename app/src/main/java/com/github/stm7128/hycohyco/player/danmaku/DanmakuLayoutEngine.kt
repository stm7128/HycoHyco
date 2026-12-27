package com.github.stm7128.hycohyco.player.danmaku

import com.github.stm7128.hycohyco.domain.model.CommentFont
import com.github.stm7128.hycohyco.domain.model.CommentFork
import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.domain.model.CommentPosition

/**
 * 弾幕の衝突回避レーン割り当ておよび CA（コメントアート）仮想レイアウトエンジン
 */
object DanmakuLayoutEngine {

    /** 公式 `getDisplayText` 準拠のタブ置換文字列（全角 em スペース 2 文字） */
    private const val TAB_REPLACEMENT = "\u2003\u2003"

    private val PLACEMENT_COMPARATOR = compareBy<CommentItem>({ it.vposMs }, { it.no })
    private val RENDER_COMPARATOR = compareBy<DanmakuRenderItem>(
        { it.startMs },
        {
            when {
                it.comment.fork == CommentFork.OWNER -> 2
                it.comment.position != CommentPosition.NAKA -> 1
                else -> 0
            }
        },
        { it.comment.no },
    )

    /**
     * 生のコメントリストから、衝突回避連続 Y 配置および表示設定（文字倍率・速度倍率・表示領域）を適用した描画アイテム一覧を生成する。
     * `isInvisible` のコメントは除外し、`vposMs` / `no` 昇順で配置後に `startMs` / レイヤー順 / `no` 昇順で整列する。
     */
    fun buildRenderItems(
        comments: List<CommentItem>,
        isPortraitMode: Boolean = false,
        settings: DanmakuDisplaySettings = DanmakuDisplaySettings(),
        measureLineWidth: (String, Float, CommentFont) -> Float = DanmakuScaleMetrics::estimateLineWidth,
    ): List<DanmakuRenderItem> {
        val scaleSpec = DanmakuScaleMetrics.fromSettings(settings)
        val sortedComments = comments.sortedWith(PLACEMENT_COMPARATOR)
        val renderItems = ArrayList<DanmakuRenderItem>(sortedComments.size)
        val virtualWidth = if (isPortraitMode) DanmakuConfig.PORTRAIT_VIRTUAL_WIDTH else DanmakuConfig.VIRTUAL_WIDTH
        val moveTravelWidth = if (isPortraitMode) DanmakuConfig.PORTRAIT_BASE_WIDTH else virtualWidth
        val moveStartX = if (isPortraitMode) (virtualWidth + moveTravelWidth) / 2f else virtualWidth
        val (usableTop, usableBottom) = DanmakuScaleMetrics.resolveUsableBounds(isPortraitMode, scaleSpec.areaMode)
        val usableHeight = (usableBottom - usableTop).coerceAtLeast(1f)

        val nakaOccupancies = mutableListOf<DanmakuCollisionPlacer.NakaOccupancy>()
        val ueOccupancies = mutableListOf<DanmakuCollisionPlacer.FixedOccupancy>()
        val shitaOccupancies = mutableListOf<DanmakuCollisionPlacer.FixedOccupancy>()
        val preAppearMs = DanmakuScaleMetrics.resolvePreAppearMs(scaleSpec.speedScale)

        for (comment in sortedComments) {
            if (comment.isInvisible) continue

            val normalizedBody = if ('\t' in comment.body) {
                comment.body.replace("\t", TAB_REPLACEMENT)
            } else {
                comment.body
            }
            val lines = normalizedBody.split("\n")
            val metrics = DanmakuScaleMetrics.computeTextMetrics(
                lines = lines,
                size = comment.size,
                position = comment.position,
                isPortraitMode = isPortraitMode,
                textScale = scaleSpec.textScale,
                virtualWidth = virtualWidth,
                usableHeight = usableHeight,
                isFull = comment.isFull,
                isEnder = comment.isEnder,
                font = comment.font,
                measureLineWidth = measureLineWidth,
            )

            val durationMs = DanmakuScaleMetrics.resolveDurationMs(
                position = comment.position,
                speedScale = scaleSpec.speedScale,
                customDurationMs = comment.customDurationMs,
                isPortraitMode = isPortraitMode,
            )
            val startMs = if (comment.position == CommentPosition.NAKA) {
                comment.vposMs - preAppearMs
            } else {
                comment.vposMs
            }
            val endMs = startMs + durationMs

            val virtualY = when (comment.position) {
                CommentPosition.NAKA -> DanmakuCollisionPlacer.assignContinuousNakaY(
                    startMs = startMs,
                    endMs = endMs,
                    durationMs = durationMs,
                    totalHeight = metrics.totalHeight,
                    textWidth = metrics.textWidth,
                    occupancies = nakaOccupancies,
                    virtualWidth = moveTravelWidth,
                    usableTop = usableTop,
                    usableBottom = usableBottom,
                )
                CommentPosition.UE -> DanmakuCollisionPlacer.assignContinuousFixedY(
                    startMs = startMs,
                    endMs = endMs,
                    totalHeight = metrics.totalHeight,
                    occupancies = ueOccupancies,
                    isBottomUp = false,
                    usableTop = usableTop,
                    usableBottom = usableBottom,
                )
                CommentPosition.SHITA -> DanmakuCollisionPlacer.assignContinuousFixedY(
                    startMs = startMs,
                    endMs = endMs,
                    totalHeight = metrics.totalHeight,
                    occupancies = shitaOccupancies,
                    isBottomUp = true,
                    usableTop = usableTop,
                    usableBottom = usableBottom,
                )
            }

            renderItems.add(
                DanmakuRenderItem(
                    comment = comment,
                    lines = lines,
                    startMs = startMs,
                    endMs = endMs,
                    fontSize = metrics.fontSize,
                    lineHeight = metrics.lineHeight,
                    textWidth = metrics.textWidth,
                    totalHeight = metrics.totalHeight,
                    virtualY = virtualY,
                    virtualCanvasWidth = virtualWidth,
                    appliedScale = scaleSpec.textScale,
                    appliedSpeedScale = scaleSpec.speedScale,
                    effectiveTextScale = metrics.effectiveTextScale,
                    moveStartX = moveStartX,
                    moveTravelWidth = moveTravelWidth,
                ),
            )
        }

        renderItems.sortWith(RENDER_COMPARATOR)
        return renderItems
    }
}
