package com.github.stm7128.hycohyco.player.service

import androidx.media3.common.MediaMetadata
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * MediaSession 経由の再生操作・公開状態を、動画切替中（`Transitioning`）に調停するための委譲インターフェース。
 *
 * M68-2b 時点では通常透過の既定実装を提供し、M68-2c で `Transitioning` 状態機械を接続する。
 */
interface PlaybackSessionControlDelegate {
    val isTransitioning: Boolean get() = false

    val transitionStateVersion: StateFlow<Long>
        get() = DefaultTransitionStateVersion

    /** 切替中なら操作を消費して `true` を返す。通常時は `false` で基底 `Player` へ委譲する。 */
    fun handleSessionPlay(): Boolean = false

    fun handleSessionPause(): Boolean = false

    fun handleSessionSetPlayWhenReady(playWhenReady: Boolean): Boolean = false

    fun handleSessionPrepare(): Boolean = false

    fun handleSessionSeek(): Boolean = false

    fun handleSessionStop(): Boolean = false

    fun resolveSessionPlaybackState(baseState: Int): Int = baseState

    fun resolveSessionPlayWhenReady(basePlayWhenReady: Boolean): Boolean = basePlayWhenReady

    fun resolveSessionIsPlaying(baseIsPlaying: Boolean): Boolean = baseIsPlaying

    fun resolveSessionMediaMetadata(baseMetadata: MediaMetadata): MediaMetadata = baseMetadata

    fun resolveSessionVideoId(baseMediaId: String?): String? = baseMediaId

    private companion object {
        val DefaultTransitionStateVersion: StateFlow<Long> = MutableStateFlow(0L)
    }
}
