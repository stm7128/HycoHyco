package com.github.stm7128.hycohyco.ui.guide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GuideDemoTimelineTest {

    @Test
    fun `全6デモの再生時間は3から5秒で静止進捗は0から1の範囲内`() {
        GuideItemId.entries.forEach { id ->
            val duration = GuideDemoConfig.durationMs(id)
            assertTrue("$id duration=$duration", duration in 3000..5000)
            val resting = GuideDemoConfig.restingProgress(id)
            assertTrue("$id resting=$resting", resting in 0f..1f)
        }
    }

    @Test
    fun `デモ1_ホームタブ編集は開始から先頭移動と保存完了へ連続遷移する`() {
        val start = computeHomeTabDemoFrame(-0.5f)
        assertEquals(0f, start.rowOffsets[0], 0.001f)
        assertEquals(1f, start.rowOffsets[1], 0.001f)
        assertFalse(start.isSaved)

        val mid = computeHomeTabDemoFrame(0.50f)
        assertTrue(mid.rankingLift > 0.9f)
        assertTrue(mid.rowOffsets[1] < 0.6f)
        assertTrue(mid.rowOffsets[0] > 0.4f)

        val end = computeHomeTabDemoFrame(1.5f)
        assertEquals(1f, end.rowOffsets[0], 0.001f)
        assertEquals(0f, end.rowOffsets[1], 0.001f)
        assertEquals(0f, end.rankingLift, 0.001f)
        assertTrue(end.isSaved)
    }

    @Test
    fun `デモ2_長押しは1_25倍から2倍になり離すと1_25倍へ戻る`() {
        val start = computeLongPressDemoFrame(0f)
        assertEquals("1.25×", start.displayedSpeed)
        assertFalse(start.isSpeed2x)

        val hold = computeLongPressDemoFrame(0.50f)
        assertTrue(hold.isHolding)
        assertTrue(hold.isSpeed2x)
        assertEquals("2×", hold.displayedSpeed)

        val released = computeLongPressDemoFrame(0.90f)
        assertFalse(released.isHolding)
        assertFalse(released.isSpeed2x)
        assertEquals("1.25×", released.displayedSpeed)
    }

    @Test
    fun `デモ3_全画面切替は上スワイプで拡大し下スワイプで通常へ戻る`() {
        val normal = computeFullscreenDemoFrame(0f)
        assertEquals(0f, normal.expansionFraction, 0.001f)

        val swipingUp = computeFullscreenDemoFrame(0.28f)
        assertEquals(-1, swipingUp.swipeDirection)
        assertTrue(swipingUp.expansionFraction in 0.1f..0.95f)

        val full = computeFullscreenDemoFrame(0.52f)
        assertEquals(1f, full.expansionFraction, 0.001f)

        val swipingDown = computeFullscreenDemoFrame(0.75f)
        assertEquals(1, swipingDown.swipeDirection)
        assertTrue(swipingDown.expansionFraction in 0.05f..0.95f)

        val end = computeFullscreenDemoFrame(1f)
        assertEquals(0f, end.expansionFraction, 0.001f)
    }

    @Test
    fun `デモ4_再生キューはCがBの前へ移動しA_C_Bになる`() {
        val start = computeQueueDemoFrame(0f)
        assertEquals(1f, start.rowBSlot, 0.001f)
        assertEquals(2f, start.rowCSlot, 0.001f)
        assertFalse(start.isReordered)

        val tap = computeQueueDemoFrame(0.36f)
        assertTrue(tap.isPressing)
        assertTrue(tap.highlightNextButton > 0.9f)

        val end = computeQueueDemoFrame(1f)
        assertEquals(2f, end.rowBSlot, 0.001f)
        assertEquals(1f, end.rowCSlot, 0.001f)
        assertTrue(end.isReordered)
    }

    @Test
    fun `デモ5_オフライン保存は歯車から保存中を経て完了と確認先案内へ進む`() {
        val start = computeOfflineDemoFrame(0f)
        assertFalse(start.menuVisible)
        assertFalse(start.progressVisible)
        assertFalse(start.isCompleted)

        val menu = computeOfflineDemoFrame(0.32f)
        assertTrue(menu.menuVisible)

        val saving = computeOfflineDemoFrame(0.60f)
        assertTrue(saving.progressVisible)
        assertFalse(saving.isCompleted)
        assertTrue(saving.downloadFraction in 0.1f..0.95f)

        val done = computeOfflineDemoFrame(0.95f)
        assertTrue(done.isCompleted)
        assertTrue(done.destinationHighlight > 0.9f)
    }

    @Test
    fun `デモ6_設定検索は表示文字列でギガを入力し強調表示と値不変バッジへ進む`() {
        val start = computeSettingsSearchDemoFrame(0f)
        assertEquals("", start.queryText)
        assertFalse(start.showSearchSheet)

        val typing = computeSettingsSearchDemoFrame(0.30f)
        assertEquals("ギ", typing.queryText)
        assertTrue(typing.showSearchSheet)

        val result = computeSettingsSearchDemoFrame(0.48f)
        assertEquals("ギガ", result.queryText)
        assertTrue(result.resultVisible)

        val highlighted = computeSettingsSearchDemoFrame(0.92f)
        assertFalse(highlighted.showSearchSheet)
        assertTrue(highlighted.targetHighlight > 0.8f)
        assertTrue(highlighted.unchangedBadgeVisible)
    }
}
