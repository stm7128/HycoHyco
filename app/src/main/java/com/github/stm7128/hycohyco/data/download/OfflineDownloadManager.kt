package com.github.stm7128.hycohyco.data.download

import android.content.Context
import com.github.stm7128.hycohyco.domain.model.DownloadEnqueueResult
import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.DownloadType
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.repository.DownloadRepository
import com.github.stm7128.hycohyco.util.safeLogE
import com.github.stm7128.hycohyco.util.safeLogW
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
class OfflineDownloadManager internal constructor(
    private val downloadRepository: DownloadRepository,
    private val offlineDownloader: OfflineDownloader?,
    private val startService: (String, String) -> Unit,
    private val syncQueuedService: () -> Unit,
) {
    constructor(
        context: Context,
        downloadRepository: DownloadRepository,
        offlineDownloader: OfflineDownloader,
    ) : this(
        downloadRepository = downloadRepository,
        offlineDownloader = offlineDownloader,
        startService = { videoId, title -> OfflineDownloadService.startDownload(context, videoId, title) },
        syncQueuedService = { requestQueuedDownloadSync(context) },
    )
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, error ->
        safeLogE("OfflineDownloadManager", "オフライン保存の操作に失敗しました", error)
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
    ): DownloadEnqueueResult {
        if (videoId.isBlank()) return DownloadEnqueueResult.Failed("動画 ID が不正です")
        if (!allowShort && videoId.startsWith("ss", ignoreCase = true)) {
            return DownloadEnqueueResult.Failed("ショート動画は通常プレイヤーから保存できません")
        }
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
                    val reserved = downloadRepository.reserveDownload(item)
                    if (!reserved.isEnqueued) return@reserve reserved
                    try {
                        startService(videoId, title)
                        DownloadEnqueueResult.Enqueued
                    } catch (error: RuntimeException) {
                        downloadRepository.markQueuedDownloadFailed(videoId, "保存サービスを開始できませんでした")
                        safeLogW("OfflineDownloadManager", "保存サービスを開始できませんでした", error)
                        DownloadEnqueueResult.ServiceStartFailed(error.localizedMessage)
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: RuntimeException) {
                safeLogW("OfflineDownloadManager", "保存予約を処理できませんでした", error)
                DownloadEnqueueResult.Failed(error.localizedMessage)
            }
        }
    }

    suspend fun enqueueBatch(
        videos: List<VideoSummary>,
        existingDownloads: List<DownloadedVideoItem>,
        downloadType: DownloadType
    ): BatchEnqueueResult = withContext(Dispatchers.IO) {
        val candidates = filterEnqueueableVideos(videos, existingDownloads)
        val accumulator = BatchEnqueueAccumulator(initialSkipped = videos.size - candidates.size)
        for (video in candidates) {
            val item = DownloadedVideoItem(
                videoId = video.contentId,
                title = video.title,
                durationMs = video.lengthSeconds * 1_000L,
                ownerName = video.ownerName,
                thumbnailUrl = video.thumbnailUrl,
                downloadType = downloadType
            )
            val result = try {
                offlineDownloadOperations.reserve(item.videoId) { downloadRepository.reserveDownload(item) }
            } catch (error: RuntimeException) {
                safeLogW("OfflineDownloadManager", "一括保存を予約できませんでした", error)
                DownloadEnqueueResult.Failed(error.localizedMessage)
            }
            accumulator.record(item.videoId, result)
        }
        val reservedIds = accumulator.reservedIds
        if (reservedIds.isEmpty()) {
            return@withContext BatchEnqueueResult(0, accumulator.skippedCount, accumulator.failedCount)
        }
        try {
            syncQueuedService()
            BatchEnqueueResult(reservedIds.size, accumulator.skippedCount, accumulator.failedCount)
        } catch (error: RuntimeException) {
            safeLogW("OfflineDownloadManager", "一括保存サービスを開始できませんでした", error)
            reservedIds.forEach { videoId ->
                try {
                    downloadRepository.markQueuedDownloadFailed(videoId, "保存サービスを開始できませんでした")
                } catch (statusError: RuntimeException) {
                    safeLogW("OfflineDownloadManager", "保存失敗を記録できませんでした", statusError)
                }
            }
            BatchEnqueueResult(0, accumulator.skippedCount, accumulator.failedCount + reservedIds.size)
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
                offlineDownloader?.deleteDownloadedFiles(videoId)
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
