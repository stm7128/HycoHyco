package com.github.stm7128.hycohyco.ui.guide

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertTrue
import org.junit.Assert.fail

/**
 * `mainClock.autoAdvance = false` を `try/finally` で安全に復元してテストを実行する。
 */
internal fun withManualGuideClock(
    composeRule: ComposeContentTestRule,
    block: () -> Unit,
) {
    val previous = composeRule.mainClock.autoAdvance
    composeRule.mainClock.autoAdvance = false
    try {
        block()
    } finally {
        composeRule.mainClock.autoAdvance = previous
    }
}

/**
 * 固定待ちに依存せず、上限時間内で条件成立まで仮想時計を進める。
 */
internal fun advanceGuideClockUntil(
    composeRule: ComposeContentTestRule,
    stepMs: Long = 50L,
    maxTotalMs: Long = 2_500L,
    description: String,
    condition: () -> Boolean,
) {
    var elapsed = 0L
    while (elapsed <= maxTotalMs) {
        if (condition()) return
        composeRule.mainClock.advanceTimeBy(stepMs)
        elapsed += stepMs
    }
    fail("条件が上限時間 (${maxTotalMs}ms) 内に成立しませんでした: $description")
}

/**
 * Compose フレームクロックに接続されたスコープで非ブロックに相対スクロールする。
 * `runBlocking` による UI スレッド停止・デッドロックを避ける。
 */
internal fun scrollGuideListBy(
    composeRule: ComposeContentTestRule,
    scope: CoroutineScope,
    listState: LazyListState,
    deltaPx: Float,
) {
    var finished = false
    composeRule.runOnUiThread {
        scope.launch {
            try {
                listState.scrollBy(deltaPx)
            } finally {
                finished = true
            }
        }
    }
    advanceGuideClockUntil(composeRule, stepMs = 16L, description = "scrollBy($deltaPx) 完了") { finished }
    composeRule.mainClock.advanceTimeBy(64L)
}

/**
 * Compose フレームクロックに接続されたスコープで非ブロックに指定項目へスクロールする。
 */
internal fun scrollGuideListToItem(
    composeRule: ComposeContentTestRule,
    scope: CoroutineScope,
    listState: LazyListState,
    index: Int,
) {
    var finished = false
    composeRule.runOnUiThread {
        scope.launch {
            try {
                listState.scrollToItem(index)
            } finally {
                finished = true
            }
        }
    }
    advanceGuideClockUntil(composeRule, stepMs = 16L, description = "scrollToItem($index) 完了") { finished }
    composeRule.mainClock.advanceTimeBy(64L)
}

internal fun fetchNodeBoundsOrNull(
    composeRule: ComposeContentTestRule,
    tag: String,
): Rect? = composeRule.onAllNodes(hasTestTag(tag), useUnmergedTree = true)
    .fetchSemanticsNodes()
    .firstOrNull()
    ?.boundsInRoot

internal fun measureListViewportBounds(composeRule: ComposeContentTestRule): Rect =
    fetchNodeBoundsOrNull(composeRule, OperationGuideTags.LIST)
        ?: error("操作ガイド一覧ノード (${OperationGuideTags.LIST}) の座標が取得できません")

internal fun measureDemoFrameBoundsOrNull(
    composeRule: ComposeContentTestRule,
    id: GuideItemId,
): Rect? {
    val node = composeRule.onAllNodes(hasTestTag(OperationGuideTags.demoFrame(id)), useUnmergedTree = true)
        .fetchSemanticsNodes().firstOrNull() ?: return null
    val position = node.positionInRoot
    return Rect(position.x, position.y, position.x + node.size.width, position.y + node.size.height)
}

internal fun measureDemoVisibleFraction(
    composeRule: ComposeContentTestRule,
    id: GuideItemId,
): Float {
    val viewport = fetchNodeBoundsOrNull(composeRule, OperationGuideTags.LIST) ?: return 0f
    val demo = measureDemoFrameBoundsOrNull(composeRule, id) ?: return 0f
    return computeDemoVisibleFraction(
        demoTopPx = demo.top,
        demoBottomPx = demo.bottom,
        viewportTopPx = viewport.top,
        viewportBottomPx = viewport.bottom,
    )
}

internal fun assertItemBodyInComposition(
    composeRule: ComposeContentTestRule,
    id: GuideItemId,
) {
    val exists = composeRule.onAllNodes(hasTestTag(OperationGuideTags.itemBody(id)), useUnmergedTree = true)
        .fetchSemanticsNodes()
        .isNotEmpty()
    assertTrue("項目本体 (${id.storageKey}) が Composition に残っていること", exists)
}

internal fun readDemoPhaseOrNull(
    composeRule: ComposeContentTestRule,
    id: GuideItemId,
): GuideDemoPhase? {
    val nodes = composeRule.onAllNodes(
        hasTestTag(OperationGuideTags.demoSurface(id)),
        useUnmergedTree = true,
    ).fetchSemanticsNodes()
    val node = nodes.firstOrNull() ?: return null
    return node.config.getOrElseNullable(GuideDemoSemantics.Phase) { null }
}

internal fun readDemoProgressOrNull(
    composeRule: ComposeContentTestRule,
    id: GuideItemId,
): Float? {
    val nodes = composeRule.onAllNodes(
        hasTestTag(OperationGuideTags.demoSurface(id)),
        useUnmergedTree = true,
    ).fetchSemanticsNodes()
    val node = nodes.firstOrNull() ?: return null
    return node.config.getOrElseNullable(GuideDemoSemantics.Progress) { null }
}

internal fun assertDemoStateLabel(
    composeRule: ComposeContentTestRule,
    id: GuideItemId,
    expectedText: String,
) {
    composeRule.onNodeWithTag(OperationGuideTags.demoStateLabel(id), useUnmergedTree = true)
        .assertTextEquals(expectedText)
}

internal fun assertDemoControlButtonText(
    composeRule: ComposeContentTestRule,
    id: GuideItemId,
    expectedText: String,
) {
    composeRule.onNodeWithTag(OperationGuideTags.demoControlButton(id))
        .assertTextEquals(expectedText)
}
