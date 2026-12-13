package com.github.stm7128.hycohyco.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import com.github.stm7128.hycohyco.domain.model.VideoStreamSession
import com.github.stm7128.hycohyco.player.model.PlaybackState
import com.github.stm7128.hycohyco.player.model.durationMs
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
        private const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Mobile Safari/537.36 HycoHyco/1.0"
        private const val POSITION_POLL_INTERVAL_MS = 200L
    }

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var pollJob: Job? = null
    private var fallbackDurationMs: Long = 0L

    val exoPlayer: ExoPlayer = ExoPlayer.Builder(context).build().apply { playWhenReady = true }
    override val platformPlayer: ExoPlayer get() = exoPlayer
    var sleepTimerManager: SleepTimerManager? = null

    private val _playbackState = MutableStateFlow<PlaybackState>(PlaybackState.Idle)
    override val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            updateState()
            if (state == Player.STATE_ENDED) {
                sleepTimerManager?.onVideoEnded()
            }
        }
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (shouldNotifyRepeatSleepTimer(reason)) {
                sleepTimerManager?.onRepeatCycleEnded()
            }
        }
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            updateState()
            if (isPlaying) startPositionPolling() else stopPositionPolling()
        }
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = updateState()
        override fun onEvents(player: Player, events: Player.Events) {
            if (PlaybackSnapshotStore.hasSnapshotAffectingEvent(events)) {
                snapshotStore?.updateFromPlayer(player)
            }
        }
        override fun onPlayerError(error: PlaybackException) {
            stopPositionPolling()
            _playbackState.value = PlaybackState.Error(error.localizedMessage ?: "再生エラーが発生しました")
        }
    }

    init {
        exoPlayer.addListener(playerListener)
        setAudioCoexistence(false)
        snapshotStore?.markPlayerAttached()
    }

    /** 再生サービスを安全に起動し、失敗時は警告ログを記録する。 */
    override fun ensurePlaybackServiceStarted(): Boolean = startHycoPlaybackServiceSafely(context)

    /**
     * 他アプリの音声と共存（同時再生）するかどうかを設定する
     *
     * @param enabled true: 他アプリの音を止めない (handleAudioFocus=false), false: 通常制御
     */
    override fun setAudioCoexistence(enabled: Boolean) {
        val audioAttributes = androidx.media3.common.AudioAttributes.Builder()
            .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MOVIE)
            .setUsage(androidx.media3.common.C.USAGE_MEDIA)
            .build()
        exoPlayer.setAudioAttributes(audioAttributes, /* handleAudioFocus = */ !enabled)
    }

    /** Domand HLS 再生セッションを準備して再生を開始する */
    override fun prepareAndPlay(
        session: VideoStreamSession,
        title: String,
        artist: String,
        thumbnailUrl: String?,
        artworkData: ByteArray?,
        initialPositionMs: Long,
        playWhenReady: Boolean,
    ) {
        fallbackDurationMs = 0L
        _playbackState.value = PlaybackState.Buffering(currentPositionMs = initialPositionMs.coerceAtLeast(0L), playWhenReady = playWhenReady)
        ensurePlaybackServiceStarted()

        val requestHeaders = mutableMapOf<String, String>()
        if (session.domandBidCookie.isNotEmpty()) requestHeaders["Cookie"] = session.domandBidCookie

        val httpDataSource = DefaultHttpDataSource.Factory()
            .setUserAgent(USER_AGENT)
            .setDefaultRequestProperties(requestHeaders)
            .setAllowCrossProtocolRedirects(true)

        val metadataBuilder = MediaMetadata.Builder()
            .setTitle(title)
            .setDisplayTitle(title)
            .setArtist(artist)
            .setIsPlayable(true)
            .setMediaType(MediaMetadata.MEDIA_TYPE_VIDEO)
        if (!thumbnailUrl.isNullOrBlank()) metadataBuilder.setArtworkUri(thumbnailUrl.toUri())
        if (artworkData != null) metadataBuilder.setArtworkData(artworkData, MediaMetadata.PICTURE_TYPE_FRONT_COVER)

        val item = MediaItem.Builder()
            .setUri(session.masterPlaylistUrl)
            .setMediaId(session.videoId)
            .setMediaMetadata(metadataBuilder.build())
            .build()

        val hlsSource = HlsMediaSource.Factory(httpDataSource).setAllowChunklessPreparation(true).createMediaSource(item)
        exoPlayer.playWhenReady = playWhenReady
        exoPlayer.setMediaSource(hlsSource)
        if (initialPositionMs > 0L) {
            exoPlayer.seekTo(initialPositionMs)
        }
        exoPlayer.prepare()
        if (playWhenReady) exoPlayer.play() else exoPlayer.pause()
    }

    /** ローカルに保存された動画・音声ファイルを再生する (ローカル HLS VOD 優先・完全シーク対応) */
    override fun prepareAndPlayLocal(
        videoFilePath: String?,
        audioFilePath: String?,
        title: String,
        artist: String,
        masterPlaylistPath: String?,
        durationMs: Long,
        videoId: String
    ) {
        fallbackDurationMs = durationMs
        _playbackState.value = PlaybackState.Buffering(durationMs = durationMs, playWhenReady = true)
        ensurePlaybackServiceStarted()

        val source = LocalMediaSourceFactory.build(
            context = context,
            videoFilePath = videoFilePath,
            audioFilePath = audioFilePath,
            title = title,
            artist = artist,
            masterPlaylistPath = masterPlaylistPath,
            videoId = videoId,
        ) ?: return

        exoPlayer.setMediaSource(source)
        exoPlayer.prepare()
        exoPlayer.play()
    }

    override fun pause() { exoPlayer.pause(); updateState() }

    /**
     * 再生を開始・再開する。
     * 再生終了状態 (STATE_ENDED) や末尾到達時、およびエラー停止状態からの再試行時は先頭位置または再prepareを行う。
     */
    override fun play() {
        val duration = exoPlayer.duration
        val isAtEnd = exoPlayer.playbackState == Player.STATE_ENDED ||
            (duration > 0L && exoPlayer.currentPosition >= duration)
        if (isAtEnd) {
            exoPlayer.seekTo(0L)
        }
        if (exoPlayer.playbackState == Player.STATE_IDLE && exoPlayer.mediaItemCount > 0) {
            exoPlayer.prepare()
        }
        exoPlayer.play()
        updateState()
    }

    override fun togglePlayPause() {
        val action = resolvePlaybackToggleAction(
            exoPlayer.mediaItemCount, exoPlayer.isPlaying, exoPlayer.playWhenReady,
            exoPlayer.playbackState, exoPlayer.currentPosition, getResolvedDuration(),
        )
        if (action == PlaybackToggleAction.PAUSE || (action == PlaybackToggleAction.NONE_NO_MEDIA && _playbackState.value.isActiveOrBuffering)) pause() else play()
    }

    override fun seekTo(positionMs: Long) {
        exoPlayer.seekTo(positionMs.coerceAtLeast(0L))
        updateState()
    }

    override fun seekBy(deltaMs: Long) {
        val totalDur = getResolvedDuration()
        val maxTarget = if (totalDur > 0L) totalDur else Long.MAX_VALUE
        seekTo((exoPlayer.currentPosition + deltaMs).coerceIn(0L, maxTarget))
    }

    override val isRepeatOne: Boolean get() = exoPlayer.repeatMode == Player.REPEAT_MODE_ONE
    override val currentPlaybackSpeed: Float get() = exoPlayer.playbackParameters.speed
    override val currentPositionMs: Long get() = exoPlayer.currentPosition.coerceAtLeast(0L)
    override val shouldPlayWhenReady: Boolean get() = exoPlayer.playWhenReady

    override fun setPlaybackSpeed(speed: Float) = exoPlayer.setPlaybackSpeed(speed.coerceIn(0.25f, 4.0f))
    override fun setRepeatOne(enabled: Boolean) {
        exoPlayer.repeatMode = if (enabled) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }

    override fun stop() {
        stopPositionPolling()
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        _playbackState.value = PlaybackState.Idle
        snapshotStore?.updateFromPlayer(exoPlayer)
    }

    fun release() {
        stopPositionPolling()
        exoPlayer.removeListener(playerListener)
        exoPlayer.release()
        _playbackState.value = PlaybackState.Idle
        snapshotStore?.reset()
    }

    private fun getResolvedDuration(): Long {
        val dur = exoPlayer.duration
        return if (dur > 0L) dur else fallbackDurationMs
    }

    private fun updateState() {
        when (exoPlayer.playbackState) {
            Player.STATE_IDLE -> {
                if (_playbackState.value !is PlaybackState.Error) _playbackState.value = PlaybackState.Idle
            }
            Player.STATE_BUFFERING -> {
                val cur = exoPlayer.currentPosition.coerceAtLeast(0L)
                val dur = getResolvedDuration().let { if (it > 0L) it else _playbackState.value.durationMs }
                _playbackState.value = PlaybackState.Buffering(currentPositionMs = cur, durationMs = dur, playWhenReady = exoPlayer.playWhenReady)
            }
            Player.STATE_READY -> {
                _playbackState.value = PlaybackState.Ready(
                    isPlaying = exoPlayer.isPlaying,
                    currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
                    durationMs = getResolvedDuration(),
                    bufferedPositionMs = exoPlayer.bufferedPosition.coerceAtLeast(0L)
                )
            }
            Player.STATE_ENDED -> {
                stopPositionPolling()
                _playbackState.value = PlaybackState.Ended
            }
        }
    }

    private fun startPositionPolling() {
        stopPositionPolling()
        pollJob = scope.launch {
            while (isActive) {
                if (exoPlayer.playbackState == Player.STATE_READY) {
                    _playbackState.value = PlaybackState.Ready(
                        isPlaying = exoPlayer.isPlaying,
                        currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L),
                        durationMs = getResolvedDuration(),
                        bufferedPositionMs = exoPlayer.bufferedPosition.coerceAtLeast(0L)
                    )
                }
                delay(POSITION_POLL_INTERVAL_MS)
            }
        }
    }

    private fun stopPositionPolling() {
        pollJob?.cancel()
        pollJob = null
    }
}
