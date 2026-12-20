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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

internal const val SETTINGS_HIGHLIGHT_DURATION_MS = 1_500L
internal const val MAX_LAYOUT_WAIT_FRAMES = 20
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
) {
    val latestContext by rememberUpdatedState(availabilityContext)
    val latestState by rememberUpdatedState(uiState)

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

    LaunchedEffect(uiState.activeScrollRequest) {
        val request = uiState.activeScrollRequest ?: return@LaunchedEffect
        val isRequestActive = { latestState.activeScrollRequest?.requestId == request.requestId }
        var arrived = false
        try {
            // 1. 受付時の有効性確認
            if (resolveExecutableTarget(request.target, latestContext) == null) return@LaunchedEffect

            // 2. 座標待機（安定2フレームで早期終了、最大20フレーム）
            val stabilized = awaitStableSettingsAnchorSnapshot(
                isStillValid = { isRequestActive() && resolveExecutableTarget(request.target, latestContext) != null },
                resolveSnapshot = { anchorRegistry.resolveSnapshot(request.target) },
            ) ?: return@LaunchedEffect

            // 3. 初回スクロール開始直前の再確認
            val beforeInitial = resolveValidAnchorSnapshot(
                target = request.target,
                context = latestContext,
                anchorRegistry = anchorRegistry,
                expectedToken = stabilized.token,
            ) ?: return@LaunchedEffect

            val initialTargetPx = computeSettingsScrollTargetPx(beforeInitial.yPx, scrollState.maxValue)
            scrollState.animateScrollTo(initialTargetPx)

            // 4. 初回スクロール完了後の再確認（消失・差し替え・手動中断なら即終了）
            withFrameNanos { }
            if (!isRequestActive()) return@LaunchedEffect
            val afterInitial = resolveValidAnchorSnapshot(
                target = request.target,
                context = latestContext,
                anchorRegistry = anchorRegistry,
                expectedToken = beforeInitial.token,
            ) ?: return@LaunchedEffect

            // 5. 補正スクロール開始直前の再確認（最大1回のみ）
            val correctedTargetPx = computeSettingsScrollTargetPx(afterInitial.yPx, scrollState.maxValue)
            if (shouldApplyCorrectionPass(initialTargetPx, correctedTargetPx)) {
                scrollState.animateScrollTo(correctedTargetPx)
                withFrameNanos { }
                if (!isRequestActive()) return@LaunchedEffect
            }

            // 6. 最終到着確定時の再確認と可視性確認
            val finalSnapshot = resolveValidAnchorSnapshot(
                target = request.target,
                context = latestContext,
                anchorRegistry = anchorRegistry,
                expectedToken = beforeInitial.token,
            ) ?: return@LaunchedEffect

            val containerHeightPx = anchorRegistry.resolveContainerHeightPx() ?: scrollState.viewportSize.toFloat()
            val viewportHeightPx = scrollState.viewportSize.takeIf { it > 0 } ?: containerHeightPx.toInt()
            if (!isAnchorVisibleInViewport(finalSnapshot.yPx, finalSnapshot.heightPx, scrollState.value, viewportHeightPx)) {
                return@LaunchedEffect
            }

            stateHolder.onScrollArrived(request.requestId, request.target)
            arrived = true
        } catch (e: CancellationException) {
            stateHolder.onScrollCancelled(request.requestId)
            throw e
        } finally {
            if (!arrived) {
                stateHolder.onScrollCancelled(request.requestId)
            }
        }
    }

    LaunchedEffect(uiState.highlightedTarget) {
        val highlight = uiState.highlightedTarget ?: return@LaunchedEffect
        delay(SETTINGS_HIGHLIGHT_DURATION_MS)
        stateHolder.onHighlightFinished(highlight.requestId)
    }

    // 対象行の Role/状態/文言を上書きしない宣言的 LiveRegion ノード（ハイライト期間中保持し欠落を防ぐ）
    val announcement = uiState.announcement
    if (announcement != null) {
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
