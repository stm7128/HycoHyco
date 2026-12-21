package com.github.stm7128.hycohyco.ui.guide

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.github.stm7128.hycohyco.domain.model.PlayerGestureMode
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoModalBottomSheet
import com.github.stm7128.hycohyco.ui.designsystem.components.HycoTextButton
import com.github.stm7128.hycohyco.ui.designsystem.components.rememberHasOtherActiveOverlay
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private const val MAX_LAYOUT_WAIT_FRAMES = 6

/**
 * 初回セットアップと設定画面で共通利用するアニメーション付き操作ガイドのボトムシート。
 *
 * `HycoModalBottomSheet` の常設 `visible` 契約を維持しつつ、
 * - 非表示中は `ContentObserver` や `LifecycleEventObserver` を登録しない
 * - 実デモ描画領域と `LazyColumn` 表示領域の交差率（開始 60% / 停止 25%）で自動再生・手動再実演を制御する
 * - 展開直後または手動再実演時にデモが可視条件未満の場合のみ、手動操作優先の最小自動スクロールを行う
 * - 折りたたみ・他項目切替・画面外移動・閉鎖開始・他シート表示・バックグラウンド・破棄で即時停止・保留取消する
 */
@Composable
fun OperationGuideSheet(
    visible: Boolean,
    entryContext: GuideEntryContext,
    gestureMode: PlayerGestureMode?,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    onDismissFinished: () -> Unit = {},
    overlayTag: Any? = null,
    listState: LazyListState = rememberLazyListState(),
) {
    val animatorScale = rememberSystemAnimatorDurationScale(enabled = visible)
    val isReducedMotion = isReducedMotionScale(animatorScale)
    val hasOtherOverlay = if (visible && overlayTag != null) {
        rememberHasOtherActiveOverlay(overlayTag)
    } else {
        false
    }
    val controller = remember { GuideDemoPlaybackController(initialReducedMotion = isReducedMotion) }
    val boundsRegistry = remember { GuideDemoBoundsRegistry() }
    var playbackState by remember { mutableStateOf(controller.state) }
    var expandedItemId by remember { mutableStateOf<GuideItemId?>(null) }
    var lastAutoScrollSessionId by remember { mutableStateOf(-1L) }
    val lifecycleOwner = LocalLifecycleOwner.current

    val syncState: (GuideDemoPlaybackState) -> Unit = { next ->
        if (playbackState != next) {
            playbackState = next
        }
    }

    LaunchedEffect(visible, isReducedMotion) {
        syncState(controller.onReducedMotionChanged(isReducedMotion))
        if (visible) {
            syncState(controller.onSheetDismissingChanged(false))
        } else {
            syncState(controller.onSheetDismissingChanged(true))
            expandedItemId = null
            lastAutoScrollSessionId = -1L
            boundsRegistry.clearAll()
            syncState(controller.onExpandedItemChanged(null))
        }
    }

    LaunchedEffect(visible, hasOtherOverlay) {
        syncState(controller.onHasOtherOverlayChanged(visible && hasOtherOverlay))
    }

    LaunchedEffect(listState, visible, expandedItemId, playbackState.expansionSessionId) {
        val targetId = expandedItemId
        if (!visible || targetId == null) return@LaunchedEffect
        val sessionId = controller.currentExpansionSessionId
        snapshotFlow {
            boundsRegistry.layoutRevision
            listState.firstVisibleItemIndex
            listState.firstVisibleItemScrollOffset
            listState.layoutInfo.viewportSize
            val bounds = boundsRegistry.measureDemoBoundsInViewport(targetId, sessionId)
            if (bounds == null) {
                0f to false
            } else {
                computeDemoVisibleFraction(
                    demoTopPx = bounds.topPx,
                    demoBottomPx = bounds.bottomPx,
                    viewportTopPx = 0f,
                    viewportBottomPx = bounds.viewportHeightPx,
                ) to true
            }
        }
            .distinctUntilChanged()
            .collect { (fraction, isMeasured) ->
                syncState(controller.onDemoVisibilityChanged(targetId, sessionId, fraction, isMeasured))
            }
    }

    // 展開直後にデモ本体が見えていない場合のみ、セッション単位 1 回限りの最小自動スクロールを実行する
    LaunchedEffect(visible, expandedItemId, playbackState.expansionSessionId, isReducedMotion, hasOtherOverlay) {
        val targetId = expandedItemId
        val sessionId = controller.currentExpansionSessionId
        if (!visible || targetId == null || isReducedMotion || hasOtherOverlay) return@LaunchedEffect
        if (lastAutoScrollSessionId == sessionId) return@LaunchedEffect
        lastAutoScrollSessionId = sessionId

        performMinimalDemoScroll(
            listState = listState,
            boundsRegistry = boundsRegistry,
            targetId = targetId,
            sessionId = sessionId,
        )
    }

    // 明示的な手動再実演で可視率不足のときは、初回自動スクロール済みでも最小スクロールを実行して条件確認後に再生する
    LaunchedEffect(
        visible,
        playbackState.pendingReplayItemId,
        playbackState.pendingReplayRequestId,
        playbackState.expansionSessionId,
        isReducedMotion,
        hasOtherOverlay,
    ) {
        val targetId = playbackState.pendingReplayItemId ?: return@LaunchedEffect
        val requestId = playbackState.pendingReplayRequestId
        val sessionId = playbackState.expansionSessionId
        if (!visible || isReducedMotion || hasOtherOverlay) {
            syncState(controller.cancelPendingReplay(targetId, sessionId, requestId))
            return@LaunchedEffect
        }
        try {
            val completed = performMinimalDemoScroll(
                listState = listState,
                boundsRegistry = boundsRegistry,
                targetId = targetId,
                sessionId = sessionId,
            )
            if (!completed) {
                syncState(controller.cancelPendingReplay(targetId, sessionId, requestId))
                return@LaunchedEffect
            }
            val finalBounds = boundsRegistry.measureDemoBoundsInViewport(targetId, sessionId)
            val fraction = if (finalBounds == null) {
                0f
            } else {
                computeDemoVisibleFraction(
                    demoTopPx = finalBounds.topPx,
                    demoBottomPx = finalBounds.bottomPx,
                    viewportTopPx = 0f,
                    viewportBottomPx = finalBounds.viewportHeightPx,
                )
            }
            syncState(
                controller.onPendingReplayScrollFinished(
                    itemId = targetId,
                    sessionId = sessionId,
                    requestId = requestId,
                    visibleFraction = fraction,
                    isMeasured = finalBounds != null,
                )
            )
        } catch (e: CancellationException) {
            syncState(controller.cancelPendingReplay(targetId, sessionId, requestId))
            throw e
        }
    }

    // 非表示時は LifecycleEventObserver を登録しない
    DisposableEffect(lifecycleOwner, visible) {
        if (!visible) return@DisposableEffect onDispose {}
        val initialActive = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        syncState(controller.onLifecycleActiveChanged(initialActive))
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME ->
                    syncState(controller.onLifecycleActiveChanged(true))
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP, Lifecycle.Event.ON_DESTROY ->
                    syncState(controller.onLifecycleActiveChanged(false))
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            syncState(controller.onDisposed())
        }
    }

    val handleDismiss: () -> Unit = {
        syncState(controller.onSheetDismissingChanged(true))
        onDismissRequest()
    }

    HycoModalBottomSheet(
        visible = visible,
        onDismissRequest = handleDismiss,
        onDismissFinished = onDismissFinished,
        title = "操作ガイド",
        endAction = { HycoTextButton(text = "閉じる", onClick = handleDismiss) },
        overlayTag = overlayTag,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .padding(bottom = 12.dp)
                .testTag(OperationGuideTags.SHEET_CONTENT),
        ) {
            OperationGuideContent(
                entryContext = entryContext,
                gestureMode = gestureMode,
                expandedItemId = expandedItemId,
                onToggleItem = { id ->
                    val next = if (expandedItemId == id) null else id
                    expandedItemId = next
                    syncState(controller.onExpandedItemChanged(next))
                },
                listState = listState,
                onViewportPositioned = { coords -> boundsRegistry.updateViewport(coords) },
                demoSlot = { spec, _ ->
                    GuideDemoHost(
                        spec = spec,
                        gestureMode = gestureMode,
                        playbackState = playbackState,
                        onStop = { id -> syncState(controller.stop(id)) },
                        onReplay = { id ->
                            val sessionId = controller.currentExpansionSessionId
                            val measured = boundsRegistry.measureDemoBoundsInViewport(id, sessionId)
                            val fraction = if (measured == null) 0f else computeDemoVisibleFraction(
                                demoTopPx = measured.topPx,
                                demoBottomPx = measured.bottomPx,
                                viewportTopPx = 0f,
                                viewportBottomPx = measured.viewportHeightPx,
                            )
                            // snapshotFlow が同率のまま通知を出さない場合でも最新実測値を反映して判定する
                            controller.onDemoVisibilityChanged(id, sessionId, fraction, measured != null)
                            syncState(controller.replay(id))
                        },
                        onAnimationFinished = { id, generation ->
                            syncState(controller.onAnimationFinished(id, generation))
                        },
                        boundsRegistry = boundsRegistry,
                    )
                },
                modifier = Modifier.weight(1f, fill = false),
            )
        }
    }
}

/**
 * 対象デモが開始閾値未満の場合に最小限だけ自動スクロールする共通ヘルパー。
 * 手動ドラッグ開始を検知した場合は即中断し `false` を返す。
 */
private suspend fun performMinimalDemoScroll(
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
