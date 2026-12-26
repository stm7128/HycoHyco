package com.github.stm7128.hycohyco.ui.player

import com.github.stm7128.hycohyco.domain.model.VideoStreamSession
import com.github.stm7128.hycohyco.player.ExternalStopSnapshot
import com.github.stm7128.hycohyco.player.PlaybackEngine
import com.github.stm7128.hycohyco.player.PlaybackStatsPlaybackBridge
import com.github.stm7128.hycohyco.player.model.PlaybackState
import java.util.IdentityHashMap
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * プレイヤー系 JVM 単体テストで共通利用できる [PlaybackEngine] テストダブル。
 */
internal open class TestPlaybackEngine(
    initialState: PlaybackState = PlaybackState.Ready(true, 1_000L, 60_000L, 1_000L),
    var livePositionMs: Long = 1_000L,
    var liveDurationMs: Long = 60_000L,
    var nextPrepareResult: Boolean = true,
    private val statsBridge: PlaybackStatsPlaybackBridge? = null,
) : PlaybackEngine {
    override val playbackState = MutableStateFlow(initialState)
    @Volatile private var repeatOneState: Boolean = false
    override val isRepeatOne: Boolean get() = repeatOneState
    @Volatile override var currentPlaybackSpeed: Float = 1.0f
    override val currentPositionMs: Long get() = if (isTransitioning) 0L else livePositionMs
    override val durationMs: Long get() = if (isTransitioning) 0L else liveDurationMs
    @Volatile override var shouldPlayWhenReady: Boolean = true
    @Volatile override var isTransitioning: Boolean = false
    @Volatile var lastTransitionToken: Long? = null
    @Volatile var lastAbortedToken: Long? = null
    @Volatile var lastPreparedVideoId: String? = null
    @Volatile var prepareInvocationCount: Int = 0
    private val externalStopHandlers = IdentityHashMap<Any, (ExternalStopSnapshot) -> Unit>()

    override fun ensurePlaybackServiceStarted(): Boolean = true
    override fun setAudioCoexistence(enabled: Boolean) = Unit
    override fun attachExternalStopHandler(owner: Any, onExternalStop: (ExternalStopSnapshot) -> Unit) {
        externalStopHandlers[owner] = onExternalStop
    }
    override fun detachExternalStopHandler(owner: Any) {
        externalStopHandlers.remove(owner)
    }

    override fun beginTransition(
        transitionToken: Long,
        targetVideoId: String,
        targetTitle: String,
        targetArtist: String,
        desiredPlayWhenReady: Boolean,
        isRetry: Boolean,
    ) {
        statsBridge?.beginTransition(targetVideoId, isRetry)
        isTransitioning = true
        lastTransitionToken = transitionToken
        shouldPlayWhenReady = desiredPlayWhenReady
    }

    override fun abortTransition(transitionToken: Long) {
        if (lastTransitionToken == transitionToken) {
            isTransitioning = false
            lastAbortedToken = transitionToken
        }
    }

    override fun resolvePipControlState(): Pair<Boolean, Boolean> =
        if (isTransitioning) false to shouldPlayWhenReady else shouldPlayWhenReady to shouldPlayWhenReady

    private fun canAcceptPrepare(transitionToken: Long?): Boolean =
        if (transitionToken != null) {
            isTransitioning && lastTransitionToken == transitionToken
        } else {
            !isTransitioning
        }

    override fun prepareAndPlay(
        session: VideoStreamSession,
        title: String,
        artist: String,
        thumbnailUrl: String?,
        artworkData: ByteArray?,
        initialPositionMs: Long,
        playWhenReady: Boolean,
        transitionToken: Long?,
    ): Boolean {
        if (!canAcceptPrepare(transitionToken) || !nextPrepareResult) return false
        prepareInvocationCount++
        lastPreparedVideoId = session.videoId
        isTransitioning = false
        shouldPlayWhenReady = playWhenReady
        livePositionMs = initialPositionMs
        statsBridge?.prepareVideo(session.videoId, liveDurationMs, initialPositionMs)
        statsBridge?.onPlayingChanged(playWhenReady)
        return true
    }

    override fun prepareAndPlayLocal(
        videoFilePath: String?,
        audioFilePath: String?,
        title: String,
        artist: String,
        masterPlaylistPath: String?,
        durationMs: Long,
        videoId: String,
        transitionToken: Long?,
    ): Boolean {
        if (!canAcceptPrepare(transitionToken) || !nextPrepareResult) return false
        prepareInvocationCount++
        lastPreparedVideoId = videoId
        isTransitioning = false
        liveDurationMs = durationMs
        return true
    }

    override fun play() { shouldPlayWhenReady = true; statsBridge?.onPlayingChanged(true) }
    override fun pause() { shouldPlayWhenReady = false; statsBridge?.onPlayingChanged(false) }
    override fun togglePlayPause() { shouldPlayWhenReady = !shouldPlayWhenReady }
    override fun seekTo(positionMs: Long) { if (!isTransitioning) livePositionMs = positionMs }
    override fun seekBy(deltaMs: Long) { if (!isTransitioning) livePositionMs = (livePositionMs + deltaMs).coerceAtLeast(0L) }
    override fun setPlaybackSpeed(speed: Float) { currentPlaybackSpeed = speed }
    override fun setRepeatOne(enabled: Boolean) { repeatOneState = enabled }
    override fun stop() {
        statsBridge?.closeSession()
        isTransitioning = false
        lastTransitionToken = null
        livePositionMs = 0L
        liveDurationMs = 0L
        playbackState.value = PlaybackState.Idle
    }

    fun stopFromSession() {
        val transitioning = isTransitioning
        val snapshot = ExternalStopSnapshot(
            positionMs = if (transitioning) {
                0L
            } else if (playbackState.value is PlaybackState.Ended) {
                liveDurationMs.coerceAtLeast(0L)
            } else {
                livePositionMs.coerceAtLeast(0L)
            },
            durationMs = if (transitioning) 0L else liveDurationMs.coerceAtLeast(0L),
            wasTransitioning = transitioning,
        )
        stop()
        externalStopHandlers.values.toList().forEach { it.invoke(snapshot) }
    }
}
