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

    /** 公式 `i_` 準拠の改行分割正規表現（CRLF / CR / LF） */
    private val LINE_BREAK_REGEX = Regex("\\r\\n|\\r|\\n")

    /** 公式 `nvpc_next` の `s1` レイヤー別の占有リスト保持（`EASY` / `MAIN` / `OWNER` 独立） */
    private class ForkOccupancies {
        val naka = mutableListOf<DanmakuCollisionPlacer.NakaOccupancy>()
        val ue = mutableListOf<DanmakuCollisionPlacer.FixedOccupancy>()
        val shita = mutableListOf<DanmakuCollisionPlacer.FixedOccupancy>()
    }

    private val PLACEMENT_COMPARATOR = compareBy<CommentItem>({ it.vposMs }, { it.no })
    private val RENDER_COMPARATOR = compareBy<DanmakuRenderItem>(
        { it.startMs },
        { forkLayerOrder(it.comment.fork) },
        { it.comment.no },
    )

    /** 公式 `nvpc_next` 準拠のレイヤー Z 順（`EASY` 最背面 → `MAIN` 中間 → `OWNER` 最前面） */
    private fun forkLayerOrder(fork: CommentFork): Int = when (fork) {
        CommentFork.EASY -> 0
        CommentFork.MAIN -> 1
        CommentFork.OWNER -> 2
    }

    /**
     * 生のコメントリストから、衝突回避連続 Y 配置および表示設定（文字倍率・速度倍率・表示領域）を適用した描画アイテム一覧を生成する。
     * `isInvisible` のコメントは除外し、`vposMs` / `no` 昇順で `CommentFork` 別に独立配置した後に
     * `startMs` / レイヤー順（`EASY` → `MAIN` → `OWNER`） / `no` 昇順で整列する。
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
        val moveTravelWidth = if (isPortraitMode) DanmakuConfig.PORTRAIT_BASE_WIDTH else DanmakuConfig.BASE_WIDTH
        val moveStartX = (virtualWidth + moveTravelWidth) / 2f
        val (usableTop, usableBottom) = DanmakuScaleMetrics.resolveUsableBounds(isPortraitMode, scaleSpec.areaMode)
        val usableHeight = (usableBottom - usableTop).coerceAtLeast(1f)

        val easyOccupancies = ForkOccupancies()
        val mainOccupancies = ForkOccupancies()
        val ownerOccupancies = ForkOccupancies()
        val preAppearMs = DanmakuScaleMetrics.resolvePreAppearMs(scaleSpec.speedScale)
        val frontAdjustMs = if (isPortraitMode) 0L else DanmakuScaleMetrics.resolveFrontAdjustStagingMs(scaleSpec.speedScale)
        val behindAdjustMs = if (isPortraitMode) 0L else DanmakuScaleMetrics.resolveBehindAdjustViewMs(scaleSpec.speedScale)

        for (comment in sortedComments) {
            if (comment.isInvisible) continue

            val normalizedBody = if ('\t' in comment.body) {
                comment.body.replace("\t", TAB_REPLACEMENT)
            } else {
                comment.body
            }
            val lines = normalizedBody.split(LINE_BREAK_REGEX)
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
            val vStartMs = if (comment.position == CommentPosition.NAKA) {
                comment.vposMs - preAppearMs
            } else {
                comment.vposMs
            }
            val vEndMs = vStartMs + durationMs
            val startMs = if (comment.position == CommentPosition.NAKA) vStartMs - frontAdjustMs else vStartMs
            val endMs = if (comment.position == CommentPosition.NAKA) vEndMs + behindAdjustMs else vEndMs

            val forkOccupancies = when (comment.fork) {
                CommentFork.EASY -> easyOccupancies
                CommentFork.MAIN -> mainOccupancies
                CommentFork.OWNER -> ownerOccupancies
            }
            val targetX = moveStartX - moveTravelWidth - metrics.textWidth

            val virtualY = when (comment.position) {
                CommentPosition.NAKA -> DanmakuCollisionPlacer.assignContinuousNakaY(
                    vStartMs = vStartMs,
                    vEndMs = vEndMs,
                    initialX = moveStartX,
                    targetX = targetX,
                    totalHeight = metrics.totalHeight,
                    textWidth = metrics.textWidth,
                    occupancies = forkOccupancies.naka,
                    usableTop = usableTop,
                    usableBottom = usableBottom,
                )
                CommentPosition.UE -> DanmakuCollisionPlacer.assignContinuousFixedY(
                    startMs = vStartMs,
                    endMs = vEndMs,
                    totalHeight = metrics.totalHeight,
                    occupancies = forkOccupancies.ue,
                    isBottomUp = false,
                    usableTop = usableTop,
                    usableBottom = usableBottom,
                )
                CommentPosition.SHITA -> DanmakuCollisionPlacer.assignContinuousFixedY(
                    startMs = vStartMs,
                    endMs = vEndMs,
                    totalHeight = metrics.totalHeight,
                    occupancies = forkOccupancies.shita,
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
                    vStartMs = vStartMs,
                    vEndMs = vEndMs,
                ),
            )
        }

        renderItems.sortWith(RENDER_COMPARATOR)
        return renderItems
    }
}
