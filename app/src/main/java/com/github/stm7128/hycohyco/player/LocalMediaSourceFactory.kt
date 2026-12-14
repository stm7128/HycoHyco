package com.github.stm7128.hycohyco.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import java.io.File

/**
 * オフライン保存された HLS / 動画・音声ファイルから Media3 [MediaSource] を構築するヘルパー。
 */
@OptIn(UnstableApi::class)
internal object LocalMediaSourceFactory {

    /** ローカル再生用 [MediaSource] を構築する。生成不能な場合は null を返す。 */
    fun build(
        context: Context,
        videoFilePath: String?,
        audioFilePath: String?,
        title: String,
        artist: String,
        masterPlaylistPath: String?,
        videoId: String,
    ): MediaSource? {
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setDisplayTitle(title)
            .setArtist(artist)
            .setIsPlayable(true)
            .setMediaType(MediaMetadata.MEDIA_TYPE_VIDEO)
            .build()
        val dataSourceFactory = DefaultDataSource.Factory(context)

        val masterFile = masterPlaylistPath
            ?.takeIf { it.isNotBlank() }
            ?.let(::File)
            ?.takeIf(::isReadableNonEmptyFile)
        if (masterFile != null) {
            val item = buildItem(masterFile, videoId, metadata)
            return HlsMediaSource.Factory(dataSourceFactory)
                .setAllowChunklessPreparation(true)
                .createMediaSource(item)
        }
        if (!masterPlaylistPath.isNullOrBlank()) return null

        val hasVideoPath = !videoFilePath.isNullOrBlank()
        val hasAudioPath = !audioFilePath.isNullOrBlank()
        val videoFile = videoFilePath?.takeIf { it.isNotBlank() }?.let(::File)?.takeIf(::isReadableNonEmptyFile)
        val audioFile = audioFilePath?.takeIf { it.isNotBlank() }?.let(::File)?.takeIf(::isReadableNonEmptyFile)
        if ((hasVideoPath && videoFile == null) || (hasAudioPath && audioFile == null)) return null

        val progressiveFactory = ProgressiveMediaSource.Factory(dataSourceFactory)
        val videoSource = videoFile?.let { progressiveFactory.createMediaSource(buildItem(it, videoId, metadata)) }
        val audioSource = audioFile?.let { progressiveFactory.createMediaSource(buildItem(it, videoId, metadata)) }
        return when {
            videoSource != null && audioSource != null -> MergingMediaSource(videoSource, audioSource)
            videoSource != null -> videoSource
            audioSource != null -> audioSource
            else -> null
        }
    }

    private fun isReadableNonEmptyFile(file: File): Boolean =
        file.exists() && file.isFile && file.length() > 0L

    /** ローカル再生アイテムに付与する mediaId を正規化する。空白のみの場合は null。 */
    fun normalizeMediaId(videoId: String): String? = videoId.trim().takeIf { it.isNotBlank() }

    /** ローカルファイル向け [MediaItem] を構築する（動画 ID が非空なら `mediaId` を付与）。 */
    fun buildItem(file: File, videoId: String, metadata: MediaMetadata): MediaItem {
        val resolvedId = normalizeMediaId(videoId)
        return MediaItem.Builder()
            .setUri(Uri.fromFile(file))
            .apply { if (resolvedId != null) setMediaId(resolvedId) }
            .setMediaMetadata(metadata)
            .build()
    }
}
