package com.github.stm7128.hycohyco.ui.player

import com.github.stm7128.hycohyco.player.NicoPlaybackTransitionGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M68-2c の `NicoPlaybackTransitionGuard`・`PlaybackRequestCoordinator`・`TestPlaybackEngine` 状態機械検証（P07〜P13, P17, P18）。
 */
class PlayerTransitionStateMachineTest {

    @Test
    fun `P07_P08_Transitioning中は再生意図のみ更新し準備完了で無条件に消費解除する`() {
        val guard = NicoPlaybackTransitionGuard()
        guard.beginTransition(token = 1L, targetVideoId = "smB", targetTitle = "動画B", desiredPlayWhenReady = true)
        assertTrue(guard.isTransitioning)

        // 切替中に pause すると再生意図が false になる
        assertTrue(guard.updateDesiredPlayWhenReady(false))
        assertEquals(false, guard.current?.desiredPlayWhenReady)
        val snap = guard.toSnapshot()
        assertEquals("smB", snap?.videoId)
        assertEquals(false, snap?.isPlaying)
        assertEquals(false, snap?.playWhenReady)

        // 古いトークンの prepare は拒否
        assertFalse(guard.resolveForPrepare(token = 0L))
        // 一致トークンの completeTransition で無条件解除され false が返る
        assertFalse(guard.completeTransition(token = 1L))
        assertFalse(guard.isTransitioning)
    }

    @Test
    fun `P09_P10_古いabortTransitionは新世代を破壊せず一致時のみ解除する`() {
        val guard = NicoPlaybackTransitionGuard()
        guard.beginTransition(token = 2L, targetVideoId = "smB", desiredPlayWhenReady = true)
        guard.beginTransition(token = 3L, targetVideoId = "smC", desiredPlayWhenReady = true)

        assertFalse(guard.abortTransition(token = 2L))
        assertTrue(guard.isTransitioning)
        assertEquals("smC", guard.current?.targetVideoId)

        assertTrue(guard.abortTransition(token = 3L))
        assertFalse(guard.isTransitioning)
    }

    @Test
    fun `P11_P12_P13_preparedVideoIdはprepare成功後のみ設定され切替や終了で即クリアされる`() {
        val coordinator = PlaybackRequestCoordinator()
        val ticketA = coordinator.beginPlayback(PlaybackStartRequest(videoId = "smA"))
        assertNull(coordinator.preparedVideoId)
        assertFalse(coordinator.hasPreparedCurrentVideo)

        coordinator.markInitialVideoPrepared(ticketA)
        assertEquals("smA", coordinator.preparedVideoId)
        assertTrue(coordinator.hasPreparedCurrentVideo)

        // 新動画 B 開始で即座に null 化
        val ticketB = coordinator.beginPlayback(PlaybackStartRequest(videoId = "smB"))
        assertNull(coordinator.preparedVideoId)
        assertFalse(coordinator.hasPreparedCurrentVideo)

        // 旧チケット A での mark は無視
        coordinator.markInitialVideoPrepared(ticketA)
        assertNull(coordinator.preparedVideoId)

        // 画質変更チケットでも設定可能
        val qualityTicket = coordinator.beginQualityChange("smB", "720p")!!
        coordinator.markPreparedByQualityChange(qualityTicket)
        assertEquals("smB", coordinator.preparedVideoId)

        coordinator.closePlayback()
        assertNull(coordinator.preparedVideoId)
    }

    @Test
    fun `P17_P18_タイトル未取得時は読み込み中を返しPip制御状態はdesiredPlayWhenReadyに従う`() {
        val guard = NicoPlaybackTransitionGuard()
        guard.beginTransition(token = 10L, targetVideoId = "smX", targetTitle = "", desiredPlayWhenReady = false)
        assertEquals(NicoPlaybackTransitionGuard.LOADING_TITLE, guard.toSnapshot()?.title)

        val engine = TestPlaybackEngine()
        engine.beginTransition(transitionToken = 10L, targetVideoId = "smX", desiredPlayWhenReady = false)
        assertEquals(false to false, engine.resolvePipControlState())
        engine.play()
        assertEquals(false to true, engine.resolvePipControlState())

        // 切替中の seek は抑止され、公開位置は 0L になる
        engine.livePositionMs = 5_000L
        engine.seekTo(20_000L)
        assertEquals(0L, engine.currentPositionMs)
        assertEquals(5_000L, engine.livePositionMs)
    }
}
