package com.github.stm7128.hycohyco.ui.designsystem.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.layout.BottomSheetDefaults as MiuixBottomSheetDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.MiuixPopupUtils
import kotlin.math.roundToInt

private const val PORTRAIT_PARTIAL_HEIGHT_FRACTION = 0.64f
private const val LANDSCAPE_PARTIAL_HEIGHT_FRACTION = 0.78f
private const val EXPANDED_HEIGHT_FRACTION = 0.94f
private const val TWO_STAGE_DIM_ALPHA = 0.42f
private const val SNAP_VELOCITY_THRESHOLD = 550f

/**
 * HyperOS モードで「動画が見える中間高さ」と「全展開」の 2 段階停止を提供するボトムシート。
 *
 * `MiuixPopupUtils.DialogLayout` 上へ描画することで [HycoOverlayHost] 最前面の単一ウィンドウ統合を維持しつつ、
 * リストのネストスクロールとハンドルドラッグで 2 段階スナップおよびスワイプ閉じを制御する。
 */
@Composable
internal fun HyperOsTwoStageBottomSheet(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    onDismissFinished: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val dialogVisibleState = remember { mutableStateOf(visible) }
    dialogVisibleState.value = visible
    val dimAlphaState = remember { mutableFloatStateOf(TWO_STAGE_DIM_ALPHA) }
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
            val partialFraction = if (maxHeight > maxWidth) {
                PORTRAIT_PARTIAL_HEIGHT_FRACTION
            } else {
                LANDSCAPE_PARTIAL_HEIGHT_FRACTION
            }
            val partialHeightPx = maxHeightPx * partialFraction
            val expandedHeightPx = maxHeightPx * EXPANDED_HEIGHT_FRACTION
            val dismissThresholdPx = with(density) { 96.dp.toPx() }
            val latestOnDismissRequest by rememberUpdatedState(onDismissRequest)

            val sheetHeightPx = remember { Animatable(partialHeightPx) }
            val dismissOffsetPx = remember { Animatable(0f) }

            LaunchedEffect(visible) {
                if (visible) {
                    dismissOffsetPx.snapTo(0f)
                    sheetHeightPx.snapTo(partialHeightPx)
                    dimAlphaState.floatValue = TWO_STAGE_DIM_ALPHA
                }
            }

            LaunchedEffect(maxHeightPx) {
                if (visible) {
                    sheetHeightPx.snapTo(sheetHeightPx.value.coerceIn(partialHeightPx, expandedHeightPx))
                }
            }

            fun applyDragDelta(deltaY: Float): Float {
                var remaining = deltaY
                var consumed = 0f
                if (remaining < 0f && dismissOffsetPx.value > 0f) {
                    val backUp = (-remaining).coerceAtMost(dismissOffsetPx.value)
                    coroutineScope.launch {
                        val next = (dismissOffsetPx.value - backUp).coerceAtLeast(0f)
                        dismissOffsetPx.snapTo(next)
                        dimAlphaState.floatValue = TWO_STAGE_DIM_ALPHA * (1f - (next / partialHeightPx).coerceIn(0f, 1f))
                    }
                    remaining += backUp
                    consumed -= backUp
                }
                if (remaining < 0f && sheetHeightPx.value < expandedHeightPx) {
                    val grow = (-remaining).coerceAtMost(expandedHeightPx - sheetHeightPx.value)
                    coroutineScope.launch {
                        sheetHeightPx.snapTo((sheetHeightPx.value + grow).coerceIn(partialHeightPx, expandedHeightPx))
                    }
                    consumed -= grow
                } else if (remaining > 0f) {
                    if (sheetHeightPx.value > partialHeightPx) {
                        val shrink = remaining.coerceAtMost(sheetHeightPx.value - partialHeightPx)
                        coroutineScope.launch {
                            sheetHeightPx.snapTo((sheetHeightPx.value - shrink).coerceIn(partialHeightPx, expandedHeightPx))
                        }
                        remaining -= shrink
                        consumed += shrink
                    }
                    if (remaining > 0f) {
                        coroutineScope.launch {
                            val nextDismiss = (dismissOffsetPx.value + remaining).coerceAtLeast(0f)
                            dismissOffsetPx.snapTo(nextDismiss)
                            dimAlphaState.floatValue = TWO_STAGE_DIM_ALPHA * (1f - (nextDismiss / partialHeightPx).coerceIn(0f, 1f))
                        }
                        consumed += remaining
                    }
                }
                return consumed
            }

            fun settleSheet(velocityY: Float) {
                coroutineScope.launch {
                    val curDismiss = dismissOffsetPx.value
                    val curHeight = sheetHeightPx.value
                    if (curDismiss > 0f) {
                        if (curDismiss > dismissThresholdPx || velocityY > 1200f) {
                            latestOnDismissRequest()
                        } else {
                            dimAlphaState.floatValue = TWO_STAGE_DIM_ALPHA
                            dismissOffsetPx.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow))
                        }
                        return@launch
                    }
                    val targetHeight = when {
                        velocityY < -SNAP_VELOCITY_THRESHOLD -> expandedHeightPx
                        velocityY > SNAP_VELOCITY_THRESHOLD -> partialHeightPx
                        curHeight >= (partialHeightPx + expandedHeightPx) * 0.5f -> expandedHeightPx
                        else -> partialHeightPx
                    }
                    sheetHeightPx.animateTo(targetHeight, spring(stiffness = Spring.StiffnessMediumLow))
                }
            }

            val nestedScrollConnection = remember(partialHeightPx, expandedHeightPx, dismissThresholdPx) {
                object : NestedScrollConnection {
                    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                        if (source != NestedScrollSource.UserInput) return Offset.Zero
                        return if ((available.y < 0f && sheetHeightPx.value < expandedHeightPx) ||
                            (available.y > 0f && dismissOffsetPx.value > 0f)
                        ) {
                            Offset(0f, applyDragDelta(available.y))
                        } else {
                            Offset.Zero
                        }
                    }

                    override fun onPostScroll(
                        consumed: Offset,
                        available: Offset,
                        source: NestedScrollSource
                    ): Offset {
                        if (source != NestedScrollSource.UserInput) return Offset.Zero
                        return if (available.y > 0f) {
                            Offset(0f, applyDragDelta(available.y))
                        } else {
                            Offset.Zero
                        }
                    }

                    override suspend fun onPreFling(available: Velocity): Velocity {
                        if (dismissOffsetPx.value > 0f ||
                            (sheetHeightPx.value > partialHeightPx + 1f && sheetHeightPx.value < expandedHeightPx - 1f)
                        ) {
                            settleSheet(available.y)
                            return available
                        }
                        return Velocity.Zero
                    }

                    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                        if (dismissOffsetPx.value > 0f ||
                            (sheetHeightPx.value > partialHeightPx + 1f && sheetHeightPx.value < expandedHeightPx - 1f)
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
                    .offset { IntOffset(0, dismissOffsetPx.value.roundToInt().coerceAtLeast(0)) }
                    .nestedScroll(nestedScrollConnection)
                    .pointerInput(Unit) { detectTapGestures { /* シート内タップが背景へ透過しないよう消費 */ } },
                shape = RoundedCornerShape(
                    topStart = MiuixBottomSheetDefaults.cornerRadius,
                    topEnd = MiuixBottomSheetDefaults.cornerRadius
                ),
                color = MiuixBottomSheetDefaults.backgroundColor(),
                contentColor = MiuixTheme.colorScheme.onBackground
            ) {
                Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(24.dp)
                            .draggable(
                                orientation = Orientation.Vertical,
                                state = rememberDraggableState { delta -> applyDragDelta(delta) },
                                onDragStopped = { velocity -> settleSheet(velocity) }
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                coroutineScope.launch {
                                    val mid = (partialHeightPx + expandedHeightPx) * 0.5f
                                    val target = if (sheetHeightPx.value >= mid) partialHeightPx else expandedHeightPx
                                    sheetHeightPx.animateTo(target, spring(stiffness = Spring.StiffnessMediumLow))
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .width(36.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(50))
                                .background(MiuixBottomSheetDefaults.dragHandleColor())
                        )
                    }
                    BackHandler(enabled = visible) { onDismissRequest() }
                    CompositionLocalProvider(LocalInOverlaySheet provides true) {
                        SurfaceContentColorBridge(content)
                    }
                }
            }
        }
    }
}
