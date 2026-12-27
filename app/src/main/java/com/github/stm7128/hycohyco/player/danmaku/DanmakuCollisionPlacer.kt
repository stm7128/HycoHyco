package com.github.stm7128.hycohyco.player.danmaku

/**
 * 弾幕の連続 Y 座標衝突判定ヘルパー（`NAKA` および固定 `UE` / `SHITA`）。
 */
internal object DanmakuCollisionPlacer {

    /** 連続 Y 重複判定の許容誤差（公式 `getStagingY` 準拠） */
    private const val Y_OVERLAP_EPSILON = 1e-4f

    class NakaOccupancy(
        val topY: Float,
        val bottomY: Float,
        val vStartMs: Long,
        val vEndMs: Long,
        val initialX: Float,
        val targetX: Float,
        val textWidth: Float,
    )

    class FixedOccupancy(val topY: Float, val bottomY: Float, val endMs: Long)

    /**
     * 流れるコメント (`NAKA`) の連続 Y 空き探索（公式 `getStagingY` / `u(e, f)` 準拠）。
     * - 期限切れ区間（`occ.vEndMs <= vStartMs`）をインプレース圧縮除去する。
     * - 公式 `u(e, f)`（`e.initialX <= x(f, e.vStartMs) + f.width || x(e, f.vEndMs) <= f.targetX + f.width`）で衝突判定する。
     * - 満杯時も既存区間を破壊・融合せず、最速解消（尾が `initialX` を通過する時刻が最小）位置へ決定論的フォールバックして独立追加する。
     */
    fun assignContinuousNakaY(
        vStartMs: Long,
        vEndMs: Long,
        initialX: Float,
        targetX: Float,
        totalHeight: Float,
        textWidth: Float,
        occupancies: MutableList<NakaOccupancy>,
        usableTop: Float,
        usableBottom: Float,
    ): Float {
        removeExpiredNakaInPlace(occupancies, vStartMs)

        // 公式 getStagingY 準拠: 画面高超過コメントは上下中央配置
        val usableHeight = usableBottom - usableTop
        if (totalHeight >= usableHeight) {
            return usableTop - (totalHeight - usableHeight) / 2f
        }

        val maxAllowedY = (usableBottom - totalHeight).coerceAtLeast(usableTop)
        var candidateY = usableTop
        var overflow = false
        var bumped: Boolean

        do {
            bumped = false
            for (i in 0 until occupancies.size) {
                val occ = occupancies[i]
                if (!overlapsY(candidateY, totalHeight, occ.topY, occ.bottomY)) continue
                if (!nakaCollidesInTime(occ, vStartMs, vEndMs, initialX, targetX)) continue
                candidateY = occ.bottomY
                if (candidateY + totalHeight > usableBottom + Y_OVERLAP_EPSILON) {
                    overflow = true
                } else {
                    bumped = true
                }
                break
            }
        } while (!overflow && bumped)

        val resolvedY = if (!overflow) {
            candidateY.coerceIn(usableTop, maxAllowedY)
        } else {
            val fallbackIdx = findEarliestNakaReleaseIndex(occupancies, vStartMs, vEndMs, initialX, targetX)
            if (fallbackIdx < 0) usableTop.coerceIn(usableTop, maxAllowedY)
            else occupancies[fallbackIdx].topY.coerceIn(usableTop, maxAllowedY)
        }

        occupancies.add(
            NakaOccupancy(
                topY = resolvedY,
                bottomY = resolvedY + totalHeight,
                vStartMs = vStartMs,
                vEndMs = vEndMs,
                initialX = initialX,
                targetX = targetX,
                textWidth = textWidth,
            ),
        )
        return resolvedY
    }

    /**
     * 上固定 (`UE`) / 下固定 (`SHITA`) の連続 Y 区間衝突判定（公式 `getStagingY` / `P_` 準拠）。
     * - 期限切れ区間（`occ.endMs <= startMs`）をインプレース圧縮除去して肥大化を防ぐ。
     * - 先行固定コメントの残存時間が `FIXED_REUSE_GRACE_MS`（200ms）以下の場合は衝突とみなさず再利用する。
     * - 空き探索は `do ... while` で重なる区間があれば `UE` は `occ.bottomY`、`SHITA` は `occ.topY - totalHeight` へ移動し再スキャンする。
     * - 満杯時も既存区間を書き換えて融合・延長せず、最速終了区間位置への決定論的フォールバックとして独立追加する。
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
        var candidateY = if (isBottomUp) usableBottom - totalHeight else usableTop
        var overflow = false
        var bumped: Boolean

        do {
            bumped = false
            for (i in 0 until occupancies.size) {
                val occ = occupancies[i]
                if (!overlapsY(candidateY, totalHeight, occ.topY, occ.bottomY)) continue
                if (occ.endMs - startMs <= DanmakuConfig.FIXED_REUSE_GRACE_MS) continue
                if (!isBottomUp) {
                    candidateY = occ.bottomY
                    if (candidateY + totalHeight > usableBottom + Y_OVERLAP_EPSILON) {
                        overflow = true
                    } else {
                        bumped = true
                    }
                } else {
                    candidateY = occ.topY - totalHeight
                    if (candidateY < usableTop - Y_OVERLAP_EPSILON) {
                        overflow = true
                    } else {
                        bumped = true
                    }
                }
                break
            }
        } while (!overflow && bumped)

        val resolvedY = if (!overflow) {
            candidateY.coerceIn(usableTop, maxAllowedY)
        } else {
            val fallbackIdx = findEarliestEndingFixedIndex(occupancies, startMs)
            if (fallbackIdx < 0) {
                (if (isBottomUp) maxAllowedY else usableTop).coerceIn(usableTop, maxAllowedY)
            } else {
                val fallbackOcc = occupancies[fallbackIdx]
                val rawY = if (!isBottomUp) fallbackOcc.topY else fallbackOcc.bottomY - totalHeight
                rawY.coerceIn(usableTop, maxAllowedY)
            }
        }

        occupancies.add(FixedOccupancy(topY = resolvedY, bottomY = resolvedY + totalHeight, endMs = endMs))
        return resolvedY
    }

    private fun overlapsY(candidateY: Float, height: Float, occTopY: Float, occBottomY: Float): Boolean =
        !(occBottomY <= candidateY + Y_OVERLAP_EPSILON || candidateY + height <= occTopY + Y_OVERLAP_EPSILON)

    private fun xAt(occ: NakaOccupancy, timeMs: Long): Float {
        val duration = (occ.vEndMs - occ.vStartMs).coerceAtLeast(1L).toFloat()
        return occ.initialX + (occ.targetX - occ.initialX) * ((timeMs - occ.vStartMs) / duration)
    }

    private fun nakaTailEnterMs(occ: NakaOccupancy): Long {
        val duration = (occ.vEndMs - occ.vStartMs).coerceAtLeast(1L).toFloat()
        val distance = (occ.initialX - occ.targetX).coerceAtLeast(1e-4f)
        val speed = distance / duration
        return occ.vStartMs + (occ.textWidth / speed).toLong()
    }

    /** 公式 `u(e, f)`: `e.initialX <= x(f, e.vStartMs) + f.width || x(e, f.vEndMs) <= f.targetX + f.width` */
    private fun nakaCollidesInTime(
        occ: NakaOccupancy,
        selfVStartMs: Long,
        selfVEndMs: Long,
        selfInitialX: Float,
        selfTargetX: Float,
    ): Boolean {
        val selfDuration = (selfVEndMs - selfVStartMs).coerceAtLeast(1L).toFloat()
        val selfXAtOccEnd = selfInitialX + (selfTargetX - selfInitialX) * ((occ.vEndMs - selfVStartMs) / selfDuration)
        val occXAtSelfStart = xAt(occ, selfVStartMs)
        return selfInitialX <= occXAtSelfStart + occ.textWidth || selfXAtOccEnd <= occ.targetX + occ.textWidth
    }

    private fun removeExpiredNakaInPlace(occupancies: MutableList<NakaOccupancy>, vStartMs: Long) {
        var writeIdx = 0
        for (readIdx in 0 until occupancies.size) {
            val occ = occupancies[readIdx]
            if (occ.vEndMs > vStartMs) {
                if (writeIdx != readIdx) occupancies[writeIdx] = occ
                writeIdx++
            }
        }
        while (occupancies.size > writeIdx) occupancies.removeAt(occupancies.lastIndex)
    }

    private fun findEarliestNakaReleaseIndex(
        occupancies: List<NakaOccupancy>,
        selfVStartMs: Long,
        selfVEndMs: Long,
        selfInitialX: Float,
        selfTargetX: Float,
    ): Int {
        var bestIdx = -1
        var bestTailEnterMs = Long.MAX_VALUE
        for (i in 0 until occupancies.size) {
            val occ = occupancies[i]
            if (!nakaCollidesInTime(occ, selfVStartMs, selfVEndMs, selfInitialX, selfTargetX)) continue
            val tailEnterMs = nakaTailEnterMs(occ)
            if (tailEnterMs < bestTailEnterMs) {
                bestTailEnterMs = tailEnterMs
                bestIdx = i
            }
        }
        if (bestIdx >= 0) return bestIdx
        for (i in 0 until occupancies.size) {
            val tailEnterMs = nakaTailEnterMs(occupancies[i])
            if (tailEnterMs < bestTailEnterMs) {
                bestTailEnterMs = tailEnterMs
                bestIdx = i
            }
        }
        return bestIdx
    }

    private fun removeExpiredFixedInPlace(occupancies: MutableList<FixedOccupancy>, startMs: Long) {
        var writeIdx = 0
        for (readIdx in 0 until occupancies.size) {
            val occ = occupancies[readIdx]
            if (occ.endMs > startMs) {
                if (writeIdx != readIdx) occupancies[writeIdx] = occ
                writeIdx++
            }
        }
        while (occupancies.size > writeIdx) occupancies.removeAt(occupancies.lastIndex)
    }

    private fun findEarliestEndingFixedIndex(occupancies: List<FixedOccupancy>, startMs: Long): Int {
        var bestIdx = -1
        var bestEndMs = Long.MAX_VALUE
        for (i in 0 until occupancies.size) {
            val occ = occupancies[i]
            if (occ.endMs - startMs <= DanmakuConfig.FIXED_REUSE_GRACE_MS) continue
            if (occ.endMs < bestEndMs) {
                bestEndMs = occ.endMs
                bestIdx = i
            }
        }
        if (bestIdx >= 0) return bestIdx
        for (i in 0 until occupancies.size) {
            val endMs = occupancies[i].endMs
            if (endMs < bestEndMs) {
                bestEndMs = endMs
                bestIdx = i
            }
        }
        return bestIdx
    }
}
