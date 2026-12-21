package com.github.stm7128.hycohyco.ui.guide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GuideDemoPlaybackControllerTest {

    @Test
    fun `展開かつ開始閾値以上のときのみ1回自動再生し画面外停止後の再表示では再開しない`() {
        val controller = GuideDemoPlaybackController()

        // 未可視（0f）・開始閾値未満（0.59f）では自動再生しない
        val expanded = controller.onExpandedItemChanged(GuideItemId.HOME_TABS)
        val sessionId = expanded.expansionSessionId
        assertEquals(GuideDemoPhase.IDLE, expanded.phaseFor(GuideItemId.HOME_TABS))
        assertFalse(expanded.isPlaying(GuideItemId.HOME_TABS))

        val partial = controller.onDemoVisibilityChanged(GuideItemId.HOME_TABS, sessionId, 0.59f)
        assertEquals(GuideDemoPhase.IDLE, partial.phaseFor(GuideItemId.HOME_TABS))
        assertFalse(partial.isPlaying(GuideItemId.HOME_TABS))

        // 可視率 60% 以上で 1 回自動再生開始
        val started = controller.onDemoVisibilityChanged(GuideItemId.HOME_TABS, sessionId, 0.60f)
        assertTrue(started.isPlaying(GuideItemId.HOME_TABS))
        val firstGen = started.generation

        // 停止閾値以上（0.25f）のヒステリシス帯では停止しない
        val hysteresis = controller.onDemoVisibilityChanged(GuideItemId.HOME_TABS, sessionId, 0.25f)
        assertTrue(hysteresis.isPlaying(GuideItemId.HOME_TABS))

        // 停止閾値未満（0.24f）で即時停止
        val stopped = controller.onDemoVisibilityChanged(GuideItemId.HOME_TABS, sessionId, 0.24f)
        assertFalse(stopped.isPlaying(GuideItemId.HOME_TABS))
        assertEquals(GuideDemoPhase.STOPPED, stopped.phaseFor(GuideItemId.HOME_TABS))
        assertNotEquals(firstGen, stopped.generation)

        // 再度画面内に戻っても自動再生しない
        val reappeared = controller.onDemoVisibilityChanged(GuideItemId.HOME_TABS, sessionId, 1.0f)
        assertFalse(reappeared.isPlaying(GuideItemId.HOME_TABS))
        assertEquals(GuideDemoPhase.STOPPED, reappeared.phaseFor(GuideItemId.HOME_TABS))

        // 古い世代の完了通知は無視される
        val stale = controller.onAnimationFinished(GuideItemId.HOME_TABS, firstGen)
        assertEquals(GuideDemoPhase.STOPPED, stale.phaseFor(GuideItemId.HOME_TABS))

        // 明示的な「もう一度見る」でのみ先頭再生
        val replayed = controller.replay(GuideItemId.HOME_TABS)
        assertTrue(replayed.isPlaying(GuideItemId.HOME_TABS))
        val completed = controller.onAnimationFinished(GuideItemId.HOME_TABS, replayed.generation)
        assertEquals(GuideDemoPhase.COMPLETED, completed.phaseFor(GuideItemId.HOME_TABS))
    }

    @Test
    fun `他項目切替とバックグラウンド移行と閉鎖開始と他シート表示で停止し復帰で自動再開しない`() {
        val controller = GuideDemoPlaybackController()
        val s1Session = controller.onExpandedItemChanged(GuideItemId.LONG_PRESS).expansionSessionId
        val s1 = controller.onDemoVisibilityChanged(GuideItemId.LONG_PRESS, s1Session, 1.0f)
        assertTrue(s1.isPlaying(GuideItemId.LONG_PRESS))

        // 他項目へ切替 -> 古いセッションの座標通知は無効、同時再生は 1 項目だけ
        val s2Session = controller.onExpandedItemChanged(GuideItemId.PLAYBACK_QUEUE).expansionSessionId
        assertNotEquals(s1Session, s2Session)
        val staleCoords = controller.onDemoVisibilityChanged(GuideItemId.LONG_PRESS, s1Session, 1.0f)
        assertFalse(staleCoords.isPlaying(GuideItemId.LONG_PRESS))
        assertFalse(staleCoords.isPlaying(GuideItemId.PLAYBACK_QUEUE))

        val s2 = controller.onDemoVisibilityChanged(GuideItemId.PLAYBACK_QUEUE, s2Session, 0.8f)
        assertTrue(s2.isPlaying(GuideItemId.PLAYBACK_QUEUE))

        // 他シート表示で停止し、閉じても自動再開しない
        val overlaid = controller.onHasOtherOverlayChanged(true)
        assertFalse(overlaid.isPlaying(GuideItemId.PLAYBACK_QUEUE))
        assertFalse(controller.replay(GuideItemId.PLAYBACK_QUEUE).isPlaying(GuideItemId.PLAYBACK_QUEUE))
        assertFalse(controller.onHasOtherOverlayChanged(false).isPlaying(GuideItemId.PLAYBACK_QUEUE))

        // 再実演後にバックグラウンド移行で停止し、復帰しても自動再開しない
        assertTrue(controller.replay(GuideItemId.PLAYBACK_QUEUE).isPlaying(GuideItemId.PLAYBACK_QUEUE))
        assertFalse(controller.onLifecycleActiveChanged(false).isPlaying(GuideItemId.PLAYBACK_QUEUE))
        assertFalse(controller.onLifecycleActiveChanged(true).isPlaying(GuideItemId.PLAYBACK_QUEUE))

        // 再実演後にシート閉鎖開始で停止し、閉鎖中の遅延座標・replay を拒否
        assertTrue(controller.replay(GuideItemId.PLAYBACK_QUEUE).isPlaying(GuideItemId.PLAYBACK_QUEUE))
        assertFalse(controller.onSheetDismissingChanged(true).isPlaying(GuideItemId.PLAYBACK_QUEUE))
        assertFalse(controller.onDemoVisibilityChanged(GuideItemId.PLAYBACK_QUEUE, s2Session, 1.0f).isPlaying(GuideItemId.PLAYBACK_QUEUE))
        assertFalse(controller.replay(GuideItemId.PLAYBACK_QUEUE).isPlaying(GuideItemId.PLAYBACK_QUEUE))
    }

    @Test
    fun `動きの軽減時は再生せず倍率ゼロ判定が境界値を正しく扱う`() {
        assertTrue(isReducedMotionScale(0f))
        assertTrue(isReducedMotionScale(-1f))
        assertFalse(isReducedMotionScale(0.5f))
        assertFalse(isReducedMotionScale(1f))
        assertFalse(isReducedMotionScale(Float.NaN))

        val controller = GuideDemoPlaybackController(initialReducedMotion = false)
        val sessionId = controller.onExpandedItemChanged(GuideItemId.SETTINGS_SEARCH).expansionSessionId
        assertTrue(controller.onDemoVisibilityChanged(GuideItemId.SETTINGS_SEARCH, sessionId, 1.0f).isPlaying(GuideItemId.SETTINGS_SEARCH))

        // 動作中に倍率ゼロへ変更されると即時停止し、replay も抑止
        assertFalse(controller.onReducedMotionChanged(true).isPlaying(GuideItemId.SETTINGS_SEARCH))
        assertFalse(controller.replay(GuideItemId.SETTINGS_SEARCH).isPlaying(GuideItemId.SETTINGS_SEARCH))

        // 解除しても勝手には再開しない
        assertFalse(controller.onReducedMotionChanged(false).isPlaying(GuideItemId.SETTINGS_SEARCH))
    }

    @Test
    fun `初回再生前の画面外移動はIDLEのまま保持され初回可視化時に再生し再展開で再び再生する`() {
        val controller = GuideDemoPlaybackController()
        val firstSession = controller.onExpandedItemChanged(GuideItemId.OFFLINE_DOWNLOAD).expansionSessionId

        // 展開直後・まだ画面外（IDLE）
        assertEquals(GuideDemoPhase.IDLE, controller.onDemoVisibilityChanged(GuideItemId.OFFLINE_DOWNLOAD, firstSession, 0f).phaseFor(GuideItemId.OFFLINE_DOWNLOAD))
        // 画面内へ移動したタイミングで初回再生
        val firstPlay = controller.onDemoVisibilityChanged(GuideItemId.OFFLINE_DOWNLOAD, firstSession, 0.75f)
        assertTrue(firstPlay.isPlaying(GuideItemId.OFFLINE_DOWNLOAD))
        controller.onAnimationFinished(GuideItemId.OFFLINE_DOWNLOAD, firstPlay.generation)
        assertEquals(GuideDemoPhase.COMPLETED, controller.state.phaseFor(GuideItemId.OFFLINE_DOWNLOAD))

        // 閉じて再展開すると再度 1 回自動再生
        controller.onExpandedItemChanged(null)
        val secondSession = controller.onExpandedItemChanged(GuideItemId.OFFLINE_DOWNLOAD).expansionSessionId
        val secondPlay = controller.onDemoVisibilityChanged(GuideItemId.OFFLINE_DOWNLOAD, secondSession, 0.75f)
        assertTrue(secondPlay.isPlaying(GuideItemId.OFFLINE_DOWNLOAD))
        assertNotEquals(firstPlay.generation, secondPlay.generation)
    }
}
