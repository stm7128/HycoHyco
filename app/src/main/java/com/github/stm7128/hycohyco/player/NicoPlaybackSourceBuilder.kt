package com.github.stm7128.hycohyco.player

import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import com.github.stm7128.hycohyco.domain.model.VideoStreamSession
import com.github.stm7128.hycohyco.data.api.parseNicoServiceUrl
import com.github.stm7128.hycohyco.data.api.requireNicoVideoId
import com.github.stm7128.hycohyco.player.model.PlaybackState
import com.github.stm7128.hycohyco.player.model.durationMs

/**
 * Domand HLS 再生用の [HlsMediaSource] を構築するヘルパー。
 */
@OptIn(UnstableApi::class)
internal object NicoPlaybackSourceBuilder {
    private const val USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Mobile Safari/537.36 HycoHyco/1.0"

    fun buildDomandHlsSource(
        session: VideoStreamSession,
        title: String,
        artist: String,
        thumbnailUrl: String?,
        artworkData: ByteArray?,
    ): HlsMediaSource {
        requireNicoVideoId(session.videoId)
        requireNotNull(parseNicoServiceUrl(session.masterPlaylistUrl)) { "HLS 配信 URL の接続先を許可できません" }
        val requestHeaders = mutableMapOf<String, String>()
        if (session.domandBidCookie.isNotEmpty()) requestHeaders["Cookie"] = session.domandBidCookie

        val httpDataSource = OkHttpDataSource.Factory(NicoHlsHttp.client)
            .setUserAgent(USER_AGENT)
            .setDefaultRequestProperties(requestHeaders)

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

        return HlsMediaSource.Factory(httpDataSource)
            .setAllowChunklessPreparation(true)
            .createMediaSource(item)
    }

    /** `ExoPlayer` の現在状態から UI 用 [PlaybackState] へ変換する。 */
    fun resolvePlaybackState(
        player: Player,
        currentState: PlaybackState,
        resolvedDurationMs: Long,
    ): PlaybackState = when (player.playbackState) {
        Player.STATE_IDLE -> if (currentState is PlaybackState.Error) currentState else PlaybackState.Idle
        Player.STATE_BUFFERING -> PlaybackState.Buffering(
            currentPositionMs = player.currentPosition.coerceAtLeast(0L),
            durationMs = resolvedDurationMs.let { if (it > 0L) it else currentState.durationMs },
            playWhenReady = player.playWhenReady,
        )
        Player.STATE_READY -> PlaybackState.Ready(
            isPlaying = player.isPlaying,
            currentPositionMs = player.currentPosition.coerceAtLeast(0L),
            durationMs = resolvedDurationMs,
            bufferedPositionMs = player.bufferedPosition.coerceAtLeast(0L),
        )
        Player.STATE_ENDED -> PlaybackState.Ended
        else -> currentState
    }
}
