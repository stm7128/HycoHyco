package com.github.stm7128.hycohyco.player

import androidx.media3.exoplayer.ExoPlayer
import com.github.stm7128.hycohyco.domain.model.VideoStreamSession
import com.github.stm7128.hycohyco.player.model.PlaybackState
import kotlinx.coroutines.flow.StateFlow

/**
 * 外部 STOP 受信時にメディア消去・状態初期化より前で同期採取する停止前スナップショット。
 */
data class ExternalStopSnapshot(
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val wasTransitioning: Boolean = false,
)

/**
 * ViewModel・UI ヘルパーが動画再生エンジンを操作するための最小インターフェース。
 *
 * JVM 単体テストでは [ExoPlayer] や Android [android.content.Context] に依存しないテストダブルを注入できる。
 */
interface PlaybackEngine {
    val playbackState: StateFlow<PlaybackState>
    val isRepeatOne: Boolean
    val currentPlaybackSpeed: Float
    val currentPositionMs: Long
    val durationMs: Long get() = 0L
    val shouldPlayWhenReady: Boolean get() = true
    val isTransitioning: Boolean get() = false
    val platformPlayer: ExoPlayer? get() = null

    fun ensurePlaybackServiceStarted(): Boolean
    fun setAudioCoexistence(enabled: Boolean)
    fun attachExternalStopHandler(owner: Any, onExternalStop: (ExternalStopSnapshot) -> Unit) {}
    fun detachExternalStopHandler(owner: Any) {}
    fun beginTransition(
        transitionToken: Long,
        targetVideoId: String,
        targetTitle: String = "",
        targetArtist: String = "",
        desiredPlayWhenReady: Boolean = true,
        isRetry: Boolean = false,
    ) {}
    fun abortTransition(transitionToken: Long) {}
    /** PiP 表示用の `(isPlaying, isControlActive)` を返す。 */
    fun resolvePipControlState(): Pair<Boolean, Boolean> = false to false
    fun prepareAndPlay(
        session: VideoStreamSession,
        title: String,
        artist: String = "",
        thumbnailUrl: String? = null,
        artworkData: ByteArray? = null,
        initialPositionMs: Long = 0L,
        playWhenReady: Boolean = true,
        transitionToken: Long? = null,
    ): Boolean

    fun prepareAndPlayLocal(
        videoFilePath: String?,
        audioFilePath: String?,
        title: String,
        artist: String = "",
        masterPlaylistPath: String? = null,
        durationMs: Long = 0L,
        videoId: String = "",
        transitionToken: Long? = null,
    ): Boolean

    fun play()
    fun pause()
    fun togglePlayPause()
    fun seekTo(positionMs: Long)
    fun seekBy(deltaMs: Long)
    fun setPlaybackSpeed(speed: Float)
    fun setRepeatOne(enabled: Boolean)
    fun setVolume(volume: Float) {}
    fun stop()
    /** 同一動画の再試行用に、停止しても視聴統計の計測セッションを維持する。 */
    fun stopPreservingPlaybackStatsSession() = stop()
}
