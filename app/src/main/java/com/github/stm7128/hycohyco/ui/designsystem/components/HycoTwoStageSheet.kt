package com.github.stm7128.hycohyco.ui.designsystem.components

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import top.yukonga.miuix.kmp.layout.BottomSheetDefaults as MiuixBottomSheetDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.MiuixPopupUtils
import kotlin.math.roundToInt

/**
 * HyperOS モードで「動画が見える初期中間高さ」から「最小〜全展開」まで自由調整できるボトムシート。
 *
 * `MiuixPopupUtils.DialogLayout` 上へ描画することで [HycoOverlayHost] 最前面の単一ウィンドウ統合を維持しつつ、
 * [TwoStageSheetController] を通じてヘッダードラッグとネストスクロールによる自由高さ調整・閉鎖を制御する。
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
    SideEffect { dialogVisibleState.value = visible }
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
        TwoStageSheetBody(
            visible = visible,
            onDismissRequest = onDismissRequest,
            dimAlphaState = dimAlphaState,
            cornerRadius = MiuixBottomSheetDefaults.cornerRadius,
            containerColor = MiuixBottomSheetDefaults.backgroundColor(),
            contentColor = MiuixTheme.colorScheme.onBackground,
            dragHandleColor = MiuixBottomSheetDefaults.dragHandleColor(),
            isMiuix = true,
            includeScrimClickLayer = true,
            modifier = modifier,
            title = title,
            startAction = startAction,
            endAction = endAction,
            content = content,
        )
    }
}

/**
 * HyperOS / Material You 共通の自由高さ調整シート本体（バーのみ高さ調整・リスト上スクロール独立）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TwoStageSheetBody(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    dimAlphaState: MutableFloatState,
    cornerRadius: Dp,
    containerColor: Color,
    contentColor: Color,
    dragHandleColor: Color,
    isMiuix: Boolean,
    includeScrimClickLayer: Boolean,
    modifier: Modifier = Modifier,
    title: String? = null,
    startAction: (@Composable () -> Unit)? = null,
    endAction: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val maxHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val maxWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val bounds = remember(maxHeightPx, maxWidthPx) {
            resolveSheetHeightBounds(maxHeightPx = maxHeightPx, maxWidthPx = maxWidthPx)
        }
        val dismissThresholdPx = with(density) { 96.dp.toPx() }
        val edgeSnapTolerancePx = with(density) { 16.dp.toPx() }

        val controller = remember {
            TwoStageSheetController(
                initialBounds = bounds,
                initialMaxHeightPx = maxHeightPx,
                dimAlphaState = dimAlphaState,
                coroutineScope = coroutineScope
            )
        }
        SideEffect {
            controller.dismissThresholdPx = dismissThresholdPx
            controller.edgeSnapTolerancePx = edgeSnapTolerancePx
            controller.onDismissRequest = onDismissRequest
        }

        LaunchedEffect(visible) {
            if (visible) {
                controller.bounds = bounds
                controller.resetForOpen(maxHeightPx)
            }
        }

        LaunchedEffect(bounds, maxHeightPx) {
            controller.onBoundsChanged(
                newMaxHeightPx = maxHeightPx,
                newBounds = bounds,
                visible = visible
            )
        }

        val nestedScrollConnection = remember(controller) {
            controller.createNestedScrollConnection()
        }

        if (includeScrimClickLayer) {
            Box(
                modifier = Modifier.fillMaxSize().clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismissRequest
                )
            )
        }

        val currentCapDp = with(density) { controller.sheetHeightPx.coerceAtLeast(1f).toDp() }
        var predictiveOffsetPx by remember { mutableFloatStateOf(0f) }
        LaunchedEffect(visible) {
            if (!visible) predictiveOffsetPx = 0f
        }
        val maxSheetWidth = if (isMiuix) Dp.Unspecified else BottomSheetDefaults.SheetMaxWidth
        Surface(
            modifier = modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .imePadding()
                .widthIn(max = maxSheetWidth)
                .fillMaxWidth()
                .heightIn(max = currentCapDp)
                .onSizeChanged { controller.renderedSheetHeightPx = it.height.toFloat() }
                .offset {
                    val totalOffset = controller.dismissOffsetPx + predictiveOffsetPx
                    IntOffset(0, totalOffset.roundToInt().coerceAtLeast(0))
                }
                .nestedScroll(nestedScrollConnection)
                .pointerInput(Unit) { detectTapGestures { /* シート内タップを消費 */ } },
            shape = RoundedCornerShape(
                topStart = cornerRadius,
                topEnd = cornerRadius
            ),
            color = containerColor,
            contentColor = contentColor
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars.exclude(WindowInsets.ime))
            ) {
                TwoStageSheetHeader(
                    title = title,
                    startAction = startAction,
                    endAction = endAction,
                    isMiuix = isMiuix,
                    dragHandleColor = dragHandleColor,
                    titleColor = contentColor,
                    onDragDelta = { delta -> controller.applyDragDelta(delta) },
                    onDragStopped = { velocity -> controller.settleSheet(velocity) },
                    onHandleTap = { controller.togglePartialAndExpanded() }
                )
                PredictiveBackHandler(enabled = visible) { progress: Flow<BackEventCompat> ->
                    try {
                        progress.collect { backEvent ->
                            predictiveOffsetPx = backEvent.progress * (controller.renderedSheetHeightPx * 0.15f)
                        }
                        predictiveOffsetPx = 0f
                        onDismissRequest()
                    } catch (e: CancellationException) {
                        predictiveOffsetPx = 0f
                        throw e
                    }
                }
                CompositionLocalProvider(LocalInOverlaySheet provides true) {
                    SurfaceContentColorBridge(content)
                }
            }
        }
    }
}
