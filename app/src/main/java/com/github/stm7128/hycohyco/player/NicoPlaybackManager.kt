package com.github.stm7128.hycohyco.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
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

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            if (transitionGuard.isTransitioning) return
            updateState()
            if (state == Player.STATE_ENDED) sleepTimerManager?.onVideoEnded()
        }
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (!transitionGuard.isTransitioning && shouldNotifyRepeatSleepTimer(reason)) {
                sleepTimerManager?.onRepeatCycleEnded()
            }
        }
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (transitionGuard.isTransitioning) return
            updateState()
            if (isPlaying) startPositionPolling() else stopPositionPolling()
        }
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!transitionGuard.isTransitioning) updateState()
        }
        override fun onEvents(player: Player, events: Player.Events) {
            if (!transitionGuard.isTransitioning && PlaybackSnapshotStore.hasSnapshotAffectingEvent(events)) {
                snapshotStore?.updateFromPlayer(player)
            }
        }
        override fun onPlayerError(error: PlaybackException) {
            if (transitionGuard.isTransitioning) return
            stopPositionPolling()
            _playbackState.value = PlaybackState.Error(error.localizedMessage ?: "再生エラーが発生しました")
        }
    }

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

    /** 現在状態（`Transitioning` 中は切替先状態）を [PlaybackSnapshotStore] へ同期する。 */
    fun syncSnapshot(): PlaybackSnapshot? {
        val transitioning = transitionGuard.toSnapshot()
        if (transitioning != null) {
            snapshotStore?.update(transitioning)
            return transitioning
        }
        return snapshotStore?.updateFromPlayer(exoPlayer)
    }

    override fun resolvePipControlState(): Pair<Boolean, Boolean> {
        val active = transitionGuard.current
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
        fallbackDurationMs = 0L
        _playbackState.value = PlaybackState.Buffering(currentPositionMs = initialPositionMs.coerceAtLeast(0L), playWhenReady = playWhenReady)
        ensurePlaybackServiceStarted()
        val hlsSource = NicoPlaybackSourceBuilder.buildDomandHlsSource(session, title, artist, thumbnailUrl, artworkData)
        exoPlayer.setMediaSource(hlsSource)
        if (initialPositionMs > 0L) exoPlayer.seekTo(initialPositionMs)
        exoPlayer.prepare()
        val reservedPlay = transitionGuard.completeTransition(transitionToken)
        val effectivePlay = playWhenReady && reservedPlay
        exoPlayer.playWhenReady = effectivePlay
        if (effectivePlay) exoPlayer.play() else exoPlayer.pause()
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
        fallbackDurationMs = durationMs
        _playbackState.value = PlaybackState.Buffering(durationMs = durationMs, playWhenReady = true)
        ensurePlaybackServiceStarted()
        val source = LocalMediaSourceFactory.build(context, videoFilePath, audioFilePath, title, artist, masterPlaylistPath, videoId)
        if (source == null) {
            transitionToken?.let(::abortTransition)
            return false
        }
        exoPlayer.setMediaSource(source)
        exoPlayer.prepare()
        val reservedPlay = transitionGuard.completeTransition(transitionToken)
        exoPlayer.playWhenReady = reservedPlay
        if (reservedPlay) exoPlayer.play() else exoPlayer.pause()
        return true
    }

    override fun pause() {
        if (transitionGuard.updateDesiredPlayWhenReady(false)) {
            _playbackState.value = PlaybackState.Buffering(currentPositionMs = 0L, playWhenReady = false)
            transitionGuard.toSnapshot()?.let { snapshotStore?.update(it) }
            return
        }
        exoPlayer.pause(); updateState()
    }

    override fun play() {
        if (transitionGuard.updateDesiredPlayWhenReady(true)) {
            _playbackState.value = PlaybackState.Buffering(currentPositionMs = 0L, playWhenReady = true)
            transitionGuard.toSnapshot()?.let { snapshotStore?.update(it) }
            return
        }
        val duration = exoPlayer.duration
        if (exoPlayer.playbackState == Player.STATE_ENDED || (duration > 0L && exoPlayer.currentPosition >= duration)) exoPlayer.seekTo(0L)
        if (exoPlayer.playbackState == Player.STATE_IDLE && exoPlayer.mediaItemCount > 0) exoPlayer.prepare()
        exoPlayer.play(); updateState()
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
    override val shouldPlayWhenReady: Boolean get() = transitionGuard.current?.desiredPlayWhenReady ?: exoPlayer.playWhenReady

    override fun setPlaybackSpeed(speed: Float) = exoPlayer.setPlaybackSpeed(speed.coerceIn(0.25f, 4.0f))
    override fun setRepeatOne(enabled: Boolean) { exoPlayer.repeatMode = if (enabled) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF }

    override fun stop() {
        transitionGuard.clear()
        stopPositionPolling()
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        _playbackState.value = PlaybackState.Idle
        snapshotStore?.updateFromPlayer(exoPlayer)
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
    override fun handleSessionPlay(): Boolean = if (transitionGuard.isTransitioning) { play(); true } else false
    override fun handleSessionPause(): Boolean = if (transitionGuard.isTransitioning) { pause(); true } else false
    override fun handleSessionSetPlayWhenReady(playWhenReady: Boolean): Boolean =
        if (transitionGuard.isTransitioning) { if (playWhenReady) play() else pause(); true } else false
    override fun handleSessionPrepare(): Boolean = transitionGuard.isTransitioning
    override fun handleSessionSeek(): Boolean = transitionGuard.isTransitioning
    override fun handleSessionStop(): Boolean = if (transitionGuard.isTransitioning) { stop(); true } else false
    override fun resolveSessionPlaybackState(baseState: Int): Int = if (transitionGuard.isTransitioning) Player.STATE_BUFFERING else baseState
    override fun resolveSessionPlayWhenReady(basePlayWhenReady: Boolean): Boolean = transitionGuard.current?.desiredPlayWhenReady ?: basePlayWhenReady
    override fun resolveSessionIsPlaying(baseIsPlaying: Boolean): Boolean = if (transitionGuard.isTransitioning) false else baseIsPlaying
    override fun resolveSessionMediaMetadata(baseMetadata: MediaMetadata): MediaMetadata = transitionGuard.resolveSessionMediaMetadata(baseMetadata)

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
                if (!transitionGuard.isTransitioning && exoPlayer.playbackState == Player.STATE_READY) {
                    _playbackState.value = NicoPlaybackSourceBuilder.resolvePlaybackState(exoPlayer, _playbackState.value, getResolvedDuration())
                }
                delay(POSITION_POLL_INTERVAL_MS)
            }
        }
    }

    private fun stopPositionPolling() { pollJob?.cancel(); pollJob = null }
}
