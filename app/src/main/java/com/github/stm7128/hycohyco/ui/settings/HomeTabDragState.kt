package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.github.stm7128.hycohyco.domain.model.HomeMode

/**
 * [HomeTabEditorSheet] 内のドラッグ＆ドロップ一時状態を保持するコントローラー。
 *
 * 座標はすべて親リストコンテナ上端基準の絶対座標（`containerY`、px）で統一し、
 * 自動スクロール量を指座標へ加算しない。操作ごとにセッショントークンを発行し、
 * 戻る取消・二重終了・古い終了通知による状態破壊を構造的に防ぐ。
 *
 * 4種類の座標の責務:
 * 1. 実際の指座標（[pointerInContainerY]）: 親コンテナ上端を `0f` とし、リスト外（負値・高さ超）をそのまま保持する。
 * 2. 自動スクロール判定座標: [computeHomeTabEdgeScrollDelta] 内で `[0f, viewportHeightPx]` にクランプして判定する。
 * 3. オーバーレイ描画座標（[clampedOverlayTopY]）: クリップ領域内に収めるため `[0f, maxTop]` にクランプする。
 *    対象行がビューポートより大きい場合は `0f` に固定する。
 * 4. 挿入位置判定座標（[draggedCenterInContainerY]）: 描画クランプ前の中心座標を使う。
 *    クランプ後の中心を使うと、大きい対象行や端で見切れた行で先頭・末尾へ移動不能になるため意図的に分離する。
 */
@Stable
internal class HomeTabDragState {
    companion object {
        const val NO_SESSION_ID: Long = 0L
    }

    private var nextSessionId: Long = 0L
    private var grabOffsetFromTopPx: Float = 0f

    var activeSessionId by mutableLongStateOf(NO_SESSION_ID)
        private set

    var draggedMode by mutableStateOf<HomeMode?>(null)
        private set

    var startOrder by mutableStateOf<List<HomeMode>>(emptyList())
        private set

    var targetIndex by mutableIntStateOf(0)
        private set

    var draggedSlotHeightPx by mutableFloatStateOf(0f)
        private set

    var pointerInContainerY by mutableStateOf<Float?>(null)
        private set

    var overlayTopInContainerY by mutableFloatStateOf(0f)
        private set

    var draggedCenterInContainerY by mutableStateOf<Float?>(null)
        private set

    val isDragging: Boolean
        get() = activeSessionId != NO_SESSION_ID && draggedMode != null

    fun isActiveSession(sessionId: Long): Boolean =
        sessionId != NO_SESSION_ID && sessionId == activeSessionId

    /**
     * ドラッグを開始して固有のセッショントークンを返す。
     *
     * 掴み位置は最初の DOWN 座標（[downPointerYInContainer]）と DOWN 時点の対象行上端を基準に算出し、
     * 直後に現在座標（[currentPointerYInContainer]）を反映することでスロップ到達までの移動量を保持する。
     * タッチスロップは差し引かない（差し引くと指とオーバーレイの相対位置が常にスロップ分ずれるため）。
     * 対象行が可視でない場合や既に無効な順序の場合は [NO_SESSION_ID] を返す。
     */
    fun startDrag(
        mode: HomeMode,
        currentOrder: List<HomeMode>,
        layoutInfo: LazyListLayoutInfo,
        downPointerYInContainer: Float,
        currentPointerYInContainer: Float = downPointerYInContainer,
        downItemTopInContainerY: Float? = null,
        downItemHeightPx: Float? = null,
    ): Long {
        val index = currentOrder.indexOf(mode)
        if (index < 0) return NO_SESSION_ID
        val itemInfo = layoutInfo.visibleItemsInfo.firstOrNull { resolveHomeModeKey(it.key) == mode }
            ?: return NO_SESSION_ID

        val itemHeight = itemInfo.size.toFloat().coerceAtLeast(0f)
        val anchorTop = downItemTopInContainerY ?: itemTopInContainerY(itemInfo, layoutInfo.viewportStartOffset)
        val anchorHeight = (downItemHeightPx ?: itemHeight).coerceAtLeast(0f)
        val rawGrabOffset = (downPointerYInContainer - anchorTop).coerceIn(0f, anchorHeight)
        val grabOffset = rawGrabOffset.coerceIn(0f, itemHeight)
        val sessionId = ++nextSessionId

        activeSessionId = sessionId
        draggedMode = mode
        startOrder = currentOrder
        targetIndex = index
        draggedSlotHeightPx = itemHeight
        grabOffsetFromTopPx = grabOffset
        applyPointerPosition(pointerYInContainer = currentPointerYInContainer, layoutInfo = layoutInfo, mode = mode)
        return sessionId
    }

    /**
     * 現在の指の絶対位置（コンテナ座標系）を反映して表示位置と挿入位置を更新する。
     */
    fun updatePointer(
        sessionId: Long,
        pointerYInContainer: Float,
        layoutInfo: LazyListLayoutInfo,
    ) {
        if (!isActiveSession(sessionId)) return
        val mode = draggedMode ?: return
        applyPointerPosition(pointerYInContainer = pointerYInContainer, layoutInfo = layoutInfo, mode = mode)
    }

    /**
     * スクロールやレイアウト更新後に、指位置を変更せず最新の可視行から挿入位置のみを再計算する。
     */
    fun onViewportLayoutChanged(
        sessionId: Long,
        layoutInfo: LazyListLayoutInfo,
    ) {
        if (!isActiveSession(sessionId)) return
        val mode = draggedMode ?: return
        val center = draggedCenterInContainerY ?: return
        targetIndex = resolveDropTargetIndex(
            startOrder = startOrder,
            draggedMode = mode,
            draggedCenterY = center,
            visibleItems = layoutInfo.visibleItemsInfo,
            viewportStartOffset = layoutInfo.viewportStartOffset,
            fallbackTargetIndex = targetIndex,
        )
    }

    /**
     * オーバーレイ描画時のコンテナ内上端 Y 座標（px）を返す。
     */
    fun clampedOverlayTopY(containerHeightPx: Float): Float {
        if (containerHeightPx <= 0f) return overlayTopInContainerY
        val maxTop = (containerHeightPx - draggedSlotHeightPx).coerceAtLeast(0f)
        return overlayTopInContainerY.coerceIn(0f, maxTop)
    }

    /**
     * ドラッグ確定時の `(移動対象, 確定先添字)` を返し、一時状態をリセットする。
     * トークンが一致しない場合（取消済み・二重終了・古い操作）は `null` を返す。
     */
    fun finishDrag(sessionId: Long): Pair<HomeMode, Int>? {
        if (!isActiveSession(sessionId)) return null
        val mode = draggedMode ?: return null
        val resolvedTarget = targetIndex
        reset()
        return mode to resolvedTarget
    }

    /**
     * ドラッグを取り消し、一時状態だけを破棄する。
     *
     * @param sessionId 指定時は一致するセッションのみ取り消す。`null` の場合は現在のアクティブ操作を取り消す。
     */
    fun cancelDrag(sessionId: Long? = null) {
        if (sessionId != null && !isActiveSession(sessionId)) return
        if (activeSessionId == NO_SESSION_ID && draggedMode == null) return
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

    private fun applyPointerPosition(
        pointerYInContainer: Float,
        layoutInfo: LazyListLayoutInfo,
        mode: HomeMode,
    ) {
        val overlayTop = pointerYInContainer - grabOffsetFromTopPx
        val center = overlayTop + draggedSlotHeightPx / 2f
        pointerInContainerY = pointerYInContainer
        overlayTopInContainerY = overlayTop
        draggedCenterInContainerY = center
        targetIndex = resolveDropTargetIndex(
            startOrder = startOrder,
            draggedMode = mode,
            draggedCenterY = center,
            visibleItems = layoutInfo.visibleItemsInfo,
            viewportStartOffset = layoutInfo.viewportStartOffset,
            fallbackTargetIndex = targetIndex,
        )
    }

    private fun reset() {
        activeSessionId = NO_SESSION_ID
        draggedMode = null
        startOrder = emptyList()
        targetIndex = 0
        draggedSlotHeightPx = 0f
        grabOffsetFromTopPx = 0f
        pointerInContainerY = null
        overlayTopInContainerY = 0f
        draggedCenterInContainerY = null
    }
}
