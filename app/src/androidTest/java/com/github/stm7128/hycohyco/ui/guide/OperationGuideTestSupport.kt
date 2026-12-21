package com.github.stm7128.hycohyco.ui.guide

import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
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

internal fun readDemoPhaseOrNull(
    composeRule: ComposeContentTestRule,
    id: GuideItemId,
): GuideDemoPhase? {
    val nodes = composeRule.onAllNodes(
        androidx.compose.ui.test.hasTestTag(OperationGuideTags.demoSurface(id)),
    ).fetchSemanticsNodes()
    val node = nodes.firstOrNull() ?: return null
    return node.config.getOrElseNullable(GuideDemoSemantics.Phase) { null }
}

internal fun readDemoProgressOrNull(
    composeRule: ComposeContentTestRule,
    id: GuideItemId,
): Float? {
    val nodes = composeRule.onAllNodes(
        androidx.compose.ui.test.hasTestTag(OperationGuideTags.demoSurface(id)),
    ).fetchSemanticsNodes()
    val node = nodes.firstOrNull() ?: return null
    return node.config.getOrElseNullable(GuideDemoSemantics.Progress) { null }
}

internal fun assertDemoStateLabel(
    composeRule: ComposeContentTestRule,
    id: GuideItemId,
    expectedText: String,
) {
    composeRule.onNodeWithTag(OperationGuideTags.demoStateLabel(id))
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
