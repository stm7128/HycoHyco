package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.foundation.lazy.LazyListItemInfo
import com.github.stm7128.hycohyco.domain.model.HomeMode

internal const val HOME_TAB_EDGE_ZONE_DP = 48f
internal const val HOME_TAB_EDGE_MAX_ZONE_RATIO = 0.3f
internal const val HOME_TAB_MAX_AUTO_SCROLL_SPEED_DP_PER_SEC = 480f
internal const val HOME_TAB_MAX_FRAME_DELTA_SECONDS = 0.05f

/**
 * [LazyListItemInfo] の上端を親リストコンテナ上端基準の Y 座標（px）へ変換する。
 *
 * `contentPadding` が設定された `LazyColumn` では `viewportStartOffset` が負値になるため、
 * `item.offset - viewportStartOffset` でコンテナ実座標へ統一する。
 */
internal fun itemTopInContainerY(
    item: LazyListItemInfo,
    viewportStartOffset: Int,
): Float = (item.offset - viewportStartOffset).toFloat()

/**
 * [LazyListItemInfo] の中心を親リストコンテナ上端基準の Y 座標（px）へ変換する。
 */
internal fun itemCenterInContainerY(
    item: LazyListItemInfo,
    viewportStartOffset: Int,
): Float = itemTopInContainerY(item, viewportStartOffset) + item.size / 2f

/**
 * ドラッグ開始時の順序と各行の実測中心座標（コンテナ座標系）から挿入先の添字を決定する純粋関数。
 *
 * - `draggedCenterY` は描画クランプ前の非クランプ中心座標を受け取る（対象行がビューポートより大きい場合や
 *   端で見切れている場合でも先頭・末尾へ移動できるようにするため）。
 * - ビューポートから上へスクロールアウトした行は通過済み（先頭側）、下へ外れた行は未通過として扱う。
 * - ドラッグ元の行が `visibleItems` から消えていても正しく動作する。
 * - 可視項目が一時的にドラッグ元だけ、または比較可能な他行が存在しないフレームでは
 *   元位置へジャンプさせず [fallbackTargetIndex] を保持する。
 */
internal fun resolveDropTargetIndex(
    startOrder: List<HomeMode>,
    draggedMode: HomeMode,
    draggedCenterY: Float,
    visibleItems: List<LazyListItemInfo>,
    viewportStartOffset: Int = 0,
    fallbackTargetIndex: Int = startOrder.indexOf(draggedMode),
): Int {
    val remaining = startOrder.filterNot { it == draggedMode }
    if (remaining.isEmpty()) return 0

    val centerByMode = HashMap<HomeMode, Float>(visibleItems.size)
    val visibleRemainingIndices = ArrayList<Int>(visibleItems.size)
    for (item in visibleItems) {
        val mode = resolveHomeModeKey(item.key) ?: continue
        if (mode != draggedMode) {
            centerByMode[mode] = itemCenterInContainerY(item, viewportStartOffset)
            val remIdx = remaining.indexOf(mode)
            if (remIdx >= 0) visibleRemainingIndices.add(remIdx)
        }
    }
    if (visibleRemainingIndices.isEmpty()) {
        return fallbackTargetIndex.coerceIn(0, remaining.size)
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
 * 現在の指位置（コンテナ座標系）と経過時間から端の自動スクロール量（px）を算出する。
 *
 * 自動スクロール判定座標はリスト外へ出た場合も `[0f, viewportHeightPx]` にクランプして最大速度扱いとし、
 * 低い横画面ビューポートでも中央の中立帯（最低 40%）を保つよう端ゾーン高を上限補正する。
 * 端末リフレッシュレートに依存しないよう速度（px/sec）× 経過時間（sec）で計算する。
 */
internal fun computeHomeTabEdgeScrollDelta(
    pointerYInContainer: Float?,
    viewportHeightPx: Float,
    edgeZonePx: Float,
    maxSpeedPxPerSec: Float,
    frameDeltaSeconds: Float,
): Float {
    val pointerY = pointerYInContainer ?: return 0f
    if (viewportHeightPx <= 0f || edgeZonePx <= 0f || maxSpeedPxPerSec <= 0f || frameDeltaSeconds <= 0f) {
        return 0f
    }
    val effectiveEdgeZone = minOf(edgeZonePx, viewportHeightPx * HOME_TAB_EDGE_MAX_ZONE_RATIO)
    if (effectiveEdgeZone <= 0f) return 0f
    val dt = frameDeltaSeconds.coerceAtMost(HOME_TAB_MAX_FRAME_DELTA_SECONDS)
    val clampedY = pointerY.coerceIn(0f, viewportHeightPx)
    val topThreshold = effectiveEdgeZone
    val bottomThreshold = viewportHeightPx - effectiveEdgeZone
    return when {
        clampedY < topThreshold -> {
            val ratio = ((topThreshold - clampedY) / effectiveEdgeZone).coerceIn(0f, 1f)
            -maxSpeedPxPerSec * ratio * dt
        }
        clampedY > bottomThreshold -> {
            val ratio = ((clampedY - bottomThreshold) / effectiveEdgeZone).coerceIn(0f, 1f)
            maxSpeedPxPerSec * ratio * dt
        }
        else -> 0f
    }
}

internal fun resolveHomeModeKey(key: Any?): HomeMode? = when (key) {
    is HomeMode -> key
    is String -> HomeMode.fromNameOrNull(key)
    else -> null
}
