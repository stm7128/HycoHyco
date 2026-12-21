package com.github.stm7128.hycohyco.ui.guide

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.withFrameNanos
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

private const val MAX_LAYOUT_WAIT_FRAMES = 6

/**
 * 対象デモのビューポート内可視率と測定可否（`isMeasured`）を返す。
 */
internal fun measureDemoVisibilitySnapshot(
    boundsRegistry: GuideDemoBoundsRegistry,
    itemId: GuideItemId,
    sessionId: Long,
): Pair<Float, Boolean> {
    val bounds = boundsRegistry.measureDemoBoundsInViewport(itemId, sessionId) ?: return 0f to false
    val fraction = computeDemoVisibleFraction(
        demoTopPx = bounds.topPx,
        demoBottomPx = bounds.bottomPx,
        viewportTopPx = 0f,
        viewportBottomPx = bounds.viewportHeightPx,
    )
    return fraction to true
}

/**
 * 対象デモが開始閾値未満の場合に最小限だけ自動スクロールする共通ヘルパー。
 *
 * 初回展開時の自動スクロールと手動再実演時の自動スクロールで共用し、
 * 手動ドラッグ開始を検知した場合は即中断して `false` を返す。
 */
internal suspend fun performMinimalDemoScroll(
    listState: LazyListState,
    boundsRegistry: GuideDemoBoundsRegistry,
    targetId: GuideItemId,
    sessionId: Long,
): Boolean {
    var bounds = boundsRegistry.measureDemoBoundsInViewport(targetId, sessionId)
    var waited = 0
    while (bounds == null && waited < MAX_LAYOUT_WAIT_FRAMES) {
        withFrameNanos { }
        bounds = boundsRegistry.measureDemoBoundsInViewport(targetId, sessionId)
        waited++
    }
    val measured = bounds ?: return true
    val delta = computeMinimalDemoScrollDelta(
        demoTopPx = measured.topPx,
        demoBottomPx = measured.bottomPx,
        viewportTopPx = 0f,
        viewportBottomPx = measured.viewportHeightPx,
    )
    if (abs(delta) <= 1f) return true

    var interruptedByUser = false
    coroutineScope {
        val scrollJob = launch {
            try {
                listState.animateScrollBy(delta)
            } catch (e: CancellationException) {
                throw e
            }
        }
        val dragWatchJob = launch {
            listState.interactionSource.interactions.collect { interaction ->
                if (interaction is DragInteraction.Start) {
                    interruptedByUser = true
                    scrollJob.cancel()
                }
            }
        }
        try {
            scrollJob.join()
        } finally {
            dragWatchJob.cancel()
        }
    }
    return !interruptedByUser
}
