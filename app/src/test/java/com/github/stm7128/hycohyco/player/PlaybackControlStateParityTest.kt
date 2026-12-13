package com.github.stm7128.hycohyco.player

import androidx.media3.common.Player
import com.github.stm7128.hycohyco.player.model.PlaybackSnapshot
import com.github.stm7128.hycohyco.player.model.PlaybackState
import com.github.stm7128.hycohyco.player.model.isActiveOrBuffering
import com.github.stm7128.hycohyco.player.model.isPlaying
import com.github.stm7128.hycohyco.ui.player.danmakuPositionMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackControlStateParityTest {

    @Test
    fun `バッファリング中のplayWhenReady変化がUI状態・スナップショット・トグル判定で一致する`() {
        val bufferingPlayingIntent = PlaybackState.Buffering(
            currentPositionMs = 12_000L,
            durationMs = 60_000L,
            playWhenReady = true,
        )
        val bufferingPausedIntent = bufferingPlayingIntent.copy(playWhenReady = false)

        // 操作アイコン基準は一致し、実再生および弾幕時計は false のまま維持される
        assertTrue(bufferingPlayingIntent.isActiveOrBuffering)
        assertFalse(bufferingPlayingIntent.isPlaying)
        assertEquals(12_000L, danmakuPositionMs(bufferingPlayingIntent, animatedPositionMs = 15_000L))

        assertFalse(bufferingPausedIntent.isActiveOrBuffering)
        assertFalse(bufferingPausedIntent.isPlaying)

        val snapActive = PlaybackSnapshot.create(
            isPlaying = false,
            playWhenReady = true,
            mediaItemCount = 1,
            playbackState = Player.STATE_BUFFERING,
            title = "タイトル",
            artist = "投稿者",
            mediaId = "sm1",
        )
        val snapPaused = snapActive.copy(playWhenReady = false)
        assertTrue(snapActive.isActiveOrBuffering)
        assertFalse(snapPaused.isActiveOrBuffering)

        // バッファ中の操作ボタンは pause <-> play を正しく切り替える（停止後に勝手に再生へ戻らない）
        assertEquals(
            PlaybackToggleAction.PAUSE,
            resolvePlaybackToggleAction(1, false, true, Player.STATE_BUFFERING, 12_000L, 60_000L),
        )
        assertEquals(
            PlaybackToggleAction.PLAY,
            resolvePlaybackToggleAction(1, false, false, Player.STATE_BUFFERING, 12_000L, 60_000L),
        )
    }

    @Test
    fun `playWhenReady変更イベントがSnapshot更新対象イベントに含まれる`() {
        assertTrue(PlaybackSnapshotStore.isSnapshotAffectingEventId(Player.EVENT_PLAY_WHEN_READY_CHANGED))
        assertTrue(PlaybackSnapshotStore.isSnapshotAffectingEventId(Player.EVENT_IS_PLAYING_CHANGED))
    }
}
