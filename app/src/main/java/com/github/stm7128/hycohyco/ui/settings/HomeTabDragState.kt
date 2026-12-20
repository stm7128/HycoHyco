package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.github.stm7128.hycohyco.domain.model.HomeMode

/**
 * ドラッグ開始時の順序と各行の実測中心座標から挿入先の添字を決定する純粋関数。
 *
 * ビューポートから上へスクロールアウトした行は通過済み（先頭側）、下へ外れた行は未通過として扱う。
 */
internal fun resolveDropTargetIndex(
    startOrder: List<HomeMode>,
    draggedMode: HomeMode,
    draggedCenterY: Float,
    visibleItems: List<LazyListItemInfo>,
): Int {
    val remaining = startOrder.filterNot { it == draggedMode }
    if (remaining.isEmpty()) return 0

    val centerByMode = HashMap<HomeMode, Float>(visibleItems.size)
    val visibleRemainingIndices = ArrayList<Int>(visibleItems.size)
    for (item in visibleItems) {
        val mode = resolveHomeModeKey(item.key) ?: continue
        if (mode != draggedMode) {
            centerByMode[mode] = item.offset + item.size / 2f
            val remIdx = remaining.indexOf(mode)
            if (remIdx >= 0) visibleRemainingIndices.add(remIdx)
        }
    }
    if (visibleRemainingIndices.isEmpty()) {
        return startOrder.indexOf(draggedMode).coerceIn(0, remaining.size)
    }

    val firstVisibleRemIdx = visibleRemainingIndices.min()
    var insertIndex = 0
    for ((index, other) in remaining.withIndex()) {
        val center = centerByMode[other]
        val passed = when {
            center != null -> draggedCenterY > center
            index < firstVisibleRemIdx -> true
            else -> false
        }
        if (passed) insertIndex++
    }
    return insertIndex.coerceIn(0, remaining.size)
}

/**
 * ドラッグ対象行のビューポート内中心位置から端の自動スクロール量（px/frame）を算出する。
 */
internal fun computeHomeTabEdgeScrollDelta(
    draggedCenterY: Float?,
    viewportStart: Int,
    viewportEnd: Int,
    edgeZonePx: Float,
    maxStepPx: Float,
): Float {
    val center = draggedCenterY ?: return 0f
    if (edgeZonePx <= 0f || maxStepPx <= 0f || viewportEnd <= viewportStart) return 0f
    val topThreshold = viewportStart + edgeZonePx
    val bottomThreshold = viewportEnd - edgeZonePx
    return when {
        center < topThreshold -> {
            val ratio = ((topThreshold - center) / edgeZonePx).coerceIn(0f, 1f)
            -maxStepPx * ratio
        }
        center > bottomThreshold -> {
            val ratio = ((center - bottomThreshold) / edgeZonePx).coerceIn(0f, 1f)
            maxStepPx * ratio
        }
        else -> 0f
    }
}

/**
 * [HomeTabEditorSheet] 内のドラッグ＆ドロップ一時状態を保持するコントローラー。
 *
 * 開始時の並び順を固定したまま視覚オフセットと挿入予定添字を更新し、
 * 確定時のみ [finishDrag] で下書きへ反映、取消時は [cancelDrag] で直前の下書きへ戻す。
 */
@Stable
internal class HomeTabDragState {
    var draggedMode by mutableStateOf<HomeMode?>(null)
        private set

    var startOrder by mutableStateOf<List<HomeMode>>(emptyList())
        private set

    var targetIndex by mutableIntStateOf(0)
        private set

    var visualDragOffsetY by mutableFloatStateOf(0f)
        private set

    var draggedSlotHeightPx by mutableFloatStateOf(0f)
        private set

    var draggedCenterInViewportY by mutableStateOf<Float?>(null)
        private set

    private var lastKnownSlotCenterY: Float? = null

    val isDragging: Boolean
        get() = draggedMode != null

    val startIndex: Int
        get() {
            val mode = draggedMode ?: return -1
            return startOrder.indexOf(mode)
        }

    fun startDrag(
        mode: HomeMode,
        currentOrder: List<HomeMode>,
        layoutInfo: LazyListLayoutInfo,
    ) {
        val index = currentOrder.indexOf(mode)
        if (index < 0) return
        val itemInfo = layoutInfo.visibleItemsInfo.firstOrNull { resolveHomeModeKey(it.key) == mode }
        draggedMode = mode
        startOrder = currentOrder
        targetIndex = index
        visualDragOffsetY = 0f
        draggedSlotHeightPx = itemInfo?.size?.toFloat() ?: 0f
        val center = itemInfo?.let { it.offset + it.size / 2f }
        lastKnownSlotCenterY = center
        draggedCenterInViewportY = center
    }

    fun updateDrag(deltaY: Float, layoutInfo: LazyListLayoutInfo) {
        val mode = draggedMode ?: return
        visualDragOffsetY += deltaY
        recomputeTarget(mode = mode, layoutInfo = layoutInfo)
    }

    fun onViewportScrolled(consumedY: Float, layoutInfo: LazyListLayoutInfo) {
        val mode = draggedMode ?: return
        if (consumedY == 0f) return
        // スクロールでリスト全体が -consumedY 動く分、視覚位置を指の下へ保つ
        visualDragOffsetY += consumedY
        recomputeTarget(mode = mode, layoutInfo = layoutInfo)
    }

    /**
     * ドラッグ確定時の `(移動対象, 確定先添字)` を返し、一時状態をリセットする。
     */
    fun finishDrag(): Pair<HomeMode, Int>? {
        val mode = draggedMode ?: return null
        val resolvedTarget = targetIndex
        reset()
        return mode to resolvedTarget
    }

    /**
     * ドラッグを取り消し、一時状態だけを破棄する。
     */
    fun cancelDrag() {
        reset()
    }

    /**
     * ドラッグ中のプレビューとして、他行が挿入予定位置を空けるための Y 変位（px）を返す。
     */
    fun previewDisplacementFor(mode: HomeMode, stepPx: Float): Float {
        val active = draggedMode ?: return 0f
        if (mode == active || stepPx <= 0f) return 0f
        val from = startOrder.indexOf(active)
        val itemIndex = startOrder.indexOf(mode)
        if (from < 0 || itemIndex < 0) return 0f
        return when {
            from < targetIndex && itemIndex in (from + 1)..targetIndex -> -stepPx
            from > targetIndex && itemIndex in targetIndex until from -> stepPx
            else -> 0f
        }
    }

    private fun recomputeTarget(mode: HomeMode, layoutInfo: LazyListLayoutInfo) {
        val visibleItem = layoutInfo.visibleItemsInfo.firstOrNull { resolveHomeModeKey(it.key) == mode }
        val slotCenter = if (visibleItem != null) {
            if (draggedSlotHeightPx <= 0f) {
                draggedSlotHeightPx = visibleItem.size.toFloat()
            }
            (visibleItem.offset + visibleItem.size / 2f).also { lastKnownSlotCenterY = it }
        } else {
            lastKnownSlotCenterY
        } ?: return

        val draggedCenter = slotCenter + visualDragOffsetY
        draggedCenterInViewportY = draggedCenter
        targetIndex = resolveDropTargetIndex(
            startOrder = startOrder,
            draggedMode = mode,
            draggedCenterY = draggedCenter,
            visibleItems = layoutInfo.visibleItemsInfo,
        )
    }

    private fun reset() {
        draggedMode = null
        startOrder = emptyList()
        targetIndex = 0
        visualDragOffsetY = 0f
        draggedSlotHeightPx = 0f
        draggedCenterInViewportY = null
        lastKnownSlotCenterY = null
    }
}

private fun resolveHomeModeKey(key: Any?): HomeMode? = when (key) {
    is HomeMode -> key
    is String -> HomeMode.fromNameOrNull(key)
    else -> null
}
