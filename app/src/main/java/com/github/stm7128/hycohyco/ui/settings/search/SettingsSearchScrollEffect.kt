package com.github.stm7128.hycohyco.ui.settings.search

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

internal const val SETTINGS_HIGHLIGHT_DURATION_MS = 1_500L
private const val MAX_LAYOUT_WAIT_FRAMES = 20

/**
 * 設定検索のスクロール実行・1回限りの位置補正・手動スクロール競合抑止・強調時間管理を行う副作用コンポーザブル。
 * 固定 delay によるタイミング調整は行わず、フレーム単位で座標配置を待機する。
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
    var isProgrammaticScrolling by remember { mutableStateOf(false) }

    LaunchedEffect(hasCompetingOverlay) {
        if (hasCompetingOverlay) {
            stateHolder.cancelNavigation()
        }
    }

    LaunchedEffect(scrollState.isScrollInProgress, isProgrammaticScrolling) {
        if (scrollState.isScrollInProgress && !isProgrammaticScrolling) {
            stateHolder.cancelNavigation()
        }
    }

    LaunchedEffect(uiState.activeScrollRequest) {
        val request = uiState.activeScrollRequest ?: return@LaunchedEffect
        val target = resolveExecutableTarget(request.target, latestContext)
        if (target == null) {
            stateHolder.onScrollCancelled(request.requestId)
            return@LaunchedEffect
        }

        // IME 閉鎖や再配置の完了をフレーム単位で有限回だけ待つ
        var resolvedY: Float? = null
        repeat(MAX_LAYOUT_WAIT_FRAMES) {
            withFrameNanos { }
            val candidate = anchorRegistry.resolveTargetYPx(target)
            if (candidate != null) {
                resolvedY = candidate
                return@repeat
            }
        }
        val initialY = resolvedY ?: anchorRegistry.resolveTargetYPx(target)
        if (initialY == null) {
            stateHolder.onScrollCancelled(request.requestId)
            return@LaunchedEffect
        }

        val initialTargetPx = computeSettingsScrollTargetPx(initialY, scrollState.maxValue)
        isProgrammaticScrolling = true
        try {
            scrollState.animateScrollTo(initialTargetPx)
        } finally {
            isProgrammaticScrolling = false
        }

        // レイアウト変化後の補正は同一要求につき最大1回のみ
        withFrameNanos { }
        val afterY = anchorRegistry.resolveTargetYPx(target)
        if (afterY != null) {
            val correctedTargetPx = computeSettingsScrollTargetPx(afterY, scrollState.maxValue)
            if (shouldApplyCorrectionPass(initialTargetPx, correctedTargetPx)) {
                isProgrammaticScrolling = true
                try {
                    scrollState.animateScrollTo(correctedTargetPx)
                } finally {
                    isProgrammaticScrolling = false
                }
            }
        }

        stateHolder.onScrollArrived(request.requestId, target)
    }

    LaunchedEffect(uiState.highlightedTarget) {
        val highlight = uiState.highlightedTarget ?: return@LaunchedEffect
        delay(SETTINGS_HIGHLIGHT_DURATION_MS)
        stateHolder.onHighlightFinished(highlight.requestId)
    }

    val announcement = uiState.announcement
    if (announcement != null) {
        Box(
            modifier = Modifier
                .size(0.dp)
                .semantics {
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = announcement
                },
        )
        LaunchedEffect(announcement, uiState.highlightedTarget?.requestId) {
            val reqId = uiState.highlightedTarget?.requestId
            delay(500L)
            if (reqId != null) {
                stateHolder.onAnnouncementConsumed(reqId)
            }
        }
    }
}
