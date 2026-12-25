package com.github.stm7128.hycohyco.player

import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import com.github.stm7128.hycohyco.player.service.PlaybackSessionControlDelegate
import kotlinx.coroutines.flow.StateFlow

/**
 * [NicoPlaybackManager] の切替ガードと停止処理を MediaSession 経路へ公開する委譲実装。
 */
internal class NicoPlaybackSessionControlDelegate(
    private val manager: NicoPlaybackManager,
) : PlaybackSessionControlDelegate {
    override val isTransitioning: Boolean get() = manager.transitionGuard.isTransitioning

    override val transitionStateVersion: StateFlow<Long> get() = manager.transitionGuard.version

    override fun handleSessionPlay(): Boolean = handleSessionTransitionPlayWhenReady(true)

    override fun handleSessionPause(): Boolean = handleSessionTransitionPlayWhenReady(false)

    override fun handleSessionSetPlayWhenReady(playWhenReady: Boolean): Boolean =
        handleSessionTransitionPlayWhenReady(playWhenReady)

    private fun handleSessionTransitionPlayWhenReady(playWhenReady: Boolean): Boolean =
        if (manager.transitionGuard.isTransitioning) {
            manager.updateTransitionOrExoPlay(playWhenReady)
            true
        } else {
            false
        }

    override fun handleSessionPrepare(): Boolean = manager.transitionGuard.isTransitioning

    override fun handleSessionSeek(): Boolean = manager.transitionGuard.isTransitioning

    override fun handleSessionStop(): Boolean {
        manager.stopInternal(notifyExternal = true)
        return true
    }

    override fun resolveSessionPlaybackState(baseState: Int): Int =
        if (manager.transitionGuard.isTransitioning) Player.STATE_BUFFERING else baseState

    override fun resolveSessionPlayWhenReady(basePlayWhenReady: Boolean): Boolean =
        manager.transitionGuard.current?.desiredPlayWhenReady ?: basePlayWhenReady

    override fun resolveSessionIsPlaying(baseIsPlaying: Boolean): Boolean =
        if (manager.transitionGuard.isTransitioning) false else baseIsPlaying

    override fun resolveSessionMediaMetadata(baseMetadata: MediaMetadata): MediaMetadata =
        manager.transitionGuard.resolveSessionMediaMetadata(baseMetadata)

    override fun resolveSessionVideoId(baseMediaId: String?): String? =
        manager.transitionGuard.resolveSessionVideoId(baseMediaId)
}
