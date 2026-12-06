package com.github.stm7128.hycohyco.ui.designsystem.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.layout.BottomSheetDefaults as MiuixBottomSheetDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.MiuixPopupUtils
import kotlin.math.roundToInt

/**
 * HyperOS モードで「動画が見える初期中間高さ」から「最小〜全展開」まで自由調整できるボトムシート。
 *
 * `MiuixPopupUtils.DialogLayout` 上へ描画することで [HycoOverlayHost] 最前面の単一ウィンドウ統合を維持しつつ、
 * ヘッダー（ハンドル＋任意タイトル行）ドラッグとネストスクロールで自由高さ調整およびスワイプ閉じを制御する。
 */
@Composable
internal fun HyperOsTwoStageBottomSheet(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    onDismissFinished: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    startAction: (@Composable () -> Unit)? = null,
    endAction: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val dialogVisibleState = remember { mutableStateOf(visible) }
    dialogVisibleState.value = visible
    val dimAlphaState = remember { mutableFloatStateOf(BASE_PARTIAL_DIM_ALPHA) }
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current

    MiuixPopupUtils.DialogLayout(
        visible = dialogVisibleState,
        enterTransition = slideInVertically(initialOffsetY = { it }),
        exitTransition = slideOutVertically(targetOffsetY = { it }),
        enableWindowDim = true,
        enableAutoLargeScreen = false,
        dimEnterTransition = fadeIn(),
        dimExitTransition = fadeOut(),
        dimAlpha = dimAlphaState,
        onDismissFinished = onDismissFinished,
        renderInRootScaffold = true
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize().imePadding()) {
            val maxHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
            val maxWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
            val bounds = remember(maxHeightPx, maxWidthPx) {
                resolveSheetHeightBounds(maxHeightPx = maxHeightPx, maxWidthPx = maxWidthPx)
            }
            val dismissThresholdPx = with(density) { 96.dp.toPx() }
            val edgeSnapTolerancePx = with(density) { 16.dp.toPx() }
            val latestOnDismissRequest by rememberUpdatedState(onDismissRequest)

            val sheetHeightPx = remember { Animatable(bounds.partialHeightPx) }
            val dismissOffsetPx = remember { Animatable(0f) }
            var renderedSheetHeightPx by remember { mutableFloatStateOf(bounds.partialHeightPx) }

            LaunchedEffect(visible) {
                if (visible) {
                    dismissOffsetPx.snapTo(0f)
                    sheetHeightPx.snapTo(bounds.partialHeightPx)
                    dimAlphaState.floatValue = BASE_PARTIAL_DIM_ALPHA
                }
            }

            LaunchedEffect(bounds) {
                if (visible) {
                    val clamped = sheetHeightPx.value.coerceIn(bounds.minHeightPx, bounds.expandedHeightPx)
                    sheetHeightPx.snapTo(clamped)
                    dimAlphaState.floatValue = resolvePartialSheetDimAlpha(clamped, dismissOffsetPx.value, bounds)
                }
            }

            fun applyDragDelta(deltaY: Float): Float {
                var remaining = deltaY
                var consumed = 0f
                val effectiveCurHeight = if (renderedSheetHeightPx > 1f) {
                    sheetHeightPx.value.coerceAtMost(renderedSheetHeightPx.coerceAtLeast(bounds.minHeightPx))
                } else {
                    sheetHeightPx.value
                }
                if (remaining < 0f && dismissOffsetPx.value > 0f) {
                    val backUp = (-remaining).coerceAtMost(dismissOffsetPx.value)
                    val nextDismiss = (dismissOffsetPx.value - backUp).coerceAtLeast(0f)
                    coroutineScope.launch {
                        dismissOffsetPx.snapTo(nextDismiss)
                        dimAlphaState.floatValue = resolvePartialSheetDimAlpha(sheetHeightPx.value, nextDismiss, bounds)
                    }
                    remaining += backUp
                    consumed -= backUp
                }
                if (remaining < 0f && sheetHeightPx.value < bounds.expandedHeightPx) {
                    val grow = (-remaining).coerceAtMost(bounds.expandedHeightPx - sheetHeightPx.value)
                    val nextHeight = (sheetHeightPx.value + grow).coerceIn(bounds.minHeightPx, bounds.expandedHeightPx)
                    coroutineScope.launch {
                        sheetHeightPx.snapTo(nextHeight)
                        dimAlphaState.floatValue = resolvePartialSheetDimAlpha(nextHeight, dismissOffsetPx.value, bounds)
                    }
                    consumed -= grow
                } else if (remaining > 0f) {
                    val curHeight = if (effectiveCurHeight < sheetHeightPx.value) effectiveCurHeight else sheetHeightPx.value
                    if (curHeight > bounds.minHeightPx) {
                        val shrink = remaining.coerceAtMost(curHeight - bounds.minHeightPx)
                        val nextHeight = (curHeight - shrink).coerceIn(bounds.minHeightPx, bounds.expandedHeightPx)
                        coroutineScope.launch {
                            sheetHeightPx.snapTo(nextHeight)
                            dimAlphaState.floatValue = resolvePartialSheetDimAlpha(nextHeight, dismissOffsetPx.value, bounds)
                        }
                        remaining -= shrink
                        consumed += shrink
                    }
                    if (remaining > 0f) {
                        val nextDismiss = (dismissOffsetPx.value + remaining).coerceAtLeast(0f)
                        coroutineScope.launch {
                            dismissOffsetPx.snapTo(nextDismiss)
                            dimAlphaState.floatValue = resolvePartialSheetDimAlpha(sheetHeightPx.value, nextDismiss, bounds)
                        }
                        consumed += remaining
                    }
                }
                return consumed
            }

            fun settleSheet(velocityY: Float) {
                coroutineScope.launch {
                    val curDismiss = dismissOffsetPx.value
                    if (curDismiss > 0f) {
                        if (shouldDismissSheetOnRelease(curDismiss, velocityY, dismissThresholdPx)) {
                            latestOnDismissRequest()
                        } else {
                            dimAlphaState.floatValue = resolvePartialSheetDimAlpha(sheetHeightPx.value, 0f, bounds)
                            dismissOffsetPx.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                        }
                        return@launch
                    }
                    val targetHeight = resolveSheetTargetHeight(
                        currentHeightPx = sheetHeightPx.value,
                        velocityY = velocityY,
                        bounds = bounds,
                        edgeSnapTolerancePx = edgeSnapTolerancePx
                    )
                    sheetHeightPx.animateTo(targetHeight, spring(stiffness = Spring.StiffnessMediumLow))
                    dimAlphaState.floatValue = resolvePartialSheetDimAlpha(targetHeight, 0f, bounds)
                }
            }

            val nestedScrollConnection = remember(bounds, dismissThresholdPx, edgeSnapTolerancePx) {
                object : NestedScrollConnection {
                    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                        if (source != NestedScrollSource.UserInput) return Offset.Zero
                        return if ((available.y < 0f && sheetHeightPx.value < bounds.expandedHeightPx) ||
                            (available.y > 0f && dismissOffsetPx.value > 0f)
                        ) {
                            Offset(0f, applyDragDelta(available.y))
                        } else {
                            Offset.Zero
                        }
                    }

                    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                        if (source != NestedScrollSource.UserInput) return Offset.Zero
                        return if (available.y > 0f) Offset(0f, applyDragDelta(available.y)) else Offset.Zero
                    }

                    override suspend fun onPreFling(available: Velocity): Velocity {
                        val draggingHeight = sheetHeightPx.value > bounds.minHeightPx + 1f &&
                            sheetHeightPx.value < bounds.expandedHeightPx - 1f
                        if (dismissOffsetPx.value > 0f || draggingHeight) {
                            settleSheet(available.y)
                            return available
                        }
                        return Velocity.Zero
                    }

                    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                        if (dismissOffsetPx.value > 0f ||
                            (sheetHeightPx.value > bounds.minHeightPx + 1f && sheetHeightPx.value < bounds.expandedHeightPx - 1f)
                        ) {
                            settleSheet(available.y)
                        }
                        return Velocity.Zero
                    }
                }
            }

            Box(
                modifier = Modifier.fillMaxSize().clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismissRequest
                )
            )

            val currentCapDp = with(density) { sheetHeightPx.value.coerceAtLeast(1f).toDp() }
            Surface(
                modifier = modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .heightIn(max = currentCapDp)
                    .onSizeChanged { renderedSheetHeightPx = it.height.toFloat() }
                    .offset { IntOffset(0, dismissOffsetPx.value.roundToInt().coerceAtLeast(0)) }
                    .nestedScroll(nestedScrollConnection)
                    .pointerInput(Unit) { detectTapGestures { /* シート内タップを消費 */ } },
                shape = RoundedCornerShape(
                    topStart = MiuixBottomSheetDefaults.cornerRadius,
                    topEnd = MiuixBottomSheetDefaults.cornerRadius
                ),
                color = MiuixBottomSheetDefaults.backgroundColor(),
                contentColor = MiuixTheme.colorScheme.onBackground
            ) {
                Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
                    TwoStageSheetHeader(
                        title = title,
                        startAction = startAction,
                        endAction = endAction,
                        onDragDelta = { delta -> applyDragDelta(delta) },
                        onDragStopped = { velocity -> settleSheet(velocity) },
                        onHandleTap = {
                            coroutineScope.launch {
                                val mid = (bounds.partialHeightPx + bounds.expandedHeightPx) * 0.5f
                                val target = if (sheetHeightPx.value >= mid) bounds.partialHeightPx else bounds.expandedHeightPx
                                sheetHeightPx.animateTo(target, spring(stiffness = Spring.StiffnessMediumLow))
                                dimAlphaState.floatValue = resolvePartialSheetDimAlpha(target, 0f, bounds)
                            }
                        }
                    )
                    BackHandler(enabled = visible) { onDismissRequest() }
                    CompositionLocalProvider(LocalInOverlaySheet provides true) {
                        SurfaceContentColorBridge(content)
                    }
                }
            }
        }
    }
}
