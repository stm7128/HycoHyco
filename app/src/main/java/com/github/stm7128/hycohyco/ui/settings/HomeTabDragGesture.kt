package com.github.stm7128.hycohyco.ui.settings

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.HomeMode
import kotlin.math.abs
import kotlinx.coroutines.CancellationException

/**
 * 可視中の各行のドラッグハンドル座標を保持する非 Snapshot レジストリ。
 *
 * スクロール中に毎フレーム `State` を更新せず、`down` 判定時にのみ親コンテナ基準の
 * 可視バウンディングボックスを算出する。
 */
internal class HomeTabHandleBoundsRegistry {
    private var containerCoordinates: LayoutCoordinates? = null
    private val handleCoordinates = HashMap<HomeMode, LayoutCoordinates>()

    fun setContainerCoordinates(coordinates: LayoutCoordinates) {
        containerCoordinates = coordinates
    }

    fun register(mode: HomeMode, coordinates: LayoutCoordinates) {
        handleCoordinates[mode] = coordinates
    }

    fun remove(mode: HomeMode) {
        handleCoordinates.remove(mode)
    }

    fun clear() {
        handleCoordinates.clear()
        containerCoordinates = null
    }

    fun hitTest(pointerInContainer: Offset): HomeMode? {
        val container = containerCoordinates ?: return null
        if (!container.isAttached) return null
        for ((mode, coords) in handleCoordinates) {
            if (!coords.isAttached) continue
            val rect = container.localBoundingBoxOf(coords, clipBounds = true)
            if (!rect.isEmpty && rect.contains(pointerInContainer)) {
                return mode
            }
        }
        return null
    }
}

/**
 * `LazyColumn` の親コンテナに付与するドラッグ操作所有者 Modifier。
 *
 * - 固定キー `pointerInput(Unit)` を用いるため、再コンポジションや元の行の破棄で中断されない。
 * - `PointerEventPass.Initial` でハンドル上の縦ドラッグのみ排他制御し、ハンドル外では
 *   通常のリストスクロール・クリック・スイッチ操作・シートスワイプを妨げない。
 * - 戻る操作等でドラッグが取り消された後も、同じ指が離れるまでイベントを消費し、
 *   誤スクロール・誤閉鎖・再確定を防止する。
 */
internal fun Modifier.homeTabDragContainer(
    dragState: HomeTabDragState,
    handleBoundsRegistry: HomeTabHandleBoundsRegistry,
    canEdit: Boolean,
    currentOrder: List<HomeMode>,
    layoutInfoProvider: () -> LazyListLayoutInfo,
    onCommitMove: (HomeMode, Int) -> Unit,
): Modifier = composed {
    val latestCanEdit by rememberUpdatedState(canEdit)
    val latestOrder by rememberUpdatedState(currentOrder)
    val latestLayoutInfo by rememberUpdatedState(layoutInfoProvider)
    val latestOnCommitMove by rememberUpdatedState(onCommitMove)

    pointerInput(dragState, handleBoundsRegistry) {
        val touchSlop = viewConfiguration.touchSlop
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (!latestCanEdit || dragState.isDragging) return@awaitEachGesture
            val hitMode = handleBoundsRegistry.hitTest(down.position) ?: return@awaitEachGesture

            val pointerId = down.id
            val downPos = down.position
            // DOWN 時点で対象行のレイアウトを確定し、掴み位置をスロップ超え時の座標へ吸収させない
            val downLayoutInfo = latestLayoutInfo()
            val downItemInfo = downLayoutInfo.visibleItemsInfo.firstOrNull { resolveHomeModeKey(it.key) == hitMode }
                ?: return@awaitEachGesture
            val downItemTop = itemTopInContainerY(downItemInfo, downLayoutInfo.viewportStartOffset)
            val downItemHeight = downItemInfo.size.toFloat().coerceAtLeast(0f)
            var sessionId = HomeTabDragState.NO_SESSION_ID
            var ownedGesture = false
            try {
                while (true) {
                    val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == pointerId }

                    if (change == null) {
                        if (sessionId != HomeTabDragState.NO_SESSION_ID) {
                            dragState.cancelDrag(sessionId)
                        }
                        break
                    }

                    if (!ownedGesture) {
                        if (!change.pressed) break
                        if (change.isConsumed) break
                        val dx = change.position.x - downPos.x
                        val dy = change.position.y - downPos.y
                        if (abs(dx) > touchSlop && abs(dx) > abs(dy)) {
                            // 横方向操作は奪わず通常のジェスチャー判定へ委ねる
                            break
                        }
                        if (abs(dy) > touchSlop && latestCanEdit && !dragState.isDragging) {
                            sessionId = dragState.startDrag(
                                mode = hitMode,
                                currentOrder = latestOrder,
                                layoutInfo = latestLayoutInfo(),
                                downPointerYInContainer = downPos.y,
                                currentPointerYInContainer = change.position.y,
                                downItemTopInContainerY = downItemTop,
                                downItemHeightPx = downItemHeight,
                            )
                            if (sessionId == HomeTabDragState.NO_SESSION_ID) break
                            ownedGesture = true
                            change.consume()
                        }
                    } else {
                        if (!change.pressed) {
                            val finishedNaturally = !change.isConsumed
                            val stillActive = dragState.isActiveSession(sessionId)
                            if (finishedNaturally && stillActive) {
                                // UP 座標が直前の MOVE と異なる場合も最終指位置を反映してから確定する
                                dragState.updatePointer(
                                    sessionId = sessionId,
                                    pointerYInContainer = change.position.y,
                                    layoutInfo = latestLayoutInfo(),
                                )
                                dragState.finishDrag(sessionId)?.let { (mode, target) ->
                                    latestOnCommitMove(mode, target)
                                }
                            } else {
                                dragState.cancelDrag(sessionId)
                            }
                            if (finishedNaturally) {
                                change.consume()
                            }
                            break
                        }
                        if (change.isConsumed) {
                            dragState.cancelDrag(sessionId)
                            break
                        }
                        change.consume()
                        if (dragState.isActiveSession(sessionId)) {
                            dragState.updatePointer(
                                sessionId = sessionId,
                                pointerYInContainer = change.position.y,
                                layoutInfo = latestLayoutInfo(),
                            )
                        }
                    }
                }
            } catch (ce: CancellationException) {
                if (sessionId != HomeTabDragState.NO_SESSION_ID) {
                    dragState.cancelDrag(sessionId)
                }
                throw ce
            } finally {
                if (sessionId != HomeTabDragState.NO_SESSION_ID) {
                    dragState.cancelDrag(sessionId)
                }
            }
        }
    }
}

/**
 * ドラッグ中に指がリスト上下端付近へ入ったとき、経過時間ベースで自動スクロールを行う効果。
 *
 * スクロール限界では無駄な更新を行わず、実消費量があった場合のみ挿入位置を再計算する。
 */
@Composable
internal fun HomeTabAutoScrollEffect(
    dragState: HomeTabDragState,
    lazyListState: LazyListState,
    containerHeightPx: Float,
) {
    val density = LocalDensity.current
    val latestContainerHeightPx by rememberUpdatedState(containerHeightPx)
    val activeSessionId = dragState.activeSessionId
    LaunchedEffect(activeSessionId) {
        if (activeSessionId == HomeTabDragState.NO_SESSION_ID) return@LaunchedEffect
        val edgeZonePx = with(density) { HOME_TAB_EDGE_ZONE_DP.dp.toPx() }
        val maxSpeedPxPerSec = with(density) { HOME_TAB_MAX_AUTO_SCROLL_SPEED_DP_PER_SEC.dp.toPx() }
        var lastFrameNanos: Long? = null

        while (dragState.isActiveSession(activeSessionId)) {
            val frameNanos = withFrameNanos { it }
            val previousNanos = lastFrameNanos
            lastFrameNanos = frameNanos
            if (previousNanos == null || frameNanos <= previousNanos) continue

            val dtSeconds = (frameNanos - previousNanos) / 1_000_000_000f
            val delta = computeHomeTabEdgeScrollDelta(
                pointerYInContainer = dragState.pointerInContainerY,
                viewportHeightPx = latestContainerHeightPx,
                edgeZonePx = edgeZonePx,
                maxSpeedPxPerSec = maxSpeedPxPerSec,
                frameDeltaSeconds = dtSeconds,
            )
            if (delta == 0f) continue
            if (delta < 0f && !lazyListState.canScrollBackward) continue
            if (delta > 0f && !lazyListState.canScrollForward) continue

            val consumed = lazyListState.scrollBy(delta)
            if (consumed != 0f) {
                dragState.onViewportLayoutChanged(activeSessionId, lazyListState.layoutInfo)
            }
        }
    }
}
