package com.github.stm7128.hycohyco.player.danmaku

/**
 * 弾幕の連続 Y 座標衝突判定ヘルパー（`NAKA` および固定 `UE` / `SHITA`）。
 */
internal object DanmakuCollisionPlacer {

    /** 連続 Y 重複判定の許容誤差（公式 `getStagingY` 準拠） */
    private const val Y_OVERLAP_EPSILON = 1e-4f

    class NakaOccupancy(var topY: Float, var bottomY: Float, var tailEnterMs: Long, var endMs: Long)

    class FixedOccupancy(var topY: Float, var bottomY: Float, var endMs: Long)

    /**
     * 流れるコメント (`NAKA`) の連続 Y 空き探索（公式 `getStagingY` 準拠）。
     * - 期限切れ区間（`occ.endMs <= startMs`）をインプレース圧縮除去する。
     * - X 追い越し判定（`occ.tailEnterMs > startMs || occ.endMs > selfHeadLeaveScreenMs`）に該当する区間のみを衝突対象とする。
     * - 満杯時は最速解消（`minBy { it.tailEnterMs }`）区間へ決定論的フォールバックし、区間数を抑えつつクランプする。
     */
    fun assignContinuousNakaY(
        startMs: Long,
        endMs: Long,
        durationMs: Long,
        totalHeight: Float,
        textWidth: Float,
        occupancies: MutableList<NakaOccupancy>,
        virtualWidth: Float,
        usableTop: Float,
        usableBottom: Float,
    ): Float {
        removeExpiredNakaInPlace(occupancies, startMs)

        // 公式 getStagingY 準拠: 画面高超過コメントは上下中央配置
        val usableHeight = usableBottom - usableTop
        if (totalHeight >= usableHeight) {
            return usableTop - (totalHeight - usableHeight) / 2f
        }

        val speed = (virtualWidth + textWidth) / durationMs.toFloat().coerceAtLeast(1f)
        val selfTailEnterMs = startMs + (textWidth / speed).toLong()
        val selfHeadLeaveScreenMs = startMs + (virtualWidth / speed).toLong()
        val maxAllowedY = (usableBottom - totalHeight).coerceAtLeast(usableTop)

        var candidateY = usableTop
        var found = false
        while (candidateY + totalHeight <= usableBottom + Y_OVERLAP_EPSILON) {
            var bumpedTo: Float? = null
            for (i in 0 until occupancies.size) {
                val occ = occupancies[i]
                if (!nakaCollidesInTime(occ, startMs, selfHeadLeaveScreenMs)) continue
                val overlapsY = candidateY < occ.bottomY - Y_OVERLAP_EPSILON &&
                    occ.topY < candidateY + totalHeight - Y_OVERLAP_EPSILON
                if (overlapsY) {
                    if (bumpedTo == null || occ.bottomY > bumpedTo) {
                        bumpedTo = occ.bottomY
                    }
                }
            }
            if (bumpedTo == null) {
                found = true
                break
            }
            candidateY = bumpedTo
        }

        if (found) {
            val resolvedY = candidateY.coerceIn(usableTop, maxAllowedY)
            insertNakaSorted(occupancies, NakaOccupancy(resolvedY, resolvedY + totalHeight, selfTailEnterMs, endMs))
            return resolvedY
        }

        val fallbackIdx = findEarliestNakaReleaseIndex(occupancies, startMs, selfHeadLeaveScreenMs)
        if (fallbackIdx < 0) {
            val resolvedY = usableTop.coerceIn(usableTop, maxAllowedY)
            insertNakaSorted(occupancies, NakaOccupancy(resolvedY, resolvedY + totalHeight, selfTailEnterMs, endMs))
            return resolvedY
        }

        val fallbackOcc = occupancies[fallbackIdx]
        val resolvedY = fallbackOcc.topY.coerceIn(usableTop, maxAllowedY)
        fallbackOcc.topY = minOf(fallbackOcc.topY, resolvedY)
        fallbackOcc.bottomY = maxOf(fallbackOcc.bottomY, resolvedY + totalHeight)
        fallbackOcc.tailEnterMs = maxOf(fallbackOcc.tailEnterMs, selfTailEnterMs)
        fallbackOcc.endMs = maxOf(fallbackOcc.endMs, endMs)
        fixNakaOrderAround(occupancies, fallbackIdx)
        return resolvedY
    }

    /**
     * 上固定 (`UE`) / 下固定 (`SHITA`) の連続 Y 区間衝突判定。
     * - 占有リストは常に整列順（`UE`: `topY` 昇順 / `SHITA`: `bottomY` 降順）を維持し、毎回のソートを行わない。
     * - 期限切れ区間（`occ.endMs <= startMs`）はインプレース圧縮除去する。
     * - 先行固定コメントの残存時間が `FIXED_REUSE_GRACE_MS`（200ms）以下の場合は衝突とみなさず同じ位置を再利用可能にする。
     * - 満杯時は最速終了区間へ占有統合し、区間数が無限膨張しない。
     */
    fun assignContinuousFixedY(
        startMs: Long,
        endMs: Long,
        totalHeight: Float,
        occupancies: MutableList<FixedOccupancy>,
        isBottomUp: Boolean,
        usableTop: Float,
        usableBottom: Float,
    ): Float {
        removeExpiredFixedInPlace(occupancies, startMs)

        // 公式 getStagingY 準拠: 画面高超過コメントは UE=上端 / SHITA=下端配置
        val usableHeight = usableBottom - usableTop
        if (totalHeight >= usableHeight) {
            return if (isBottomUp) usableBottom - totalHeight else usableTop
        }

        val maxAllowedY = (usableBottom - totalHeight).coerceAtLeast(usableTop)
        var candidateY: Float? = null
        var insertIndex = occupancies.size

        if (!isBottomUp) {
            var cursor = usableTop
            for (i in 0 until occupancies.size) {
                val occ = occupancies[i]
                if (occ.endMs - startMs <= DanmakuConfig.FIXED_REUSE_GRACE_MS) continue
                if (cursor + totalHeight <= occ.topY + Y_OVERLAP_EPSILON) {
                    candidateY = cursor
                    insertIndex = i
                    break
                }
                if (occ.bottomY > cursor) cursor = occ.bottomY
            }
            if (candidateY == null && cursor + totalHeight <= usableBottom + Y_OVERLAP_EPSILON) {
                candidateY = cursor
                insertIndex = occupancies.size
            }
        } else {
            var cursorBottom = usableBottom
            for (i in 0 until occupancies.size) {
                val occ = occupancies[i]
                if (occ.endMs - startMs <= DanmakuConfig.FIXED_REUSE_GRACE_MS) continue
                val topCandidate = cursorBottom - totalHeight
                if (topCandidate >= occ.bottomY - Y_OVERLAP_EPSILON) {
                    candidateY = topCandidate
                    insertIndex = i
                    break
                }
                if (occ.topY < cursorBottom) cursorBottom = occ.topY
            }
            if (candidateY == null && cursorBottom - totalHeight >= usableTop - Y_OVERLAP_EPSILON) {
                candidateY = cursorBottom - totalHeight
                insertIndex = occupancies.size
            }
        }

        if (candidateY != null) {
            val resolvedY = candidateY.coerceIn(usableTop, maxAllowedY)
            val safeIndex = insertIndex.coerceIn(0, occupancies.size)
            occupancies.add(safeIndex, FixedOccupancy(topY = resolvedY, bottomY = resolvedY + totalHeight, endMs = endMs))
            fixFixedOrderAround(occupancies, safeIndex, isBottomUp)
            return resolvedY
        }

        val fallbackIdx = findEarliestEndingFixedIndex(occupancies)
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
        fixFixedOrderAround(occupancies, fallbackIdx, isBottomUp)
        return resolvedY
    }

    private fun nakaCollidesInTime(
        occ: NakaOccupancy,
        startMs: Long,
        selfHeadLeaveScreenMs: Long,
    ): Boolean = occ.tailEnterMs > startMs || occ.endMs > selfHeadLeaveScreenMs

    private fun removeExpiredNakaInPlace(occupancies: MutableList<NakaOccupancy>, startMs: Long) {
        var writeIdx = 0
        for (readIdx in 0 until occupancies.size) {
            val occ = occupancies[readIdx]
            if (occ.endMs > startMs) { if (writeIdx != readIdx) occupancies[writeIdx] = occ; writeIdx++ }
        }
        while (occupancies.size > writeIdx) occupancies.removeAt(occupancies.lastIndex)
    }

    private fun insertNakaSorted(occupancies: MutableList<NakaOccupancy>, entry: NakaOccupancy) {
        var idx = occupancies.size
        for (i in 0 until occupancies.size) {
            if (entry.topY < occupancies[i].topY) {
                idx = i
                break
            }
        }
        occupancies.add(idx, entry)
    }

    private fun findEarliestNakaReleaseIndex(
        occupancies: List<NakaOccupancy>,
        startMs: Long,
        selfHeadLeaveScreenMs: Long,
    ): Int {
        var bestIdx = -1
        var bestTailEnterMs = Long.MAX_VALUE
        for (i in 0 until occupancies.size) {
            val occ = occupancies[i]
            if (!nakaCollidesInTime(occ, startMs, selfHeadLeaveScreenMs)) continue
            if (occ.tailEnterMs < bestTailEnterMs) {
                bestTailEnterMs = occ.tailEnterMs
                bestIdx = i
            }
        }
        if (bestIdx >= 0) return bestIdx
        for (i in 0 until occupancies.size) {
            val tailEnterMs = occupancies[i].tailEnterMs
            if (tailEnterMs < bestTailEnterMs) {
                bestTailEnterMs = tailEnterMs
                bestIdx = i
            }
        }
        return bestIdx
    }

    private fun fixNakaOrderAround(occupancies: MutableList<NakaOccupancy>, startIndex: Int) {
        var idx = startIndex
        while (idx > 0 && occupancies[idx].topY < occupancies[idx - 1].topY) {
            val tmp = occupancies[idx - 1]
            occupancies[idx - 1] = occupancies[idx]
            occupancies[idx] = tmp
            idx--
        }
        while (idx < occupancies.lastIndex && occupancies[idx + 1].topY < occupancies[idx].topY) {
            val tmp = occupancies[idx + 1]
            occupancies[idx + 1] = occupancies[idx]
            occupancies[idx] = tmp
            idx++
        }
    }

    private fun removeExpiredFixedInPlace(occupancies: MutableList<FixedOccupancy>, startMs: Long) {
        var writeIdx = 0
        for (readIdx in 0 until occupancies.size) {
            val occ = occupancies[readIdx]
            if (occ.endMs > startMs) { if (writeIdx != readIdx) occupancies[writeIdx] = occ; writeIdx++ }
        }
        while (occupancies.size > writeIdx) occupancies.removeAt(occupancies.lastIndex)
    }

    private fun findEarliestEndingFixedIndex(occupancies: List<FixedOccupancy>): Int {
        var bestIdx = -1
        var bestEndMs = Long.MAX_VALUE
        for (i in 0 until occupancies.size) {
            val endMs = occupancies[i].endMs
            if (endMs < bestEndMs) {
                bestEndMs = endMs
                bestIdx = i
            }
        }
        return bestIdx
    }

    private fun fixFixedOrderAround(occupancies: MutableList<FixedOccupancy>, startIndex: Int, isBottomUp: Boolean) {
        var idx = startIndex
        fun precedes(a: FixedOccupancy, b: FixedOccupancy) = if (!isBottomUp) a.topY < b.topY else a.bottomY > b.bottomY
        while (idx > 0 && precedes(occupancies[idx], occupancies[idx - 1])) {
            val tmp = occupancies[idx - 1]
            occupancies[idx - 1] = occupancies[idx]
            occupancies[idx] = tmp
            idx--
        }
        while (idx < occupancies.lastIndex && precedes(occupancies[idx + 1], occupancies[idx])) {
            val tmp = occupancies[idx + 1]
            occupancies[idx + 1] = occupancies[idx]
            occupancies[idx] = tmp
            idx++
        }
    }
}
