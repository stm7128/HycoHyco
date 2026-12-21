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
 * - 実デモ描画領域と `LazyColumn` 表示領域の交差率（開始 60% / 停止 25%）で再生制御する
 * - 展開直後にデモが画面外の場合のみ、手動スクロール優先の 1 回限定最小自動スクロールを行う
 * - 折りたたみ・他項目切替・画面外移動・閉鎖開始・他シート表示・バックグラウンド・破棄で即時停止する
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
            boundsRegistry.measureVisibleFraction(targetId, sessionId)
        }
            .distinctUntilChanged()
            .collect { fraction ->
                syncState(controller.onDemoVisibilityChanged(targetId, sessionId, fraction))
            }
    }

    // 展開直後にデモ本体が見えていない場合のみ、1 回限りの最小自動スクロールを実行する
    LaunchedEffect(visible, expandedItemId, playbackState.expansionSessionId, isReducedMotion, hasOtherOverlay) {
        val targetId = expandedItemId
        val sessionId = controller.currentExpansionSessionId
        if (!visible || targetId == null || isReducedMotion || hasOtherOverlay) return@LaunchedEffect
        if (lastAutoScrollSessionId == sessionId) return@LaunchedEffect
        lastAutoScrollSessionId = sessionId

        var bounds = boundsRegistry.measureDemoBoundsInViewport(targetId, sessionId)
        var waited = 0
        while (bounds == null && waited < MAX_LAYOUT_WAIT_FRAMES) {
            withFrameNanos { }
            bounds = boundsRegistry.measureDemoBoundsInViewport(targetId, sessionId)
            waited++
        }
        val measured = bounds ?: return@LaunchedEffect
        val delta = computeMinimalDemoScrollDelta(
            demoTopPx = measured.topPx,
            demoBottomPx = measured.bottomPx,
            viewportTopPx = 0f,
            viewportBottomPx = measured.viewportHeightPx,
        )
        if (abs(delta) <= 1f) return@LaunchedEffect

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
    }

    // 非表示時は LifecycleEventObserver を登録しない
    DisposableEffect(lifecycleOwner, visible) {
        if (!visible) {
            return@DisposableEffect onDispose {}
        }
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
        endAction = {
            HycoTextButton(
                text = "閉じる",
                onClick = handleDismiss,
            )
        },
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
                        onReplay = { id -> syncState(controller.replay(id)) },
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
