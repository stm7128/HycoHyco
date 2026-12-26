package com.github.stm7128.hycohyco.player.danmaku

import com.github.stm7128.hycohyco.domain.model.CommentFont
import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.domain.model.CommentPosition
import kotlin.math.max

/**
 * 弾幕の衝突回避レーン割り当ておよび CA（コメントアート）仮想レイアウトエンジン
 */
object DanmakuLayoutEngine {

    private class FixedOccupancy(
        var topY: Float,
        var bottomY: Float,
        var endMs: Long,
    )

    /**
     * 生のコメントリストから、衝突回避レーンおよび表示設定（文字倍率・速度倍率・表示領域）を適用した描画アイテム一覧を生成する。
     * `NAKA` は `[vposMs - preAppearMs, vposMs + postAppearMs)` の公式互換を目指した描画タイミングで配置する。
     */
    fun buildRenderItems(
        comments: List<CommentItem>,
        isPortraitMode: Boolean = false,
        settings: DanmakuDisplaySettings = DanmakuDisplaySettings(),
        measureLineWidth: (String, Float, CommentFont) -> Float = DanmakuScaleMetrics::estimateLineWidth,
    ): List<DanmakuRenderItem> {
        val scaleSpec = DanmakuScaleMetrics.fromSettings(settings)
        val renderItems = ArrayList<DanmakuRenderItem>(comments.size)
        val virtualWidth = if (isPortraitMode) DanmakuConfig.PORTRAIT_VIRTUAL_WIDTH else DanmakuConfig.VIRTUAL_WIDTH
        val (usableTop, usableBottom) = DanmakuScaleMetrics.resolveUsableBounds(isPortraitMode, scaleSpec.areaMode)
        val usableHeight = (usableBottom - usableTop).coerceAtLeast(1f)

        val baseLaneHeight = DanmakuScaleMetrics.resolveBaseLaneHeight(scaleSpec.textScale, isPortraitMode)
        val laneCount = DanmakuScaleMetrics.resolveLaneCount(usableHeight, baseLaneHeight)
        val nakaLaneTailEnterMs = LongArray(laneCount) { Long.MIN_VALUE }
        val nakaLaneLeaveMs = LongArray(laneCount) { Long.MIN_VALUE }

        val ueOccupancies = mutableListOf<FixedOccupancy>()
        val shitaOccupancies = mutableListOf<FixedOccupancy>()
        val preAppearMs = DanmakuScaleMetrics.resolvePreAppearMs(scaleSpec.speedScale)

        for (comment in comments) {
            val lines = comment.body.split("\n")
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

            val durationMs = DanmakuScaleMetrics.resolveDurationMs(comment.position, scaleSpec.speedScale)
            val startMs = if (comment.position == CommentPosition.NAKA) {
                comment.vposMs - preAppearMs
            } else {
                comment.vposMs
            }
            val endMs = startMs + durationMs

            val virtualY = when (comment.position) {
                CommentPosition.NAKA -> assignNakaLane(
                    startMs = startMs,
                    endMs = endMs,
                    durationMs = durationMs,
                    totalHeight = metrics.totalHeight,
                    textWidth = metrics.textWidth,
                    baseLaneHeight = baseLaneHeight,
                    laneCount = laneCount,
                    tailEnterMsArray = nakaLaneTailEnterMs,
                    leaveMsArray = nakaLaneLeaveMs,
                    virtualWidth = virtualWidth,
                    usableTop = usableTop,
                    usableBottom = usableBottom,
                )
                CommentPosition.UE -> assignContinuousFixedY(
                    startMs = startMs,
                    endMs = endMs,
                    totalHeight = metrics.totalHeight,
                    occupancies = ueOccupancies,
                    isBottomUp = false,
                    usableTop = usableTop,
                    usableBottom = usableBottom,
                )
                CommentPosition.SHITA -> assignContinuousFixedY(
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
                ),
            )
        }

        renderItems.sortBy { it.startMs }
        return renderItems
    }

    private fun assignNakaLane(
        startMs: Long,
        endMs: Long,
        durationMs: Long,
        totalHeight: Float,
        textWidth: Float,
        baseLaneHeight: Float,
        laneCount: Int,
        tailEnterMsArray: LongArray,
        leaveMsArray: LongArray,
        virtualWidth: Float,
        usableTop: Float,
        usableBottom: Float,
    ): Float {
        val speed = (virtualWidth + textWidth) / durationMs.toFloat().coerceAtLeast(1f)
        val selfTailEnterMs = startMs + (textWidth / speed).toLong()
        val selfHeadLeaveScreenMs = startMs + (virtualWidth / speed).toLong()

        val spanLanes = kotlin.math.ceil(totalHeight / baseLaneHeight.coerceAtLeast(1f))
            .toInt()
            .coerceIn(1, laneCount)
        val maxStartLane = (laneCount - spanLanes).coerceAtLeast(0)

        var bestLane = 0
        var foundAvailable = false

        for (lane in 0..maxStartLane) {
            var canUse = true
            for (offset in 0 until spanLanes) {
                val l = lane + offset
                if (tailEnterMsArray[l] > startMs || leaveMsArray[l] > selfHeadLeaveScreenMs) {
                    canUse = false
                    break
                }
            }
            if (canUse) {
                bestLane = lane
                foundAvailable = true
                break
            }
        }

        if (!foundAvailable) {
            var minTailTime = Long.MAX_VALUE
            for (lane in 0..maxStartLane) {
                var maxTailInSpan = Long.MIN_VALUE
                for (offset in 0 until spanLanes) {
                    maxTailInSpan = max(maxTailInSpan, tailEnterMsArray[lane + offset])
                }
                if (maxTailInSpan < minTailTime) {
                    minTailTime = maxTailInSpan
                    bestLane = lane
                }
            }
        }

        for (offset in 0 until spanLanes) {
            val l = bestLane + offset
            tailEnterMsArray[l] = selfTailEnterMs
            leaveMsArray[l] = endMs
        }

        val calculatedY = usableTop + (bestLane * baseLaneHeight)
        val maxAllowedY = (usableBottom - totalHeight).coerceAtLeast(usableTop)
        return calculatedY.coerceIn(usableTop, maxAllowedY)
    }

    /**
     * 上固定 (`UE`) / 下固定 (`SHITA`) の連続 Y 区間衝突判定。
     * - 占有リストは常に整列順（`UE`: `topY` 昇順 / `SHITA`: `bottomY` 降順）を維持し、毎回のソートを行わない。
     * - 期限切れ区間（`occ.endMs <= startMs`）はインプレース圧縮除去する。
     * - 満杯時は最速終了区間へ占有統合し、区間数 $K$ が無限膨張しない（$O(N \cdot K_{\max})$）。
     */
    private fun assignContinuousFixedY(
        startMs: Long,
        endMs: Long,
        totalHeight: Float,
        occupancies: MutableList<FixedOccupancy>,
        isBottomUp: Boolean,
        usableTop: Float,
        usableBottom: Float,
    ): Float {
        removeExpiredInPlace(occupancies, startMs)
        val maxAllowedY = (usableBottom - totalHeight).coerceAtLeast(usableTop)
        var candidateY: Float? = null
        var insertIndex = occupancies.size

        if (!isBottomUp) {
            var cursor = usableTop
            for (i in 0 until occupancies.size) {
                val occ = occupancies[i]
                if (cursor + totalHeight <= occ.topY) {
                    candidateY = cursor
                    insertIndex = i
                    break
                }
                if (occ.bottomY > cursor) cursor = occ.bottomY
            }
            if (candidateY == null && cursor + totalHeight <= usableBottom) {
                candidateY = cursor
                insertIndex = occupancies.size
            }
        } else {
            var cursorBottom = usableBottom
            for (i in 0 until occupancies.size) {
                val occ = occupancies[i]
                val topCandidate = cursorBottom - totalHeight
                if (topCandidate >= occ.bottomY) {
                    candidateY = topCandidate
                    insertIndex = i
                    break
                }
                if (occ.topY < cursorBottom) cursorBottom = occ.topY
            }
            if (candidateY == null && cursorBottom - totalHeight >= usableTop) {
                candidateY = cursorBottom - totalHeight
                insertIndex = occupancies.size
            }
        }

        if (candidateY != null) {
            val resolvedY = candidateY.coerceIn(usableTop, maxAllowedY)
            val safeIndex = insertIndex.coerceIn(0, occupancies.size)
            occupancies.add(safeIndex, FixedOccupancy(topY = resolvedY, bottomY = resolvedY + totalHeight, endMs = endMs))
            fixOrderAround(occupancies, safeIndex, isBottomUp)
            return resolvedY
        }

        val fallbackIdx = findEarliestEndingIndex(occupancies)
        if (fallbackIdx < 0) {
            val resolvedY = (if (isBottomUp) maxAllowedY else usableTop).coerceIn(usableTop, maxAllowedY)
            occupancies.add(FixedOccupancy(topY = resolvedY, bottomY = resolvedY + totalHeight, endMs = endMs))
            return resolvedY
        }

        val fallbackOcc = occupancies[fallbackIdx]
        val rawY = if (!isBottomUp) fallbackOcc.topY else fallbackOcc.bottomY - totalHeight
        val resolvedY = rawY.coerceIn(usableTop, maxAllowedY)
        fallbackOcc.topY = minOf(fallbackOcc.topY, resolvedY)
        fallbackOcc.bottomY = maxOf(fallbackOcc.bottomY, resolvedY + totalHeight)
        fallbackOcc.endMs = maxOf(fallbackOcc.endMs, endMs)
        fixOrderAround(occupancies, fallbackIdx, isBottomUp)
        return resolvedY
    }

    private fun removeExpiredInPlace(occupancies: MutableList<FixedOccupancy>, startMs: Long) {
        var writeIdx = 0
        for (readIdx in 0 until occupancies.size) {
            val occ = occupancies[readIdx]
            if (occ.endMs > startMs) { if (writeIdx != readIdx) occupancies[writeIdx] = occ; writeIdx++ }
        }
        while (occupancies.size > writeIdx) occupancies.removeAt(occupancies.lastIndex)
    }

    private fun findEarliestEndingIndex(occupancies: List<FixedOccupancy>): Int {
        var bestIdx = -1; var bestEndMs = Long.MAX_VALUE
        for (i in 0 until occupancies.size) {
            val endMs = occupancies[i].endMs
            if (endMs < bestEndMs) { bestEndMs = endMs; bestIdx = i }
        }
        return bestIdx
    }

    private fun fixOrderAround(occupancies: MutableList<FixedOccupancy>, startIndex: Int, isBottomUp: Boolean) {
        var idx = startIndex
        fun precedes(a: FixedOccupancy, b: FixedOccupancy) = if (!isBottomUp) a.topY < b.topY else a.bottomY > b.bottomY
        while (idx > 0 && precedes(occupancies[idx], occupancies[idx - 1])) {
            val tmp = occupancies[idx - 1]; occupancies[idx - 1] = occupancies[idx]; occupancies[idx] = tmp; idx--
        }
        while (idx < occupancies.lastIndex && precedes(occupancies[idx + 1], occupancies[idx])) {
            val tmp = occupancies[idx + 1]; occupancies[idx + 1] = occupancies[idx]; occupancies[idx] = tmp; idx++
        }
    }
}
