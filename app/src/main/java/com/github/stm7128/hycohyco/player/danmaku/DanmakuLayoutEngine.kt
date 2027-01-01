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

    /** 公式 `data.comment.layers` 準拠のレイヤー別占有リスト保持（`OWNER` 背面 / `MAIN`・`EASY` 前面の 2 レイヤー） */
    private class ForkOccupancies {
        val naka = mutableListOf<DanmakuCollisionPlacer.NakaOccupancy>()
        val ue = mutableListOf<DanmakuCollisionPlacer.FixedOccupancy>()
        val shita = mutableListOf<DanmakuCollisionPlacer.FixedOccupancy>()
    }

    /** 配置前のタイミング算出済みエントリ（公式 `E_.sort` 準拠で `startMs` 昇順配置するための軽量保持） */
    private class StagedComment(
        val comment: CommentItem,
        val vStartMs: Long,
        val vEndMs: Long,
        val startMs: Long,
        val endMs: Long,
    )

    private val STAGING_COMPARATOR = compareBy<StagedComment>({ it.startMs }, { it.comment.no })
    private val RENDER_COMPARATOR = compareBy<DanmakuRenderItem>(
        { it.startMs },
        { forkLayerOrder(it.comment.fork) },
        { it.comment.vposMs },
        { it.comment.no },
    )

    /** 公式 watch API `data.comment.layers` 準拠のレイヤー Z 順（index 0: `OWNER` 背面 → index 1: `MAIN`/`EASY` 前面） */
    private fun forkLayerOrder(fork: CommentFork): Int = when (fork) {
        CommentFork.OWNER -> 0
        CommentFork.MAIN, CommentFork.EASY -> 1
    }

    /**
     * 生のコメントリストから、衝突回避連続 Y 配置および表示設定（文字倍率・速度倍率・表示領域）を適用した描画アイテム一覧を生成する。
     * `isInvisible` のコメントは除外し、公式 `w_` 準拠の終盤前倒し（`contentLengthMs` 指定時）と `vStagingMs` (`startMs`) / `no` 昇順で
     * 2 レイヤー（`OWNER` 背面 / `MAIN`・`EASY` 前面）別に独立配置した後に整列する。
     */
    fun buildRenderItems(
        comments: List<CommentItem>,
        isPortraitMode: Boolean = false,
        settings: DanmakuDisplaySettings = DanmakuDisplaySettings(),
        measureLineWidth: (String, Float, CommentFont) -> Float = DanmakuScaleMetrics::estimateLineWidth,
        contentLengthMs: Long? = null,
    ): List<DanmakuRenderItem> {
        val scaleSpec = DanmakuScaleMetrics.fromSettings(settings)
        val virtualWidth = if (isPortraitMode) DanmakuConfig.PORTRAIT_VIRTUAL_WIDTH else DanmakuConfig.VIRTUAL_WIDTH
        val moveTravelWidth = if (isPortraitMode) DanmakuConfig.PORTRAIT_BASE_WIDTH else DanmakuConfig.BASE_WIDTH
        val moveStartX = (virtualWidth + moveTravelWidth) / 2f
        val (usableTop, usableBottom) = DanmakuScaleMetrics.resolveUsableBounds(isPortraitMode, scaleSpec.areaMode)
        val usableHeight = (usableBottom - usableTop).coerceAtLeast(1f)

        val ownerOccupancies = ForkOccupancies()
        val viewerOccupancies = ForkOccupancies()
        val preAppearMs = DanmakuScaleMetrics.resolvePreAppearMs(scaleSpec.speedScale)
        val frontAdjustMs = if (isPortraitMode) 0L else DanmakuScaleMetrics.resolveFrontAdjustStagingMs(scaleSpec.speedScale)
        val behindAdjustMs = if (isPortraitMode) 0L else DanmakuScaleMetrics.resolveBehindAdjustViewMs(scaleSpec.speedScale)
        val validContentLengthMs = contentLengthMs?.takeIf { it > 0L }

        val stagedComments = ArrayList<StagedComment>(comments.size)
        for (comment in comments) {
            if (comment.isInvisible) continue
            val durationMs = DanmakuScaleMetrics.resolveDurationMs(
                position = comment.position,
                speedScale = scaleSpec.speedScale,
                customDurationMs = comment.customDurationMs,
                isPortraitMode = isPortraitMode,
            )
            val isNaka = comment.position == CommentPosition.NAKA
            var vStartMs = if (isNaka) comment.vposMs - preAppearMs else comment.vposMs
            var vEndMs = vStartMs + durationMs
            // 公式 w_ 準拠: 動画終盤（vEndMs > contentLengthMs）は動画終了と同時に見終わるよう前倒し
            if (validContentLengthMs != null && vEndMs > validContentLengthMs) {
                vEndMs = validContentLengthMs
                vStartMs = validContentLengthMs - durationMs
            }
            val startMs = if (isNaka) vStartMs - frontAdjustMs else vStartMs
            val endMs = if (isNaka) vEndMs + behindAdjustMs else vEndMs
            stagedComments.add(StagedComment(comment, vStartMs, vEndMs, startMs, endMs))
        }
        stagedComments.sortWith(STAGING_COMPARATOR)

        val renderItems = ArrayList<DanmakuRenderItem>(stagedComments.size)
        for (staged in stagedComments) {
            val comment = staged.comment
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

            val forkOccupancies = when (comment.fork) {
                CommentFork.OWNER -> ownerOccupancies
                CommentFork.MAIN, CommentFork.EASY -> viewerOccupancies
            }
            val targetX = moveStartX - moveTravelWidth - metrics.textWidth
            val overflowSeed = (comment.no * 31L) xor (comment.vposMs * 131L) xor comment.id.hashCode().toLong()

            val virtualY = when (comment.position) {
                CommentPosition.NAKA -> DanmakuCollisionPlacer.assignContinuousNakaY(
                    vStartMs = staged.vStartMs,
                    vEndMs = staged.vEndMs,
                    initialX = moveStartX,
                    targetX = targetX,
                    totalHeight = metrics.totalHeight,
                    textWidth = metrics.textWidth,
                    occupancies = forkOccupancies.naka,
                    usableTop = usableTop,
                    usableBottom = usableBottom,
                    overflowSeed = overflowSeed,
                )
                CommentPosition.UE -> DanmakuCollisionPlacer.assignContinuousFixedY(
                    startMs = staged.vStartMs,
                    endMs = staged.vEndMs,
                    totalHeight = metrics.totalHeight,
                    occupancies = forkOccupancies.ue,
                    isBottomUp = false,
                    usableTop = usableTop,
                    usableBottom = usableBottom,
                    overflowSeed = overflowSeed,
                )
                CommentPosition.SHITA -> DanmakuCollisionPlacer.assignContinuousFixedY(
                    startMs = staged.vStartMs,
                    endMs = staged.vEndMs,
                    totalHeight = metrics.totalHeight,
                    occupancies = forkOccupancies.shita,
                    isBottomUp = true,
                    usableTop = usableTop,
                    usableBottom = usableBottom,
                    overflowSeed = overflowSeed,
                )
            }

            renderItems.add(
                DanmakuRenderItem(
                    comment = comment,
                    lines = lines,
                    startMs = staged.startMs,
                    endMs = staged.endMs,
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
                    vStartMs = staged.vStartMs,
                    vEndMs = staged.vEndMs,
                ),
            )
        }

        renderItems.sortWith(RENDER_COMPARATOR)
        return renderItems
    }
}
