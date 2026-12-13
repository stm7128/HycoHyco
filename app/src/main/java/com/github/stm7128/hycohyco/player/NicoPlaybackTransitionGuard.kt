package com.github.stm7128.hycohyco.player

import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import com.github.stm7128.hycohyco.player.model.PlaybackSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 動画切替中の過渡状態（旧動画の誤再生・メタデータ残留・誤シークを防止する）。 */
internal data class PlaybackTransitionState(
    val token: Long,
    val targetVideoId: String,
    val targetTitle: String,
    val targetArtist: String,
    val desiredPlayWhenReady: Boolean,
)

/**
 * 単一 `ExoPlayer` 上での動画切替 `Transitioning` 状態を管理する純粋 Kotlin ガード。
 *
 * - `transitionToken`（`playbackGeneration`）で旧要求と新要求を厳密に区別する。
 * - `prepare` 成功直後に [completeTransition] で無条件に遷移状態を消費・解除する。
 */
internal class NicoPlaybackTransitionGuard {
    private var state: PlaybackTransitionState? = null
    private val _version = MutableStateFlow(0L)
    val version: StateFlow<Long> = _version.asStateFlow()

    val isTransitioning: Boolean
        get() = state != null

    val current: PlaybackTransitionState?
        get() = state

    fun beginTransition(
        token: Long,
        targetVideoId: String,
        targetTitle: String = "",
        targetArtist: String = "",
        desiredPlayWhenReady: Boolean = true,
    ) {
        state = PlaybackTransitionState(
            token = token,
            targetVideoId = targetVideoId,
            targetTitle = targetTitle,
            targetArtist = targetArtist,
            desiredPlayWhenReady = desiredPlayWhenReady,
        )
        _version.value++
    }

    /** `Transitioning` 中なら再生意図だけ更新して `true` を返す。 */
    fun updateDesiredPlayWhenReady(playWhenReady: Boolean): Boolean {
        val currentState = state ?: return false
        if (currentState.desiredPlayWhenReady != playWhenReady) {
            state = currentState.copy(desiredPlayWhenReady = playWhenReady)
            _version.value++
        }
        return true
    }

    /** 古い `transitionToken` の prepare 要求であれば `false` を返して破棄する。 */
    fun resolveForPrepare(token: Long?): Boolean {
        val currentState = state ?: return true
        return token == null || currentState.token == token
    }

    /** 遷移を無条件消費・解除し、予約されていた `desiredPlayWhenReady` を返す。 */
    fun completeTransition(token: Long?): Boolean {
        val currentState = state ?: return true
        if (token != null && currentState.token != token) return false
        state = null
        _version.value++
        return currentState.desiredPlayWhenReady
    }

    /** 現在トークンと一致した場合のみ遷移状態を解除して `true` を返す。 */
    fun abortTransition(token: Long): Boolean {
        val currentState = state ?: return false
        if (currentState.token != token) return false
        state = null
        _version.value++
        return true
    }

    fun clear() {
        if (state != null) {
            state = null
            _version.value++
        }
    }

    fun resolveSessionMediaMetadata(base: MediaMetadata): MediaMetadata {
        val currentState = state ?: return base
        val displayTitle = currentState.targetTitle.ifBlank { LOADING_TITLE }
        return MediaMetadata.Builder()
            .setTitle(displayTitle)
            .setDisplayTitle(displayTitle)
            .setArtist(currentState.targetArtist)
            .setIsPlayable(true)
            .build()
    }

    fun toSnapshot(): PlaybackSnapshot? {
        val currentState = state ?: return null
        return PlaybackSnapshot(
            hasMedia = true,
            videoId = currentState.targetVideoId,
            title = currentState.targetTitle.ifBlank { LOADING_TITLE },
            artist = currentState.targetArtist,
            isPlaying = false,
            playWhenReady = currentState.desiredPlayWhenReady,
            playbackState = Player.STATE_BUFFERING,
        )
    }

    companion object {
        const val LOADING_TITLE = "読み込み中..."
    }
}
