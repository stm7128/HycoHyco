package com.github.stm7128.hycohyco.domain.usecase

import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.DownloadType
import com.github.stm7128.hycohyco.domain.repository.DownloadRepository
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * ローカルに保存されたオフライン動画の再生データ
 */
data class OfflinePlaybackData(
    val videoId: String,
    val title: String,
    val durationMs: Long,
    val ownerName: String,
    val videoFilePath: String?,
    val audioFilePath: String?,
    val masterPlaylistPath: String? = null,
    val comments: List<CommentItem>,
    val isAudioOnly: Boolean,
    val commentsAvailable: Boolean = true,
)

/**
 * 保存済み動画の存在チェックおよびオフライン再生データの解決を行う UseCase
 */
class OfflinePlaybackResolver(
    private val downloadRepository: DownloadRepository
) {
    /**
     * 指定された動画IDのオフライン再生データを取得する (未保存またはファイルが存在しない場合は null)
     */
    suspend fun resolve(videoId: String): OfflinePlaybackData? = withContext(Dispatchers.IO) {
        val item = downloadRepository.getDownload(videoId) ?: return@withContext null
        if (item.status != DownloadStatus.COMPLETED) return@withContext null

        val mediaPath = item.mediaFilePath ?: return@withContext null
        val mediaFile = File(mediaPath)
        val downloadDir = mediaFile.parentFile ?: return@withContext null

        val videoFile = File(downloadDir, "video.mp4")
        val audioFile = File(downloadDir, "audio.m4a")
        val masterFile = File(downloadDir, "master.m3u8")

        val hasVideo = videoFile.exists() && videoFile.length() > 0L
        val hasAudio = audioFile.exists() && audioFile.length() > 0L
        val hasMaster = masterFile.exists() && masterFile.length() > 0L

        if (!hasVideo && !hasAudio && !hasMaster) return@withContext null

        // コメントのローカル復元 (Repository 経由で取得)
        val commentsResult = downloadRepository.loadLocalCommentsResult(item.commentsFilePath)

        OfflinePlaybackData(
            videoId = item.videoId,
            title = item.title,
            durationMs = item.durationMs,
            ownerName = item.ownerName,
            videoFilePath = if (hasVideo) videoFile.absolutePath else null,
            audioFilePath = if (hasAudio) audioFile.absolutePath else null,
            masterPlaylistPath = if (hasMaster) masterFile.absolutePath else null,
            comments = commentsResult.comments,
            isAudioOnly = item.downloadType == DownloadType.AUDIO_ONLY_AND_DANMAKU || !hasVideo,
            commentsAvailable = commentsResult.available,
        )
    }
}
