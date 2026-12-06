package com.github.stm7128.hycohyco.ui.designsystem.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * 自由高さ調整ボトムシートの高さ・閉鎖オフセット・単一アニメーションおよび
 * ネストスクロール連携を一元管理するコントローラ。
 */
@Stable
internal class TwoStageSheetController(
    initialBounds: HycoSheetHeightBounds,
    initialMaxHeightPx: Float,
    private val dimAlphaState: MutableFloatState,
    private val coroutineScope: CoroutineScope
) {
    var bounds: HycoSheetHeightBounds = initialBounds
    var dismissThresholdPx: Float = 0f
    var edgeSnapTolerancePx: Float = 0f
    var onDismissRequest: () -> Unit = {}

    var sheetHeightPx by mutableFloatStateOf(initialBounds.partialHeightPx)
    var dismissOffsetPx by mutableFloatStateOf(0f)
    var renderedSheetHeightPx by mutableFloatStateOf(initialBounds.partialHeightPx)
    private var lastMaxHeightPx: Float = initialMaxHeightPx
    private var animJob: Job? = null
    private var draggedByNestedScroll: Boolean = false

    fun resetForOpen(maxHeightPx: Float) {
        cancelActiveAnimation()
        draggedByNestedScroll = false
        dismissOffsetPx = 0f
        sheetHeightPx = bounds.partialHeightPx
        lastMaxHeightPx = maxHeightPx
        dimAlphaState.floatValue = BASE_PARTIAL_DIM_ALPHA
    }

    fun onBoundsChanged(newMaxHeightPx: Float, newBounds: HycoSheetHeightBounds, visible: Boolean) {
        bounds = newBounds
        if (!visible) return
        val rescaled = rescaleSheetHeightOnBoundsChange(
            currentHeightPx = sheetHeightPx,
            previousMaxHeightPx = lastMaxHeightPx,
            newMaxHeightPx = newMaxHeightPx,
            bounds = newBounds
        )
        lastMaxHeightPx = newMaxHeightPx
        sheetHeightPx = rescaled
        dimAlphaState.floatValue = resolvePartialSheetDimAlpha(rescaled, dismissOffsetPx, newBounds)
    }

    fun applyDragDelta(deltaY: Float): Float {
        cancelActiveAnimation()
        var remaining = deltaY
        var consumed = 0f
        if (remaining < 0f && dismissOffsetPx > 0f) {
            val backUp = (-remaining).coerceAtMost(dismissOffsetPx)
            dismissOffsetPx = (dismissOffsetPx - backUp).coerceAtLeast(0f)
            remaining += backUp
            consumed -= backUp
        }
        if (remaining < 0f && sheetHeightPx < bounds.expandedHeightPx &&
            !hasReachedIntrinsicMaxHeight(sheetHeightPx, renderedSheetHeightPx)
        ) {
            val grow = (-remaining).coerceAtMost(bounds.expandedHeightPx - sheetHeightPx)
            sheetHeightPx = (sheetHeightPx + grow).coerceIn(bounds.minHeightPx, bounds.expandedHeightPx)
            consumed -= grow
        } else if (remaining > 0f) {
            val effectiveCurHeight = if (renderedSheetHeightPx > 1f) {
                sheetHeightPx.coerceAtMost(renderedSheetHeightPx.coerceAtLeast(bounds.minHeightPx))
            } else {
                sheetHeightPx
            }
            if (effectiveCurHeight > bounds.minHeightPx) {
                val shrink = remaining.coerceAtMost(effectiveCurHeight - bounds.minHeightPx)
                sheetHeightPx = (effectiveCurHeight - shrink).coerceIn(bounds.minHeightPx, bounds.expandedHeightPx)
                remaining -= shrink
                consumed += shrink
            } else if (sheetHeightPx > bounds.minHeightPx) {
                sheetHeightPx = bounds.minHeightPx
            }
            if (remaining > 0f) {
                dismissOffsetPx = (dismissOffsetPx + remaining).coerceAtLeast(0f)
                consumed += remaining
            }
        }
        dimAlphaState.floatValue = resolvePartialSheetDimAlpha(sheetHeightPx, dismissOffsetPx, bounds)
        return consumed
    }

    fun settleSheet(velocityY: Float) {
        if (dismissOffsetPx > 0f) {
            if (shouldDismissSheetOnRelease(dismissOffsetPx, velocityY, dismissThresholdPx)) {
                cancelActiveAnimation()
                onDismissRequest()
            } else {
                animateSheetTo(targetHeight = sheetHeightPx, targetDismiss = 0f)
            }
            return
        }
        val targetHeight = resolveSheetTargetHeight(
            currentHeightPx = sheetHeightPx,
            velocityY = velocityY,
            bounds = bounds,
            edgeSnapTolerancePx = edgeSnapTolerancePx
        )
        animateSheetTo(targetHeight = targetHeight, targetDismiss = 0f)
    }

    fun togglePartialAndExpanded() {
        val mid = (bounds.partialHeightPx + bounds.expandedHeightPx) * 0.5f
        val target = if (sheetHeightPx >= mid) bounds.partialHeightPx else bounds.expandedHeightPx
        if (target <= sheetHeightPx || !hasReachedIntrinsicMaxHeight(sheetHeightPx, renderedSheetHeightPx)) {
            animateSheetTo(targetHeight = target, targetDismiss = 0f)
        }
    }

    fun createNestedScrollConnection(): NestedScrollConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput || dismissOffsetPx <= 0f) return Offset.Zero
            val consumedY = applyDragDelta(available.y)
            if (abs(consumedY) > 0.5f) draggedByNestedScroll = true
            return Offset(0f, consumedY)
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (source != NestedScrollSource.UserInput || available.y <= 0f) return Offset.Zero
            val consumedY = applyDragDelta(available.y)
            if (abs(consumedY) > 0.5f) draggedByNestedScroll = true
            return Offset(0f, consumedY)
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            val shouldSettle = dismissOffsetPx > 0f || draggedByNestedScroll
            draggedByNestedScroll = false
            if (shouldSettle) {
                settleSheet(available.y)
                return available
            }
            return Velocity.Zero
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            val shouldSettle = dismissOffsetPx > 0f || draggedByNestedScroll
            draggedByNestedScroll = false
            if (shouldSettle) settleSheet(available.y)
            return Velocity.Zero
        }
    }

    private fun cancelActiveAnimation() {
        animJob?.cancel()
        animJob = null
    }

    private fun animateSheetTo(targetHeight: Float, targetDismiss: Float) {
        cancelActiveAnimation()
        animJob = coroutineScope.launch {
            val startHeight = sheetHeightPx
            val startDismiss = dismissOffsetPx
            val anim = Animatable(0f)
            anim.animateTo(1f, spring(stiffness = Spring.StiffnessMediumLow)) {
                sheetHeightPx = startHeight + (targetHeight - startHeight) * value
                dismissOffsetPx = (startDismiss + (targetDismiss - startDismiss) * value).coerceAtLeast(0f)
                dimAlphaState.floatValue = resolvePartialSheetDimAlpha(sheetHeightPx, dismissOffsetPx, bounds)
            }
        }
    }
}
