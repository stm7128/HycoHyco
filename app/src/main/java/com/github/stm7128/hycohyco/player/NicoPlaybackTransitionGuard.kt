package com.github.stm7128.hycohyco.player

import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import com.github.stm7128.hycohyco.player.model.PlaybackSnapshot
import java.util.IdentityHashMap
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
internal class NicoPlaybackTransitionGuard(
    private val sessionExtrasFactory: (String) -> Bundle? = { videoId ->
        Bundle().apply { putString(EXTRA_SESSION_VIDEO_ID, videoId) }
    },
) {
    private var state: PlaybackTransitionState? = null
    private val externalStopLock = Any()
    private val externalStopHandlers = IdentityHashMap<Any, (ExternalStopSnapshot) -> Unit>()
    private val _version = MutableStateFlow(0L)
    val version: StateFlow<Long> = _version.asStateFlow()

    val isTransitioning: Boolean
        get() = state != null

    val current: PlaybackTransitionState?
        get() = state

    fun attachExternalStopHandler(owner: Any, handler: (ExternalStopSnapshot) -> Unit) {
        synchronized(externalStopLock) {
            externalStopHandlers[owner] = handler
        }
    }

    fun detachExternalStopHandler(owner: Any) {
        synchronized(externalStopLock) {
            externalStopHandlers.remove(owner)
        }
    }

    fun notifyExternalStopHandlers(snapshot: ExternalStopSnapshot = ExternalStopSnapshot()) {
        val snapshotHandlers = synchronized(externalStopLock) {
            externalStopHandlers.values.toList()
        }
        snapshotHandlers.forEach { it.invoke(snapshot) }
    }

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

    /** 遷移中は一致トークンのみ、非遷移時は `token == null`（通常画質変更・ショート）のみ受理する。 */
    fun resolveForPrepare(token: Long?): Boolean {
        val currentState = state
        return if (token != null) {
            currentState != null && currentState.token == token
        } else {
            currentState == null
        }
    }

    /** 遷移を無条件消費・解除し、予約されていた `desiredPlayWhenReady` を返す。 */
    fun completeTransition(token: Long?): Boolean {
        val currentState = state ?: return token == null
        if (token == null || currentState.token != token) return false
        state = null
        _version.value++
        return currentState.desiredPlayWhenReady
    }

    fun resolveSessionVideoId(baseMediaId: String?): String? =
        state?.targetVideoId?.takeIf { it.isNotBlank() } ?: baseMediaId

    fun resolvePipControlState(exoPlayer: Player): Pair<Boolean, Boolean> {
        val active = state
        if (active != null) return false to active.desiredPlayWhenReady
        val isPlayingNow = exoPlayer.isPlaying
        val isControlActive = PlaybackSnapshot.isPlaybackActiveOrBuffering(
            isPlaying = isPlayingNow,
            playWhenReady = exoPlayer.playWhenReady,
            hasMedia = exoPlayer.mediaItemCount > 0,
            playbackState = exoPlayer.playbackState,
        )
        return isPlayingNow to isControlActive
    }

    fun createExoPlayerListener(
        onUpdateState: () -> Unit,
        onVideoEnded: () -> Unit,
        onRepeatCycleEnded: () -> Unit,
        onPlayingChanged: (Boolean) -> Unit,
        onSeek: (Long) -> Unit,
        onPlayWhenReadyChanged: (Boolean) -> Unit,
        onSnapshotAffectingEvents: (Player) -> Unit,
        onPlayerError: (String) -> Unit,
    ): Player.Listener = object : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            if (isTransitioning) return
            onUpdateState()
            if (state == Player.STATE_ENDED) onVideoEnded()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (!isTransitioning && reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
                onRepeatCycleEnded()
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isTransitioning) return
            onUpdateState()
            onPlayingChanged(isPlaying)
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (isTransitioning) return
            onUpdateState()
            onPlayWhenReadyChanged(playWhenReady)
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            if (!isTransitioning && reason == Player.DISCONTINUITY_REASON_SEEK) {
                onSeek(newPosition.positionMs)
            }
        }

        override fun onEvents(player: Player, events: Player.Events) {
            if (!isTransitioning && PlaybackSnapshotStore.hasSnapshotAffectingEvent(events)) {
                onSnapshotAffectingEvents(player)
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            if (isTransitioning) return
            onPlayerError(error.localizedMessage ?: "再生エラーが発生しました")
        }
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
            .apply { sessionExtrasFactory(currentState.targetVideoId)?.let(::setExtras) }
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
        const val EXTRA_SESSION_VIDEO_ID = "com.github.stm7128.hycohyco.extra.SESSION_VIDEO_ID"
    }
}
