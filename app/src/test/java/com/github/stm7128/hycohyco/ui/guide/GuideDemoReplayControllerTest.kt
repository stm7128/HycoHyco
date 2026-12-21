package com.github.stm7128.hycohyco.ui.guide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M73-F2-R01: 手動再実演の可視率判定・保留要求・連打・取消条件の JVM 単体テスト。
 */
class GuideDemoReplayControllerTest {

    @Test
    fun `可視率100パーセントおよび60パーセントちょうどでは即座に再実演を開始する`() {
        val controller = GuideDemoPlaybackController()
        val sessionId = controller.onExpandedItemChanged(GuideItemId.HOME_TABS).expansionSessionId

        // 自動再生済み・停止状態から 100% で即座に再実演
        val first = controller.onDemoVisibilityChanged(GuideItemId.HOME_TABS, sessionId, 1.0f)
        assertTrue(first.isPlaying(GuideItemId.HOME_TABS))
        controller.stop(GuideItemId.HOME_TABS)
        val replayedFull = controller.replay(GuideItemId.HOME_TABS)
        assertTrue(replayedFull.isPlaying(GuideItemId.HOME_TABS))
        assertNull(replayedFull.pendingReplayItemId)

        // 停止後 60% ちょうどでも即座に再実演
        controller.stop(GuideItemId.HOME_TABS)
        controller.onDemoVisibilityChanged(GuideItemId.HOME_TABS, sessionId, 0.60f)
        val replayedExact = controller.replay(GuideItemId.HOME_TABS)
        assertTrue(replayedExact.isPlaying(GuideItemId.HOME_TABS))
        assertNull(replayedExact.pendingReplayItemId)
    }

    @Test
    fun `可視率不足や未確定時の再実演は画面外再生せず保留し可視条件成立後に開始する`() {
        val controller = GuideDemoPlaybackController()
        val sessionId = controller.onExpandedItemChanged(GuideItemId.LONG_PRESS).expansionSessionId

        // 未確定（isMeasured = false）時は保留・STOPPED
        controller.onDemoVisibilityChanged(GuideItemId.LONG_PRESS, sessionId, 0f, isMeasured = false)
        val pendingUnmeasured = controller.replay(GuideItemId.LONG_PRESS)
        assertFalse(pendingUnmeasured.isPlaying(GuideItemId.LONG_PRESS))
        assertEquals(GuideDemoPhase.STOPPED, pendingUnmeasured.phaseFor(GuideItemId.LONG_PRESS))
        assertEquals(GuideItemId.LONG_PRESS, pendingUnmeasured.pendingReplayItemId)

        // 0%・25% 未満・60% 未満のいずれも再生開始しない
        for (fraction in listOf(0f, 0.15f, 0.24f, 0.59f)) {
            val state = controller.onDemoVisibilityChanged(GuideItemId.LONG_PRESS, sessionId, fraction)
            assertFalse("fraction=$fraction では再生しないこと", state.isPlaying(GuideItemId.LONG_PRESS))
            assertEquals(GuideDemoPhase.STOPPED, state.phaseFor(GuideItemId.LONG_PRESS))
        }

        // スクロールで 60% 以上が確定した瞬間に保留が消費され再生開始
        val started = controller.onDemoVisibilityChanged(GuideItemId.LONG_PRESS, sessionId, 0.60f)
        assertTrue(started.isPlaying(GuideItemId.LONG_PRESS))
        assertNull(started.pendingReplayItemId)
    }

    @Test
    fun `保留スクロール完了時に条件未達なら保留を破棄して再操作可能な静止状態へ戻る`() {
        val controller = GuideDemoPlaybackController()
        val sessionId = controller.onExpandedItemChanged(GuideItemId.FULLSCREEN_GESTURE).expansionSessionId
        controller.onDemoVisibilityChanged(GuideItemId.FULLSCREEN_GESTURE, sessionId, 0.10f)

        val pending = controller.replay(GuideItemId.FULLSCREEN_GESTURE)
        assertTrue(pending.hasPendingReplay(GuideItemId.FULLSCREEN_GESTURE))
        val requestId = pending.pendingReplayRequestId

        val settled = controller.onPendingReplayScrollFinished(
            itemId = GuideItemId.FULLSCREEN_GESTURE,
            sessionId = sessionId,
            requestId = requestId,
            visibleFraction = 0.45f,
            isMeasured = true,
        )
        assertFalse(settled.isPlaying(GuideItemId.FULLSCREEN_GESTURE))
        assertEquals(GuideDemoPhase.STOPPED, settled.phaseFor(GuideItemId.FULLSCREEN_GESTURE))
        assertNull(settled.pendingReplayItemId)

        // その後スクロールで再表示されただけでは自動再開しない
        val reappeared = controller.onDemoVisibilityChanged(GuideItemId.FULLSCREEN_GESTURE, sessionId, 1.0f)
        assertFalse(reappeared.isPlaying(GuideItemId.FULLSCREEN_GESTURE))
        assertEquals(GuideDemoPhase.STOPPED, reappeared.phaseFor(GuideItemId.FULLSCREEN_GESTURE))
    }

    @Test
    fun `再実演要求の連打では最新要求IDのみが有効で古い完了通知は無視される`() {
        val controller = GuideDemoPlaybackController()
        val sessionId = controller.onExpandedItemChanged(GuideItemId.PLAYBACK_QUEUE).expansionSessionId
        controller.onDemoVisibilityChanged(GuideItemId.PLAYBACK_QUEUE, sessionId, 0.10f)

        val r1 = controller.replay(GuideItemId.PLAYBACK_QUEUE)
        val r2 = controller.replay(GuideItemId.PLAYBACK_QUEUE)
        assertNotEquals(r1.pendingReplayRequestId, r2.pendingReplayRequestId)

        // 古い requestId の完了通知・キャンセル通知は無視される
        val afterOldFinish = controller.onPendingReplayScrollFinished(
            itemId = GuideItemId.PLAYBACK_QUEUE,
            sessionId = sessionId,
            requestId = r1.pendingReplayRequestId,
            visibleFraction = 1.0f,
            isMeasured = true,
        )
        assertFalse(afterOldFinish.isPlaying(GuideItemId.PLAYBACK_QUEUE))
        assertEquals(r2.pendingReplayRequestId, afterOldFinish.pendingReplayRequestId)

        val afterOldCancel = controller.cancelPendingReplay(
            itemId = GuideItemId.PLAYBACK_QUEUE,
            sessionId = sessionId,
            requestId = r1.pendingReplayRequestId,
        )
        assertTrue(afterOldCancel.hasPendingReplay(GuideItemId.PLAYBACK_QUEUE))

        // 最新 requestId の完了通知でのみ再生開始
        val started = controller.onPendingReplayScrollFinished(
            itemId = GuideItemId.PLAYBACK_QUEUE,
            sessionId = sessionId,
            requestId = r2.pendingReplayRequestId,
            visibleFraction = 0.90f,
            isMeasured = true,
        )
        assertTrue(started.isPlaying(GuideItemId.PLAYBACK_QUEUE))
        assertNull(started.pendingReplayItemId)
    }

    @Test
    fun `項目切替・折りたたみ・閉鎖・バックグラウンド・他シート・動きの軽減・破棄で保留要求を無効化する`() {
        // 項目切替 & 古いセッション無効化
        val c1 = GuideDemoPlaybackController()
        val s1 = c1.onExpandedItemChanged(GuideItemId.HOME_TABS).expansionSessionId
        c1.onDemoVisibilityChanged(GuideItemId.HOME_TABS, s1, 0f)
        val p1 = c1.replay(GuideItemId.HOME_TABS)
        val s2 = c1.onExpandedItemChanged(GuideItemId.SETTINGS_SEARCH).expansionSessionId
        assertNull(c1.state.pendingReplayItemId)
        assertFalse(
            c1.onPendingReplayScrollFinished(GuideItemId.HOME_TABS, s1, p1.pendingReplayRequestId, 1f)
                .isPlaying(GuideItemId.HOME_TABS)
        )
        assertNotEquals(s1, s2)

        // 折りたたみ
        c1.onDemoVisibilityChanged(GuideItemId.SETTINGS_SEARCH, s2, 0f)
        c1.replay(GuideItemId.SETTINGS_SEARCH)
        assertTrue(c1.state.hasPendingReplay(GuideItemId.SETTINGS_SEARCH))
        assertNull(c1.onExpandedItemChanged(null).pendingReplayItemId)

        // 閉鎖開始
        val c2 = GuideDemoPlaybackController()
        val cs = c2.onExpandedItemChanged(GuideItemId.OFFLINE_DOWNLOAD).expansionSessionId
        c2.onDemoVisibilityChanged(GuideItemId.OFFLINE_DOWNLOAD, cs, 0f)
        assertTrue(c2.replay(GuideItemId.OFFLINE_DOWNLOAD).hasPendingReplay(GuideItemId.OFFLINE_DOWNLOAD))
        assertNull(c2.onSheetDismissingChanged(true).pendingReplayItemId)
        c2.onSheetDismissingChanged(false)
        assertFalse(c2.onDemoVisibilityChanged(GuideItemId.OFFLINE_DOWNLOAD, cs, 1f).isPlaying(GuideItemId.OFFLINE_DOWNLOAD))

        // バックグラウンド移行
        c2.onDemoVisibilityChanged(GuideItemId.OFFLINE_DOWNLOAD, cs, 0f)
        assertTrue(c2.replay(GuideItemId.OFFLINE_DOWNLOAD).hasPendingReplay(GuideItemId.OFFLINE_DOWNLOAD))
        assertNull(c2.onLifecycleActiveChanged(false).pendingReplayItemId)
        c2.onLifecycleActiveChanged(true)
        assertFalse(c2.onDemoVisibilityChanged(GuideItemId.OFFLINE_DOWNLOAD, cs, 1f).isPlaying(GuideItemId.OFFLINE_DOWNLOAD))

        // 他オーバーレイ表示
        c2.onDemoVisibilityChanged(GuideItemId.OFFLINE_DOWNLOAD, cs, 0f)
        assertTrue(c2.replay(GuideItemId.OFFLINE_DOWNLOAD).hasPendingReplay(GuideItemId.OFFLINE_DOWNLOAD))
        assertNull(c2.onHasOtherOverlayChanged(true).pendingReplayItemId)
        c2.onHasOtherOverlayChanged(false)
        assertFalse(c2.onDemoVisibilityChanged(GuideItemId.OFFLINE_DOWNLOAD, cs, 1f).isPlaying(GuideItemId.OFFLINE_DOWNLOAD))

        // 動きの軽減変更
        c2.onDemoVisibilityChanged(GuideItemId.OFFLINE_DOWNLOAD, cs, 0f)
        assertTrue(c2.replay(GuideItemId.OFFLINE_DOWNLOAD).hasPendingReplay(GuideItemId.OFFLINE_DOWNLOAD))
        assertNull(c2.onReducedMotionChanged(true).pendingReplayItemId)
        c2.onReducedMotionChanged(false)
        assertFalse(c2.onDemoVisibilityChanged(GuideItemId.OFFLINE_DOWNLOAD, cs, 1f).isPlaying(GuideItemId.OFFLINE_DOWNLOAD))

        // Composition 破棄
        c2.onDemoVisibilityChanged(GuideItemId.OFFLINE_DOWNLOAD, cs, 0f)
        assertTrue(c2.replay(GuideItemId.OFFLINE_DOWNLOAD).hasPendingReplay(GuideItemId.OFFLINE_DOWNLOAD))
        assertNull(c2.onDisposed().pendingReplayItemId)
    }

    @Test
    fun `初回自動再生済みの項目でも明示的な再実演が正常に処理され停止後の再表示では自動再開しない`() {
        val controller = GuideDemoPlaybackController()
        val sessionId = controller.onExpandedItemChanged(GuideItemId.OFFLINE_DOWNLOAD).expansionSessionId
        val autoStarted = controller.onDemoVisibilityChanged(GuideItemId.OFFLINE_DOWNLOAD, sessionId, 0.85f)
        assertTrue(autoStarted.isPlaying(GuideItemId.OFFLINE_DOWNLOAD))
        controller.onAnimationFinished(GuideItemId.OFFLINE_DOWNLOAD, autoStarted.generation)

        // 画面外へ移動 → 再表示だけでは再開しない
        controller.onDemoVisibilityChanged(GuideItemId.OFFLINE_DOWNLOAD, sessionId, 0f)
        assertEquals(GuideDemoPhase.COMPLETED, controller.onDemoVisibilityChanged(GuideItemId.OFFLINE_DOWNLOAD, sessionId, 1f).phaseFor(GuideItemId.OFFLINE_DOWNLOAD))

        // 明示的な再実演で先頭再生
        val replayed = controller.replay(GuideItemId.OFFLINE_DOWNLOAD)
        assertTrue(replayed.isPlaying(GuideItemId.OFFLINE_DOWNLOAD))
        assertNotEquals(autoStarted.generation, replayed.generation)
    }
}
