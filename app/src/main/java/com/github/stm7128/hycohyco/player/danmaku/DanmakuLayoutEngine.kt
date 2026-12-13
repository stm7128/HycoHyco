package com.github.stm7128.hycohyco.player.danmaku

import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.domain.model.CommentPosition
import kotlin.math.max

/**
 * 弾幕の衝突回避レーン割り当ておよび CA（コメントアート）仮想レイアウトエンジン
 */
object DanmakuLayoutEngine {

    /**
     * 生のコメントリストから、衝突回避レーンおよび表示設定（文字倍率・速度倍率）を適用した描画アイテム一覧を生成する
     *
     * @param comments vposMs 昇順ソート済みコメントリスト
     * @param isPortraitMode true の場合は 9:16 縦型ショート向け安全領域でレイアウト
     * @param settings 文字倍率・速度倍率を反映する表示設定
     * @return 事前レイアウト計算済みの [DanmakuRenderItem] リスト
     */
    fun buildRenderItems(
        comments: List<CommentItem>,
        isPortraitMode: Boolean = false,
        settings: DanmakuDisplaySettings = DanmakuDisplaySettings(),
    ): List<DanmakuRenderItem> {
        val scaleSpec = DanmakuScaleMetrics.fromSettings(settings)
        val renderItems = ArrayList<DanmakuRenderItem>(comments.size)
        val virtualWidth = if (isPortraitMode) DanmakuConfig.PORTRAIT_VIRTUAL_WIDTH else DanmakuConfig.VIRTUAL_WIDTH
        val virtualHeight = if (isPortraitMode) DanmakuConfig.PORTRAIT_VIRTUAL_HEIGHT else DanmakuConfig.VIRTUAL_HEIGHT
        val usableTop = if (isPortraitMode) DanmakuConfig.PORTRAIT_SAFE_TOP_MARGIN else 0f
        val usableBottom = if (isPortraitMode) virtualHeight * DanmakuConfig.PORTRAIT_SAFE_BOTTOM_RATIO else virtualHeight
        val usableHeight = (usableBottom - usableTop).coerceAtLeast(1f)

        // 文字倍率に応じた基準レーン高さと非重複レーン数を算出
        val baseLaneHeight = DanmakuScaleMetrics.resolveBaseLaneHeight(scaleSpec.textScale, isPortraitMode)
        val laneCount = DanmakuScaleMetrics.resolveLaneCount(usableHeight, baseLaneHeight)
        val nakaLaneTailEnterMs = LongArray(laneCount) // 直前コメントの右端が画面に入った時刻
        val nakaLaneLeaveMs = LongArray(laneCount)     // 直前コメントが画面左端から消えた時刻

        val ueLaneEndMs = LongArray(laneCount)
        val shitaLaneEndMs = LongArray(laneCount)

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
            )

            val startMs = comment.vposMs
            val durationMs = DanmakuScaleMetrics.resolveDurationMs(comment.position, scaleSpec.speedScale)
            val endMs = startMs + durationMs

            // 3. レーン (Y 座標) の割り当て
            val virtualY = when (comment.position) {
                CommentPosition.NAKA -> {
                    assignNakaLane(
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
                }
                CommentPosition.UE -> {
                    assignFixedLane(
                        startMs = startMs,
                        endMs = endMs,
                        totalHeight = metrics.totalHeight,
                        baseLaneHeight = baseLaneHeight,
                        laneCount = laneCount,
                        laneEndMsArray = ueLaneEndMs,
                        isBottomUp = false,
                        usableTop = usableTop,
                        usableBottom = usableBottom,
                    )
                }
                CommentPosition.SHITA -> {
                    assignFixedLane(
                        startMs = startMs,
                        endMs = endMs,
                        totalHeight = metrics.totalHeight,
                        baseLaneHeight = baseLaneHeight,
                        laneCount = laneCount,
                        laneEndMsArray = shitaLaneEndMs,
                        isBottomUp = true,
                        usableTop = usableTop,
                        usableBottom = usableBottom,
                    )
                }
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
                )
            )
        }

        return renderItems
    }

    /**
     * 流れるコメント (NAKA) のレーン割り当て（衝突・追い越し回避・複数行CA占有対応）
     */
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
        // 自コメントの移動速度 (px/ms)
        val speed = (virtualWidth + textWidth) / durationMs.toFloat().coerceAtLeast(1f)
        // 自コメントの右端が画面に入りきる時刻
        val selfTailEnterMs = startMs + (textWidth / speed).toLong()
        // 自コメントの先頭が画面左端に到達する時刻（追いつき衝突防止）
        val selfHeadLeaveScreenMs = startMs + (virtualWidth / speed).toLong()

        // 複数行コメントや大きめ文字サイズ (BIG 等) が専有する連続レーン数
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
            // 空きがない場合は最も早く右端が入る連続レーンを選択
            var minTailTime = Long.MAX_VALUE
            for (lane in 0..maxStartLane) {
                var maxTailInSpan = 0L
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
     * 上固定 (UE) / 下固定 (SHITA) の段積みレーン割り当て（複数行CA占有対応）
     */
    private fun assignFixedLane(
        startMs: Long,
        endMs: Long,
        totalHeight: Float,
        baseLaneHeight: Float,
        laneCount: Int,
        laneEndMsArray: LongArray,
        isBottomUp: Boolean,
        usableTop: Float,
        usableBottom: Float,
    ): Float {
        val spanLanes = kotlin.math.ceil(totalHeight / baseLaneHeight.coerceAtLeast(1f))
            .toInt()
            .coerceIn(1, laneCount)
        val maxStartLane = (laneCount - spanLanes).coerceAtLeast(0)

        var assignedLane = 0
        var foundAvailable = false

        for (lane in 0..maxStartLane) {
            var canUse = true
            for (offset in 0 until spanLanes) {
                if (laneEndMsArray[lane + offset] > startMs) {
                    canUse = false
                    break
                }
            }
            if (canUse) {
                assignedLane = lane
                foundAvailable = true
                break
            }
        }

        if (!foundAvailable) {
            var minEndTime = Long.MAX_VALUE
            for (lane in 0..maxStartLane) {
                var maxEndInSpan = 0L
                for (offset in 0 until spanLanes) {
                    maxEndInSpan = max(maxEndInSpan, laneEndMsArray[lane + offset])
                }
                if (maxEndInSpan < minEndTime) {
                    minEndTime = maxEndInSpan
                    assignedLane = lane
                }
            }
        }

        for (offset in 0 until spanLanes) {
            laneEndMsArray[assignedLane + offset] = endMs
        }

        val calculatedY = if (isBottomUp) {
            // 下固定: 安全領域下端から totalHeight と占有レーン分だけ上に配置
            usableBottom - totalHeight - (assignedLane * baseLaneHeight)
        } else {
            // 上固定: 安全領域上端から下に積む
            usableTop + (assignedLane * baseLaneHeight)
        }

        val maxAllowedY = (usableBottom - totalHeight).coerceAtLeast(usableTop)
        return calculatedY.coerceIn(usableTop, maxAllowedY)
    }
}
