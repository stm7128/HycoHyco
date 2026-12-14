package com.github.stm7128.hycohyco.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.github.stm7128.hycohyco.domain.model.VideoStreamSession
import com.github.stm7128.hycohyco.player.model.PlaybackSnapshot
import com.github.stm7128.hycohyco.player.model.PlaybackState
import com.github.stm7128.hycohyco.player.model.isActiveOrBuffering
import com.github.stm7128.hycohyco.player.service.PlaybackSessionControlDelegate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** メディア遷移理由が単曲リピート周回（終了時スリープタイマー停止対象）か判定する。 */
internal fun shouldNotifyRepeatSleepTimer(reason: Int): Boolean =
    reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT

/**
 * ニコニコ動画 (Domand HLS / ローカル HLS) の再生を制御するマネージャークラス
 */
@OptIn(UnstableApi::class)
class NicoPlaybackManager(
    private val context: Context,
    private val snapshotStore: PlaybackSnapshotStore? = null,
) : PlaybackEngine, PlaybackSessionControlDelegate {
    companion object {
        private const val POSITION_POLL_INTERVAL_MS = 200L
    }

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val transitionGuard = NicoPlaybackTransitionGuard()
    private var pollJob: Job? = null
    private var fallbackDurationMs: Long = 0L

    val exoPlayer: ExoPlayer = ExoPlayer.Builder(context).build().apply { playWhenReady = true }
    override val platformPlayer: ExoPlayer get() = exoPlayer
    var sleepTimerManager: SleepTimerManager? = null

    private val _playbackState = MutableStateFlow<PlaybackState>(PlaybackState.Idle)
    override val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    override val isTransitioning: Boolean get() = transitionGuard.isTransitioning
    override val transitionStateVersion: StateFlow<Long> get() = transitionGuard.version

    private val playerListener = transitionGuard.createExoPlayerListener(
        onUpdateState = ::updateState,
        onVideoEnded = { sleepTimerManager?.onVideoEnded() },
        onRepeatCycleEnded = { sleepTimerManager?.onRepeatCycleEnded() },
        onPlayingChanged = { isPlaying -> if (isPlaying) startPositionPolling() else stopPositionPolling() },
        onSnapshotAffectingEvents = { player -> snapshotStore?.updateFromPlayer(player) },
        onPlayerError = { message ->
            stopPositionPolling()
            _playbackState.value = PlaybackState.Error(message)
        },
    )

    init {
        exoPlayer.addListener(playerListener)
        setAudioCoexistence(false)
        snapshotStore?.markPlayerAttached()
    }

    override fun ensurePlaybackServiceStarted(): Boolean = startHycoPlaybackServiceSafely(context)

    override fun setAudioCoexistence(enabled: Boolean) {
        val attrs = AudioAttributes.Builder().setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).setUsage(C.USAGE_MEDIA).build()
        exoPlayer.setAudioAttributes(attrs, !enabled)
    }

    override fun beginTransition(
        transitionToken: Long,
        targetVideoId: String,
        targetTitle: String,
        targetArtist: String,
        desiredPlayWhenReady: Boolean,
    ) {
        stopPositionPolling()
        exoPlayer.pause()
        transitionGuard.beginTransition(transitionToken, targetVideoId, targetTitle, targetArtist, desiredPlayWhenReady)
        _playbackState.value = PlaybackState.Buffering(currentPositionMs = 0L, playWhenReady = desiredPlayWhenReady)
        transitionGuard.toSnapshot()?.let { snapshotStore?.update(it) }
    }

    override fun abortTransition(transitionToken: Long) {
        if (transitionGuard.abortTransition(transitionToken)) stop()
    }

    override fun attachExternalStopHandler(owner: Any, onExternalStop: (ExternalStopSnapshot) -> Unit) =
        transitionGuard.attachExternalStopHandler(owner, onExternalStop)

    override fun detachExternalStopHandler(owner: Any) =
        transitionGuard.detachExternalStopHandler(owner)

    /** 現在状態（`Transitioning` 中は切替先状態）を [PlaybackSnapshotStore] へ同期する。 */
    fun syncSnapshot(): PlaybackSnapshot? {
        val transitioning = transitionGuard.toSnapshot()
        if (transitioning != null) {
            snapshotStore?.update(transitioning)
            return transitioning
        }
        return snapshotStore?.updateFromPlayer(exoPlayer)
    }

    override fun resolvePipControlState(): Pair<Boolean, Boolean> = transitionGuard.resolvePipControlState(exoPlayer)

    private fun finishPrepareAndApplyPlayIntent(
        source: androidx.media3.exoplayer.source.MediaSource,
        initialPositionMs: Long,
        playWhenReady: Boolean,
        transitionToken: Long?,
    ) {
        exoPlayer.setMediaSource(source)
        if (initialPositionMs > 0L) exoPlayer.seekTo(initialPositionMs)
        exoPlayer.prepare()
        val reservedPlay = transitionGuard.completeTransition(transitionToken)
        val effectivePlay = playWhenReady && reservedPlay
        exoPlayer.playWhenReady = effectivePlay
        if (effectivePlay) exoPlayer.play() else exoPlayer.pause()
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
        if (!transitionGuard.resolveForPrepare(transitionToken)) return false
        val intendedPlay = playWhenReady && (transitionGuard.current?.desiredPlayWhenReady ?: true)
        fallbackDurationMs = 0L
        _playbackState.value = PlaybackState.Buffering(currentPositionMs = initialPositionMs.coerceAtLeast(0L), playWhenReady = intendedPlay)
        ensurePlaybackServiceStarted()
        val hlsSource = NicoPlaybackSourceBuilder.buildDomandHlsSource(session, title, artist, thumbnailUrl, artworkData)
        finishPrepareAndApplyPlayIntent(hlsSource, initialPositionMs, playWhenReady, transitionToken)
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
        if (!transitionGuard.resolveForPrepare(transitionToken)) return false
        val source = LocalMediaSourceFactory.build(context, videoFilePath, audioFilePath, title, artist, masterPlaylistPath, videoId)
        if (source == null) {
            transitionToken?.let(::abortTransition)
            return false
        }
        val intendedPlay = transitionGuard.current?.desiredPlayWhenReady ?: true
        fallbackDurationMs = durationMs
        _playbackState.value = PlaybackState.Buffering(durationMs = durationMs, playWhenReady = intendedPlay)
        ensurePlaybackServiceStarted()
        finishPrepareAndApplyPlayIntent(source, 0L, true, transitionToken)
        return true
    }

    override fun pause() = updateTransitionOrExoPlay(playWhenReady = false)

    override fun play() = updateTransitionOrExoPlay(playWhenReady = true)

    private fun updateTransitionOrExoPlay(playWhenReady: Boolean) {
        if (transitionGuard.updateDesiredPlayWhenReady(playWhenReady)) {
            _playbackState.value = PlaybackState.Buffering(currentPositionMs = 0L, playWhenReady = playWhenReady)
            transitionGuard.toSnapshot()?.let { snapshotStore?.update(it) }
            return
        }
        if (playWhenReady) {
            val duration = exoPlayer.duration
            if (exoPlayer.playbackState == Player.STATE_ENDED || (duration > 0L && exoPlayer.currentPosition >= duration)) exoPlayer.seekTo(0L)
            if (exoPlayer.playbackState == Player.STATE_IDLE && exoPlayer.mediaItemCount > 0) exoPlayer.prepare()
            exoPlayer.play()
        } else {
            exoPlayer.pause()
        }
        updateState()
    }

    override fun togglePlayPause() {
        val active = transitionGuard.current
        if (active != null) { if (active.desiredPlayWhenReady) pause() else play(); return }
        val action = resolvePlaybackToggleAction(
            exoPlayer.mediaItemCount, exoPlayer.isPlaying, exoPlayer.playWhenReady,
            exoPlayer.playbackState, exoPlayer.currentPosition, getResolvedDuration(),
        )
        if (action == PlaybackToggleAction.PAUSE || (action == PlaybackToggleAction.NONE_NO_MEDIA && _playbackState.value.isActiveOrBuffering)) pause() else play()
    }

    override fun seekTo(positionMs: Long) {
        if (transitionGuard.isTransitioning) return
        exoPlayer.seekTo(positionMs.coerceAtLeast(0L)); updateState()
    }

    override fun seekBy(deltaMs: Long) {
        if (transitionGuard.isTransitioning) return
        val totalDur = getResolvedDuration()
        seekTo((exoPlayer.currentPosition + deltaMs).coerceIn(0L, if (totalDur > 0L) totalDur else Long.MAX_VALUE))
    }

    override val isRepeatOne: Boolean get() = exoPlayer.repeatMode == Player.REPEAT_MODE_ONE
    override val currentPlaybackSpeed: Float get() = exoPlayer.playbackParameters.speed
    override val currentPositionMs: Long get() = if (transitionGuard.isTransitioning) 0L else exoPlayer.currentPosition.coerceAtLeast(0L)
    override val durationMs: Long get() = if (transitionGuard.isTransitioning) 0L else getResolvedDuration()
    override val shouldPlayWhenReady: Boolean get() = transitionGuard.current?.desiredPlayWhenReady ?: exoPlayer.playWhenReady

    override fun setPlaybackSpeed(speed: Float) = exoPlayer.setPlaybackSpeed(speed.coerceIn(0.25f, 4.0f))
    override fun setRepeatOne(enabled: Boolean) { exoPlayer.repeatMode = if (enabled) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF }

    override fun stop() = stopInternal(notifyExternal = false)

    private fun stopInternal(notifyExternal: Boolean) {
        // 停止・メディア消去より前に停止直前の再生位置・動画長を同期採取して進捗欠落を防ぐ
        val preStopSnapshot = if (notifyExternal) capturePreStopSnapshot() else ExternalStopSnapshot()
        transitionGuard.clear()
        stopPositionPolling()
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        _playbackState.value = PlaybackState.Idle
        snapshotStore?.updateFromPlayer(exoPlayer)
        if (notifyExternal) transitionGuard.notifyExternalStopHandlers(preStopSnapshot)
    }

    private fun capturePreStopSnapshot(): ExternalStopSnapshot {
        val transitioning = transitionGuard.isTransitioning
        if (transitioning) return ExternalStopSnapshot(wasTransitioning = true)
        val resolvedDur = getResolvedDuration().coerceAtLeast(0L)
        val pos = if (_playbackState.value is PlaybackState.Ended && resolvedDur > 0L) {
            resolvedDur
        } else {
            exoPlayer.currentPosition.coerceAtLeast(0L)
        }
        return ExternalStopSnapshot(positionMs = pos, durationMs = resolvedDur, wasTransitioning = false)
    }

    fun release() {
        transitionGuard.clear()
        stopPositionPolling()
        exoPlayer.removeListener(playerListener)
        exoPlayer.release()
        _playbackState.value = PlaybackState.Idle
        snapshotStore?.reset()
    }

    // PlaybackSessionControlDelegate（OS/MediaSession 経路の Transitioning ガード）
    override fun handleSessionPlay(): Boolean = handleSessionTransitionPlayWhenReady(true)
    override fun handleSessionPause(): Boolean = handleSessionTransitionPlayWhenReady(false)
    override fun handleSessionSetPlayWhenReady(playWhenReady: Boolean): Boolean = handleSessionTransitionPlayWhenReady(playWhenReady)
    private fun handleSessionTransitionPlayWhenReady(playWhenReady: Boolean): Boolean =
        if (transitionGuard.isTransitioning) { updateTransitionOrExoPlay(playWhenReady); true } else false
    override fun handleSessionPrepare(): Boolean = transitionGuard.isTransitioning
    override fun handleSessionSeek(): Boolean = transitionGuard.isTransitioning
    override fun handleSessionStop(): Boolean { stopInternal(notifyExternal = true); return true }
    override fun resolveSessionPlaybackState(baseState: Int): Int = if (transitionGuard.isTransitioning) Player.STATE_BUFFERING else baseState
    override fun resolveSessionPlayWhenReady(basePlayWhenReady: Boolean): Boolean = transitionGuard.current?.desiredPlayWhenReady ?: basePlayWhenReady
    override fun resolveSessionIsPlaying(baseIsPlaying: Boolean): Boolean = if (transitionGuard.isTransitioning) false else baseIsPlaying
    override fun resolveSessionMediaMetadata(baseMetadata: MediaMetadata): MediaMetadata = transitionGuard.resolveSessionMediaMetadata(baseMetadata)
    override fun resolveSessionVideoId(baseMediaId: String?): String? = transitionGuard.resolveSessionVideoId(baseMediaId)

    private fun getResolvedDuration(): Long = exoPlayer.duration.takeIf { it > 0L } ?: fallbackDurationMs

    private fun updateState() {
        if (transitionGuard.isTransitioning) return
        val next = NicoPlaybackSourceBuilder.resolvePlaybackState(exoPlayer, _playbackState.value, getResolvedDuration())
        if (next is PlaybackState.Ended) stopPositionPolling()
        _playbackState.value = next
    }

    private fun startPositionPolling() {
        stopPositionPolling()
        pollJob = scope.launch {
            while (isActive) {
                if (exoPlayer.playbackState == Player.STATE_READY) updateState()
                delay(POSITION_POLL_INTERVAL_MS)
            }
        }
    }

    private fun stopPositionPolling() { pollJob?.cancel(); pollJob = null }
}
