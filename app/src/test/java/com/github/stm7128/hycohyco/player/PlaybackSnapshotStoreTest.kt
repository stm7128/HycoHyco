package com.github.stm7128.hycohyco.player

import androidx.media3.common.Player
import com.github.stm7128.hycohyco.player.model.PlaybackSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackSnapshotStoreTest {

    @Test
    fun createHandlesIdleBufferingReadyEndedAndClearedMedia() {
        val buffering = PlaybackSnapshot.create(
            isPlaying = false,
            playWhenReady = true,
            mediaItemCount = 1,
            playbackState = Player.STATE_BUFFERING,
            title = "  テスト動画  ",
            artist = " 投稿者 ",
            mediaId = "sm9",
        )
        assertTrue(buffering.hasMedia)
        assertTrue(buffering.isActiveOrBuffering)
        assertEquals("テスト動画", buffering.title)
        assertEquals("投稿者", buffering.artist)
        assertEquals("sm9", buffering.videoId)

        val ready = buffering.copy(isPlaying = true, playbackState = Player.STATE_READY)
        assertTrue(ready.isActiveOrBuffering)

        val ended = PlaybackSnapshot.create(
            isPlaying = false,
            playWhenReady = true,
            mediaItemCount = 1,
            playbackState = Player.STATE_ENDED,
            title = "テスト動画",
            artist = "投稿者",
            mediaId = "sm9",
        )
        assertTrue(ended.hasMedia)
        assertFalse(ended.isActiveOrBuffering)

        val stopped = PlaybackSnapshot.create(
            isPlaying = true,
            playWhenReady = true,
            mediaItemCount = 0,
            playbackState = Player.STATE_IDLE,
            title = "残留タイトル",
            artist = "残留投稿者",
            mediaId = "sm9",
        )
        assertFalse(stopped.hasMedia)
        assertFalse(stopped.isPlaying)
        assertEquals("", stopped.title)
        assertEquals("", stopped.videoId)
    }

    @Test
    fun storeUpdatesMetadataOnlyChangeAndFiltersEvents() {
        val store = PlaybackSnapshotStore()
        assertEquals(PlaybackSnapshot.Empty, store.snapshot.value)

        val initial = PlaybackSnapshot.create(
            isPlaying = true,
            playWhenReady = true,
            mediaItemCount = 1,
            playbackState = Player.STATE_READY,
            title = "",
            artist = "",
            mediaId = "sm10",
        )
        store.update(initial)
        assertEquals("", store.snapshot.value.title)

        val metadataUpdated = initial.copy(title = "更新されたタイトル", artist = "投稿者A")
        store.update(metadataUpdated)
        assertEquals("更新されたタイトル", store.snapshot.value.title)
        assertEquals("投稿者A", store.snapshot.value.artist)

        store.reset()
        assertEquals(PlaybackSnapshot.Empty, store.snapshot.value)

        assertTrue(PlaybackSnapshotStore.isSnapshotAffectingEventId(Player.EVENT_IS_PLAYING_CHANGED))
        assertTrue(PlaybackSnapshotStore.isSnapshotAffectingEventId(Player.EVENT_MEDIA_METADATA_CHANGED))
        assertTrue(PlaybackSnapshotStore.isSnapshotAffectingEventId(Player.EVENT_PLAYER_ERROR))
        assertFalse(PlaybackSnapshotStore.isSnapshotAffectingEventId(Player.EVENT_POSITION_DISCONTINUITY))
        assertFalse(PlaybackSnapshotStore.isSnapshotAffectingEventId(Player.EVENT_SURFACE_SIZE_CHANGED))
    }

    @Test
    fun resolvePlaybackToggleActionCoversBufferingEndedIdleAndNoMedia() {
        assertEquals(
            PlaybackToggleAction.NONE_NO_MEDIA,
            resolvePlaybackToggleAction(0, false, false, Player.STATE_IDLE, 0L, 0L),
        )
        assertEquals(
            PlaybackToggleAction.PAUSE,
            resolvePlaybackToggleAction(1, false, true, Player.STATE_BUFFERING, 0L, 10_000L),
        )
        assertEquals(
            PlaybackToggleAction.SEEK_TO_START_AND_PLAY,
            resolvePlaybackToggleAction(1, false, false, Player.STATE_ENDED, 10_000L, 10_000L),
        )
        assertEquals(
            PlaybackToggleAction.PREPARE_AND_PLAY,
            resolvePlaybackToggleAction(1, false, false, Player.STATE_IDLE, 0L, 10_000L),
        )
        assertEquals(
            PlaybackToggleAction.PLAY,
            resolvePlaybackToggleAction(1, false, false, Player.STATE_READY, 2_000L, 10_000L),
        )
    }

    @Test
    fun resolveSeekTargetAndLocalMediaIdNormalization() {
        assertNull(resolveSeekTargetMs(0, 5_000L, 20_000L, 10_000L))
        assertEquals(0L, resolveSeekTargetMs(1, 3_000L, 20_000L, -10_000L))
        assertEquals(20_000L, resolveSeekTargetMs(1, 15_000L, 20_000L, 10_000L))

        assertEquals("sm42", LocalMediaSourceFactory.normalizeMediaId(" sm42 "))
        assertNull(LocalMediaSourceFactory.normalizeMediaId("   "))
    }

    @Test
    fun resolveWidgetCommandOutcomeReflectsNoMediaServiceFailureAndExecutedStates() {
        val noMedia = resolveWidgetCommandOutcome(mediaItemCount = 0, serviceStarted = true, executed = false)
        assertFalse(noMedia.executed)
        assertTrue(noMedia.shouldOpenApp)
        assertTrue(noMedia.shouldResetWidget)

        val serviceBlocked = resolveWidgetCommandOutcome(mediaItemCount = 1, serviceStarted = false, executed = false)
        assertFalse(serviceBlocked.executed)
        assertTrue(serviceBlocked.shouldOpenApp)
        assertFalse(serviceBlocked.shouldResetWidget)

        val succeeded = resolveWidgetCommandOutcome(mediaItemCount = 1, serviceStarted = true, executed = true)
        assertTrue(succeeded.executed)
        assertFalse(succeeded.shouldOpenApp)
        assertFalse(succeeded.shouldResetWidget)

        val skipped = resolveWidgetCommandOutcome(mediaItemCount = 1, serviceStarted = true, executed = false)
        assertFalse(skipped.executed)
        assertTrue(skipped.shouldOpenApp)
        assertFalse(skipped.shouldResetWidget)
    }
}
