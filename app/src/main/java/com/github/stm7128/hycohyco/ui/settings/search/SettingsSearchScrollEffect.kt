package com.github.stm7128.hycohyco.ui.settings.search

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlinx.coroutines.delay

internal const val SETTINGS_HIGHLIGHT_DURATION_MS = 1_500L
// 120Hz 端末（約 8.3ms/frame）でもサブ画面入場遷移（220ms）を十分跨げる待機上限
internal const val MAX_LAYOUT_WAIT_FRAMES = 40
internal const val REQUIRED_STABLE_FRAMES = 2
internal const val ANCHOR_STABILITY_TOLERANCE_PX = 1f

/**
 * 座標が有効かつ連続 [requiredStableFrames] フレーム安定するまで待機するテスト可能な関数。
 * 早期に安定したら即終了し、消失・無効化・待機上限超過時は null を返して安全に破棄する。
 */
internal suspend fun awaitStableSettingsAnchorSnapshot(
    maxFrames: Int = MAX_LAYOUT_WAIT_FRAMES,
    requiredStableFrames: Int = REQUIRED_STABLE_FRAMES,
    stabilityTolerancePx: Float = ANCHOR_STABILITY_TOLERANCE_PX,
    awaitFrame: suspend () -> Unit = { withFrameNanos { } },
    isStillValid: () -> Boolean,
    resolveSnapshot: () -> SettingsAnchorSnapshot?,
): SettingsAnchorSnapshot? {
    if (maxFrames <= 0 || requiredStableFrames <= 0) return null
    var lastSnapshot: SettingsAnchorSnapshot? = null
    var stableCount = 0

    for (frame in 0 until maxFrames) {
        awaitFrame()
        if (!isStillValid()) return null

        val current = resolveSnapshot()
        if (current == null) {
            lastSnapshot = null
            stableCount = 0
            continue
        }

        val previous = lastSnapshot
        val isSameAndStable = previous != null &&
            previous.token === current.token &&
            abs(current.yPx - previous.yPx) <= stabilityTolerancePx

        if (isSameAndStable) {
            stableCount += 1
        } else {
            lastSnapshot = current
            stableCount = 1
        }

        if (stableCount >= requiredStableFrames) {
            return current
        }
    }
    return null
}

/**
 * 対象が最新の表示条件で有効かつ、登録済み・attached・要求トークン一致であることを検証する共通関数。
 */
internal fun resolveValidAnchorSnapshot(
    target: SettingsSearchTarget,
    context: SettingsAvailabilityContext,
    anchorRegistry: SettingsAnchorRegistry,
    expectedToken: Any? = null,
): SettingsAnchorSnapshot? {
    val executable = resolveExecutableTarget(target, context) ?: return null
    val snapshot = anchorRegistry.resolveSnapshot(executable) ?: return null
    if (expectedToken != null && snapshot.token !== expectedToken) return null
    return snapshot
}

/**
 * 現在のスクロール要求が継続可能か（要求ID一致・競合オーバーレイなし・最新条件で有効）を判定する。
 */
internal fun canContinueSettingsSearchScroll(
    requestId: Long,
    activeRequestId: Long?,
    hasCompetingOverlay: Boolean,
    target: SettingsSearchTarget,
    context: SettingsAvailabilityContext,
): Boolean =
    activeRequestId == requestId &&
        !hasCompetingOverlay &&
        resolveExecutableTarget(target, context) != null

/**
 * 設定検索のスクロール実行・1回限り補正・到着確定までを全6時点の有効性・競合検査付きで行う。
 * 取消時は [onCancelled] を1回だけ呼び出し、`CancellationException` は再送出する。
 */
internal suspend fun executeSettingsSearchScroll(
    request: SettingsScrollRequest,
    getActiveRequestId: () -> Long?,
    hasCompetingOverlay: () -> Boolean,
    getContext: () -> SettingsAvailabilityContext,
    resolveSnapshot: (SettingsSearchTarget, Any?) -> SettingsAnchorSnapshot?,
    resolveContainerHeightPx: () -> Float?,
    getMaxScrollPx: () -> Int,
    getScrollValuePx: () -> Int,
    getViewportSizePx: () -> Int,
    topViewportInsetPx: Float = 0f,
    getTopViewportInsetPx: () -> Float = { topViewportInsetPx },
    awaitFrame: suspend () -> Unit = { withFrameNanos { } },
    animateScrollTo: suspend (Int) -> Unit,
    onArrived: (Long, SettingsSearchTarget) -> Unit,
    onCancelled: (Long) -> Unit,
): Boolean {
    val isStillValid = {
        canContinueSettingsSearchScroll(
            requestId = request.requestId,
            activeRequestId = getActiveRequestId(),
            hasCompetingOverlay = hasCompetingOverlay(),
            target = request.target,
            context = getContext(),
        )
    }
    var arrived = false
    try {
        // 1. 受付時の有効性・競合確認
        if (!isStillValid()) return false

        // 2. 座標待機（安定2フレームで早期終了、最大 MAX_LAYOUT_WAIT_FRAMES フレーム）
        val stabilized = awaitStableSettingsAnchorSnapshot(
            awaitFrame = awaitFrame,
            isStillValid = isStillValid,
            resolveSnapshot = { resolveSnapshot(request.target, null) },
        ) ?: return false

        // 3. 初回スクロール開始直前の再確認
        if (!isStillValid()) return false
        val beforeInitial = resolveSnapshot(request.target, stabilized.token) ?: return false

        val initialTargetPx = computeSettingsScrollTargetPx(
            anchorTopPx = beforeInitial.yPx,
            maxScrollPx = getMaxScrollPx(),
            topViewportInsetPx = getTopViewportInsetPx(),
        )
        animateScrollTo(initialTargetPx)

        // 4. 初回スクロール完了後の再確認（消失・差し替え・手動中断・競合なら即終了）
        awaitFrame()
        if (!isStillValid()) return false
        val afterInitial = resolveSnapshot(request.target, beforeInitial.token) ?: return false

        // 5. 補正スクロール開始直前の再確認（最大1回のみ）
        val correctedTargetPx = computeSettingsScrollTargetPx(
            anchorTopPx = afterInitial.yPx,
            maxScrollPx = getMaxScrollPx(),
            topViewportInsetPx = getTopViewportInsetPx(),
        )
        if (shouldApplyCorrectionPass(initialTargetPx, correctedTargetPx)) {
            animateScrollTo(correctedTargetPx)
            awaitFrame()
            if (!isStillValid()) return false
        }

        // 6. 最終到着確定時の再確認と可視性確認（上部固定ヘッダー裏は不可視扱い）
        if (!isStillValid()) return false
        val finalSnapshot = resolveSnapshot(request.target, beforeInitial.token) ?: return false

        val containerHeightPx = resolveContainerHeightPx() ?: getViewportSizePx().toFloat()
        val viewportHeightPx = getViewportSizePx().takeIf { it > 0 } ?: containerHeightPx.toInt()
        if (
            !isAnchorVisibleInViewport(
                anchorTopPx = finalSnapshot.yPx,
                anchorHeightPx = finalSnapshot.heightPx,
                scrollPx = getScrollValuePx(),
                viewportHeightPx = viewportHeightPx,
                topViewportInsetPx = getTopViewportInsetPx(),
            )
        ) {
            return false
        }

        onArrived(request.requestId, request.target)
        arrived = true
        return true
    } finally {
        if (!arrived) {
            onCancelled(request.requestId)
        }
    }
}

/**
 * 設定検索のスクロール実行・1回限りの位置補正・手動スクロール競合抑止・強調時間管理を行う副作用コンポーザブル。
 * 固定 delay によるタイミング調整は行わず、フレーム単位で座標安定を待機する。
 */
@Composable
internal fun SettingsSearchNavigationEffect(
    stateHolder: SettingsSearchStateHolder,
    uiState: SettingsSearchUiState,
    scrollState: ScrollState,
    anchorRegistry: SettingsAnchorRegistry,
    availabilityContext: SettingsAvailabilityContext,
    hasCompetingOverlay: Boolean,
    topViewportInsetPx: Float = 0f,
) {
    val latestContext by rememberUpdatedState(availabilityContext)
    val latestState by rememberUpdatedState(uiState)
    val latestHasCompetingOverlay by rememberUpdatedState(hasCompetingOverlay)
    val latestScrollState by rememberUpdatedState(scrollState)
    val latestTopViewportInsetPx by rememberUpdatedState(topViewportInsetPx)

    LaunchedEffect(hasCompetingOverlay) {
        if (hasCompetingOverlay) {
            stateHolder.cancelNavigation()
        }
    }

    // ユーザーの明示的なドラッグ開始のみを検出し、プログラムスクロール終了との競合を避ける
    LaunchedEffect(scrollState.interactionSource) {
        scrollState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) {
                stateHolder.cancelNavigation()
            }
        }
    }

    // 競合解消時に旧要求を再起動しないよう hasCompetingOverlay はキーに含めず最新値を参照する
    LaunchedEffect(uiState.activeScrollRequest) {
        val request = uiState.activeScrollRequest ?: return@LaunchedEffect
        executeSettingsSearchScroll(
            request = request,
            getActiveRequestId = { latestState.activeScrollRequest?.requestId },
            hasCompetingOverlay = { latestHasCompetingOverlay },
            getContext = { latestContext },
            resolveSnapshot = { target, expectedToken ->
                resolveValidAnchorSnapshot(target, latestContext, anchorRegistry, expectedToken)
            },
            resolveContainerHeightPx = anchorRegistry::resolveContainerHeightPx,
            getMaxScrollPx = { latestScrollState.maxValue },
            getScrollValuePx = { latestScrollState.value },
            getViewportSizePx = { latestScrollState.viewportSize },
            topViewportInsetPx = latestTopViewportInsetPx,
            getTopViewportInsetPx = { latestTopViewportInsetPx },
            animateScrollTo = { targetPx -> latestScrollState.animateScrollTo(targetPx) },
            onArrived = stateHolder::onScrollArrived,
            onCancelled = stateHolder::onScrollCancelled,
        )
    }

    LaunchedEffect(uiState.highlightedTarget) {
        val highlight = uiState.highlightedTarget ?: return@LaunchedEffect
        delay(SETTINGS_HIGHLIGHT_DURATION_MS)
        stateHolder.onHighlightFinished(highlight.requestId)
    }

    // 対象行の Role/状態/文言を上書きしない宣言的 LiveRegion ノード（ハイライト期間中保持し欠落を防ぐ）
    val announcement = uiState.announcement
    if (announcement != null && !hasCompetingOverlay) {
        key(announcement.requestId) {
            Box(
                modifier = Modifier
                    .size(1.dp)
                    .testTag("settings_search_announcement")
                    .semantics {
                        liveRegion = LiveRegionMode.Polite
                        contentDescription = announcement.message
                    },
            )
        }
    }
}
