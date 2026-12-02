package com.github.stm7128.hycohyco.ui.designsystem.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [HycoAnimatedOverlaySlot] の状態保持・閉鎖完了解放・再オープン競合耐性を検証する単体テスト。
 */
class HycoAnimatedOverlaySlotTest {
    @Test
    fun retainsNonNullItemDuringDismissAnimationUntilFinished() {
        var state = OverlaySlotSnapshot<Long>()

        // 1. ターゲット設定時は即時表示＆値保持
        state = reduceOverlaySlotOnTarget(state, 12345L)
        assertTrue(state.visible)
        assertEquals(12345L, state.retainedItem)

        // 2. ターゲットが null になっても onDismissFinished まで直前値を保持して visible = false へ遷移
        state = reduceOverlaySlotOnTarget(state, null)
        assertFalse(state.visible)
        assertEquals(12345L, state.retainedItem)

        // 3. アニメーション完了通知で retainedItem を解放
        state = reduceOverlaySlotOnDismissFinished(state, currentTargetState = null)
        assertFalse(state.visible)
        assertNull(state.retainedItem)
    }

    @Test
    fun ignoresStaleDismissFinishedIfReopenedDuringAnimation() {
        var state = reduceOverlaySlotOnTarget(OverlaySlotSnapshot(), "sm100")
        state = reduceOverlaySlotOnTarget(state, null)
        assertFalse(state.visible)
        assertEquals("sm100", state.retainedItem)

        // アニメーション完了前に別動画で即再オープン
        state = reduceOverlaySlotOnTarget(state, "sm200")
        assertTrue(state.visible)
        assertEquals("sm200", state.retainedItem)

        // 古い閉鎖コールバックが遅延到着しても、最新ターゲットが非 null なら消去しない
        state = reduceOverlaySlotOnDismissFinished(state, currentTargetState = "sm200")
        assertTrue(state.visible)
        assertEquals("sm200", state.retainedItem)
    }
}
