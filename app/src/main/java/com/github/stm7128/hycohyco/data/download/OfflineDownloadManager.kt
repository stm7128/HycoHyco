package com.github.stm7128.hycohyco.data.download

import android.content.Context
import android.util.Log
import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.DownloadType
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.repository.DownloadRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * オフラインダウンロードを統合管理するシングルトンマネージャー
 */
class OfflineDownloadManager(
    private val context: Context,
    private val downloadRepository: DownloadRepository,
    private val offlineDownloader: OfflineDownloader
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, error ->
        Log.e("OfflineDownloadManager", "オフライン保存の操作に失敗しました", error)
    })

    val allDownloads: Flow<List<DownloadedVideoItem>> = downloadRepository.getAllDownloads()

    /**
     * ダウンロードを予約してサービスを開始する
     */
    suspend fun enqueueDownload(
        videoId: String,
        title: String,
        durationMs: Long,
        ownerName: String = "",
        thumbnailUrl: String = "",
        downloadType: DownloadType = DownloadType.VIDEO_AND_DANMAKU,
        allowShort: Boolean = false
    ): Boolean {
        if (videoId.isBlank() || (!allowShort && videoId.startsWith("ss", ignoreCase = true))) return false
        val item = DownloadedVideoItem(
            videoId = videoId,
            title = title,
            durationMs = durationMs,
            ownerName = ownerName,
            thumbnailUrl = thumbnailUrl,
            downloadType = downloadType,
            status = DownloadStatus.QUEUED,
            progressPercent = 0
        )
        return withContext(Dispatchers.IO) {
            try {
                offlineDownloadOperations.reserve(videoId) {
                    if (!downloadRepository.reserveDownload(item)) return@reserve false
                    try {
                        OfflineDownloadService.startDownload(context, videoId, title)
                        true
                    } catch (error: RuntimeException) {
                        downloadRepository.markQueuedDownloadFailed(videoId, "保存サービスを開始できませんでした")
                        Log.w("OfflineDownloadManager", "保存サービスを開始できませんでした", error)
                        false
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: RuntimeException) {
                Log.w("OfflineDownloadManager", "保存予約を処理できませんでした", error)
                false
            }
        }
    }

    suspend fun enqueueBatch(
        videos: List<VideoSummary>,
        existingDownloads: List<DownloadedVideoItem>,
        downloadType: DownloadType
    ): BatchEnqueueResult = withContext(Dispatchers.IO) {
        val candidates = filterEnqueueableVideos(videos, existingDownloads)
        val reservedIds = mutableListOf<String>()
        var skippedCount = videos.size - candidates.size
        var failedCount = 0
        for (video in candidates) {
            val item = DownloadedVideoItem(
                videoId = video.contentId,
                title = video.title,
                durationMs = video.lengthSeconds * 1_000L,
                ownerName = video.ownerName,
                thumbnailUrl = video.thumbnailUrl,
                downloadType = downloadType
            )
            try {
                if (offlineDownloadOperations.reserve(item.videoId) { downloadRepository.reserveDownload(item) }) {
                    reservedIds.add(item.videoId)
                } else {
                    skippedCount++
                }
            } catch (error: RuntimeException) {
                Log.w("OfflineDownloadManager", "一括保存を予約できませんでした", error)
                failedCount++
            }
        }
        if (reservedIds.isEmpty()) return@withContext BatchEnqueueResult(0, skippedCount, failedCount)
        try {
            requestQueuedDownloadSync(context)
            BatchEnqueueResult(reservedIds.size, skippedCount, failedCount)
        } catch (error: RuntimeException) {
            Log.w("OfflineDownloadManager", "一括保存サービスを開始できませんでした", error)
            reservedIds.forEach { videoId ->
                try {
                    downloadRepository.markQueuedDownloadFailed(videoId, "保存サービスを開始できませんでした")
                } catch (statusError: RuntimeException) {
                    Log.w("OfflineDownloadManager", "保存失敗を記録できませんでした", statusError)
                }
            }
            BatchEnqueueResult(0, skippedCount, failedCount + reservedIds.size)
        }
    }

    /** ダウンロードを中止する。 */
    fun cancelDownload(videoId: String) {
        scope.launch(Dispatchers.Main.immediate) {
            OfflineDownloadService.cancelDownload(downloadRepository, videoId)
        }
    }

    /**
     * 保存済みダウンロード（実ファイルおよび DB レコード）を完全削除する
     */
    fun deleteDownload(videoId: String) {
        scope.launch(Dispatchers.Main.immediate) {
            offlineDownloadOperations.delete(videoId) {
                offlineDownloader.deleteDownloadedFiles(videoId)
                downloadRepository.deleteDownload(videoId)
            }
        }
    }

    /**
     * 指定動画が保存完了しているかチェック
     */
    fun isDownloaded(videoId: String): Boolean {
        val item = downloadRepository.getDownload(videoId)
        return item?.status == DownloadStatus.COMPLETED
    }

    /**
     * 指定動画のダウンロード情報を取得
     */
    fun getDownload(videoId: String): DownloadedVideoItem? {
        return downloadRepository.getDownload(videoId)
    }

    /**
     * 指定動画のダウンロード状態を監視する Flow
     */
    fun getDownloadFlow(videoId: String): Flow<DownloadedVideoItem?> {
        return downloadRepository.getDownloadFlow(videoId)
    }

    /**
     * 保存済みダウンロードの合計消費容量 (バイト)
     */
    fun getTotalSizeBytes(): Long {
        return downloadRepository.getTotalDownloadSizeBytes()
    }
}
