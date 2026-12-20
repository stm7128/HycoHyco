package com.github.stm7128.hycohyco.ui.guide

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GuideDemoPlaybackControllerTest {

    @Test
    fun `展開かつ可視のときのみ1回自動再生し画面外停止後の再表示では再開しない`() {
        val controller = GuideDemoPlaybackController()

        // 未可視では自動再生しない
        controller.onExpandedItemChanged(GuideItemId.HOME_TABS)
        assertFalse(controller.state.isPlaying(GuideItemId.HOME_TABS))

        // 可視化で1回自動再生開始
        val started = controller.onVisibleDemoIdsChanged(setOf(GuideItemId.HOME_TABS))
        assertTrue(started.isPlaying(GuideItemId.HOME_TABS))
        val firstGen = started.generation

        // 画面外へ出ると停止
        val stopped = controller.onVisibleDemoIdsChanged(emptySet())
        assertFalse(stopped.isPlaying(GuideItemId.HOME_TABS))
        assertEquals(GuideDemoPhase.STOPPED, stopped.phaseFor(GuideItemId.HOME_TABS))
        assertNotEquals(firstGen, stopped.generation)

        // 再度画面内に戻っても自動再生しない
        val reappeared = controller.onVisibleDemoIdsChanged(setOf(GuideItemId.HOME_TABS))
        assertFalse(reappeared.isPlaying(GuideItemId.HOME_TABS))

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
    fun `他項目切替とバックグラウンド移行と閉鎖開始で即時停止し復帰で自動再開しない`() {
        val controller = GuideDemoPlaybackController()
        controller.onVisibleDemoIdsChanged(setOf(GuideItemId.LONG_PRESS, GuideItemId.PLAYBACK_QUEUE))

        val s1 = controller.onExpandedItemChanged(GuideItemId.LONG_PRESS)
        assertTrue(s1.isPlaying(GuideItemId.LONG_PRESS))

        // 他項目へ切替 -> 同時再生は1項目だけ
        val s2 = controller.onExpandedItemChanged(GuideItemId.PLAYBACK_QUEUE)
        assertFalse(s2.isPlaying(GuideItemId.LONG_PRESS))
        assertTrue(s2.isPlaying(GuideItemId.PLAYBACK_QUEUE))

        // バックグラウンド移行で停止し、復帰しても自動再開しない
        val bg = controller.onLifecycleActiveChanged(false)
        assertFalse(bg.isPlaying(GuideItemId.PLAYBACK_QUEUE))
        val fg = controller.onLifecycleActiveChanged(true)
        assertFalse(fg.isPlaying(GuideItemId.PLAYBACK_QUEUE))

        // 再実演後にシート閉鎖開始で停止
        val replay = controller.replay(GuideItemId.PLAYBACK_QUEUE)
        assertTrue(replay.isPlaying(GuideItemId.PLAYBACK_QUEUE))
        val dismissing = controller.onSheetDismissingChanged(true)
        assertFalse(dismissing.isPlaying(GuideItemId.PLAYBACK_QUEUE))
        // 閉鎖中は replay も拒否する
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
        controller.onVisibleDemoIdsChanged(setOf(GuideItemId.SETTINGS_SEARCH))
        val playing = controller.onExpandedItemChanged(GuideItemId.SETTINGS_SEARCH)
        assertTrue(playing.isPlaying(GuideItemId.SETTINGS_SEARCH))

        // 動作中に倍率ゼロへ変更されると即時停止し、replay も抑止
        val reduced = controller.onReducedMotionChanged(true)
        assertFalse(reduced.isPlaying(GuideItemId.SETTINGS_SEARCH))
        assertFalse(controller.replay(GuideItemId.SETTINGS_SEARCH).isPlaying(GuideItemId.SETTINGS_SEARCH))

        // 解除しても勝手には再開しない
        val restored = controller.onReducedMotionChanged(false)
        assertFalse(restored.isPlaying(GuideItemId.SETTINGS_SEARCH))
    }

    @Test
    fun `明示的な再展開でのみ再び1回自動再生する`() {
        val controller = GuideDemoPlaybackController()
        controller.onVisibleDemoIdsChanged(setOf(GuideItemId.OFFLINE_DOWNLOAD))

        val first = controller.onExpandedItemChanged(GuideItemId.OFFLINE_DOWNLOAD)
        assertTrue(first.isPlaying(GuideItemId.OFFLINE_DOWNLOAD))
        controller.onAnimationFinished(GuideItemId.OFFLINE_DOWNLOAD, first.generation)
        assertFalse(controller.state.isPlaying(GuideItemId.OFFLINE_DOWNLOAD))

        // 閉じて再展開すると再度1回自動再生
        controller.onExpandedItemChanged(null)
        val second = controller.onExpandedItemChanged(GuideItemId.OFFLINE_DOWNLOAD)
        assertTrue(second.isPlaying(GuideItemId.OFFLINE_DOWNLOAD))
        assertNotEquals(first.generation, second.generation)
    }
}
