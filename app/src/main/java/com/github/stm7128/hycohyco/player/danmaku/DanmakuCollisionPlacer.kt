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
     * - 満杯時も既存区間を破壊・融合せず、公式 `F_` 準拠で画面縦方向全体へ決定論的一様分散して独立追加する。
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
        overflowSeed: Long = 0L,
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
            resolveOverflowY(usableTop, maxAllowedY, overflowSeed)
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
     * - 満杯時も既存区間を書き換えて融合・延長せず、公式 `F_` 準拠で画面縦方向全体へ決定論的一様分散して独立追加する。
     */
    fun assignContinuousFixedY(
        startMs: Long,
        endMs: Long,
        totalHeight: Float,
        occupancies: MutableList<FixedOccupancy>,
        isBottomUp: Boolean,
        usableTop: Float,
        usableBottom: Float,
        overflowSeed: Long = 0L,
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
            resolveOverflowY(usableTop, maxAllowedY, overflowSeed)
        }

        occupancies.add(FixedOccupancy(topY = resolvedY, bottomY = resolvedY + totalHeight, endMs = endMs))
        return resolvedY
    }

    /**
     * 公式 `F_`（`y + Math.random() * (height - commentHeight)`）に相当する満杯時の決定論的一様分散。
     * SplitMix64 ミキサーで `overflowSeed` を `0f..1f` へ写像し、1 レーン集中を防ぎつつ再計算時の再現性を保つ。
     */
    internal fun resolveOverflowY(
        usableTop: Float,
        maxAllowedY: Float,
        overflowSeed: Long,
    ): Float {
        val span = (maxAllowedY - usableTop).coerceAtLeast(0f)
        if (span <= 0f) return usableTop
        var z = overflowSeed + 0x9E3779B97F4A7C15UL.toLong()
        z = (z xor (z ushr 30)) * 0xBF58476D1CE4E5B9UL.toLong()
        z = (z xor (z ushr 27)) * 0x94D049BB133111EBUL.toLong()
        z = z xor (z ushr 31)
        val unit = (z ushr 40).toFloat() / 16_777_216f
        return (usableTop + span * unit).coerceIn(usableTop, maxAllowedY)
    }

    private fun overlapsY(candidateY: Float, height: Float, occTopY: Float, occBottomY: Float): Boolean =
        !(occBottomY <= candidateY + Y_OVERLAP_EPSILON || candidateY + height <= occTopY + Y_OVERLAP_EPSILON)

    private fun xAt(occ: NakaOccupancy, timeMs: Long): Float {
        val duration = (occ.vEndMs - occ.vStartMs).coerceAtLeast(1L).toFloat()
        return occ.initialX + (occ.targetX - occ.initialX) * ((timeMs - occ.vStartMs) / duration)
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
}
