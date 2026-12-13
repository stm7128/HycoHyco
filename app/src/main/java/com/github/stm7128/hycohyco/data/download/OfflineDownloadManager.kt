package com.github.stm7128.hycohyco.data.download

import android.content.Context
import com.github.stm7128.hycohyco.data.local.AuthPreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.BatchDownloadDeleteResult
import com.github.stm7128.hycohyco.domain.model.DownloadDeleteOutcome
import com.github.stm7128.hycohyco.domain.model.DownloadDeleteTarget
import com.github.stm7128.hycohyco.domain.model.DownloadEnqueueResult
import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.DownloadType
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.repository.DownloadRepository
import com.github.stm7128.hycohyco.util.safeLogE
import com.github.stm7128.hycohyco.util.safeLogW
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * オフラインダウンロードを統合管理するシングルトンマネージャー
 */
class OfflineDownloadManager internal constructor(
    private val downloadRepository: DownloadRepository,
    private val offlineDownloader: OfflineDownloader?,
    private val authPreferencesDataSource: AuthPreferencesDataSource? = null,
    private val startService: (videoId: String, title: String, reservationId: String) -> Unit,
    private val syncQueuedAndAwait: suspend (List<DownloadReservationKey>) -> Result<Set<DownloadReservationKey>>,
    private val deletePartialFiles: (String) -> Unit = { videoId -> offlineDownloader?.deleteDownloadedFiles(videoId) },
) {
    constructor(
        context: Context,
        downloadRepository: DownloadRepository,
        offlineDownloader: OfflineDownloader,
        authPreferencesDataSource: AuthPreferencesDataSource? = null,
    ) : this(
        downloadRepository = downloadRepository,
        offlineDownloader = offlineDownloader,
        authPreferencesDataSource = authPreferencesDataSource,
        startService = { videoId, title, reservationId ->
            OfflineDownloadService.startDownload(context, videoId, title, reservationId)
        },
        syncQueuedAndAwait = { _ ->
            val (requestId, waiter) = OfflineDownloadQueueSyncNotifier.prepareWaiter()
            try {
                requestQueuedDownloadSync(context, requestId)
                OfflineDownloadQueueSyncNotifier.awaitSync(requestId, waiter)
            } catch (error: CancellationException) {
                OfflineDownloadQueueSyncNotifier.clearWaiter(requestId, waiter)
                throw error
            } catch (error: RuntimeException) {
                OfflineDownloadQueueSyncNotifier.clearWaiter(requestId, waiter)
                Result.failure(error)
            }
        },
    )

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, error ->
            safeLogE("OfflineDownloadManager", "オフライン保存の操作に失敗しました", error)
        }
    )
    private val stateMutex = Mutex()
    private val syncMutex = Mutex()
    private var hasRecoveredOnStartup = false

    val allDownloads: Flow<List<DownloadedVideoItem>> = downloadRepository.getAllDownloads()

    /** アプリ起動時に未完了・異アカウント残留のダウンロードをバックグラウンドで復旧する */
    fun recoverInterruptedDownloadsAsync() {
        scope.launch { recoverInterruptedDownloads() }
    }

    /** 起動時復旧を排他ロック下で一度だけ実行し、再開可能な待機項目をサービスへ再投入する */
    suspend fun recoverInterruptedDownloads() = withContext(Dispatchers.IO) {
        val resumableTasks = stateMutex.withLock {
            if (hasRecoveredOnStartup) return@withContext
            val currentAccountKey = resolveCurrentAccountKey()
            val all = downloadRepository.getAllDownloads().firstOrNull().orEmpty()
            val plan = resolveStartupDownloadRecoveryPlan(
                downloads = all,
                currentAccountKey = currentAccountKey,
                activeVideoIds = offlineDownloadOperations.activeAndDeletingVideoIds(),
            )
            applyStartupRecoveryFailActions(
                failActions = plan.failActions,
                downloadRepository = downloadRepository,
                deletePartialFiles = deletePartialFiles,
            )
            val preparedResumable = prepareResumableTasksWithReservationIds(
                tasks = plan.resumableTasks,
                downloadRepository = downloadRepository,
            )
            hasRecoveredOnStartup = true
            preparedResumable
        }

        if (resumableTasks.isNotEmpty()) {
            val expectedReservations = resumableTasks.associate { it.videoId to it.reservationId }
            val outcome = confirmQueueSync(expectedReservations)
            if (outcome.failedIds.isNotEmpty()) {
                safeLogW("OfflineDownloadManager", "起動時の待機キュー再開に失敗した項目: ${outcome.failedIds.joinToString()}")
            }
        }
    }

    /** ダウンロードを予約してサービスを開始する */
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
        return withContext(Dispatchers.IO) {
            recoverInterruptedDownloads()
            val accountKey = resolveCurrentAccountKey()
            val reservationId = UUID.randomUUID().toString()
            val item = DownloadedVideoItem(
                videoId = videoId,
                title = title,
                durationMs = durationMs,
                ownerName = ownerName,
                thumbnailUrl = thumbnailUrl,
                downloadType = downloadType,
                status = DownloadStatus.QUEUED,
                progressPercent = 0,
                ownerAccountKey = accountKey,
                reservationId = reservationId,
            )
            stateMutex.withLock {
                try {
                    offlineDownloadOperations.reserve(videoId) {
                        val reserved = downloadRepository.reserveDownload(item)
                        if (!reserved.isEnqueued) return@reserve reserved
                        try {
                            startService(videoId, title, reservationId)
                            DownloadEnqueueResult.Enqueued
                        } catch (error: RuntimeException) {
                            downloadRepository.markQueuedDownloadFailed(videoId, "保存サービスを開始できませんでした", reservationId)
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
    }

    suspend fun enqueueBatch(
        videos: List<VideoSummary>,
        existingDownloads: List<DownloadedVideoItem>,
        downloadType: DownloadType
    ): BatchEnqueueResult = withContext(Dispatchers.IO) {
        recoverInterruptedDownloads()
        val accountKey = resolveCurrentAccountKey()
        val accumulator = stateMutex.withLock {
            val latestDownloads = runCatching { downloadRepository.getAllDownloads().firstOrNull() }.getOrNull()
                ?: existingDownloads
            val candidates = filterEnqueueableVideos(videos, latestDownloads)
            BatchEnqueueAccumulator(initialSkipped = videos.size - candidates.size).also { acc ->
                for (video in candidates) {
                    val reservationId = UUID.randomUUID().toString()
                    val item = DownloadedVideoItem(
                        videoId = video.contentId,
                        title = video.title,
                        durationMs = video.lengthSeconds * 1_000L,
                        ownerName = video.ownerName,
                        thumbnailUrl = video.thumbnailUrl,
                        downloadType = downloadType,
                        ownerAccountKey = accountKey,
                        reservationId = reservationId,
                    )
                    val result = try {
                        offlineDownloadOperations.reserve(item.videoId) { downloadRepository.reserveDownload(item) }
                    } catch (error: RuntimeException) {
                        safeLogW("OfflineDownloadManager", "一括保存を予約できませんでした", error)
                        DownloadEnqueueResult.Failed(error.localizedMessage)
                    }
                    acc.record(item.videoId, result, reservationId)
                }
            }
        }
        val reservedReservations = accumulator.reservedReservations
        if (reservedReservations.isEmpty()) {
            return@withContext BatchEnqueueResult(
                enqueuedCount = 0,
                skippedCount = accumulator.skippedCount,
                failedCount = accumulator.failedCount,
                cancelledOrSupersededCount = 0,
            )
        }
        val outcome = confirmQueueSync(reservedReservations)
        BatchEnqueueResult(
            enqueuedCount = outcome.confirmedIds.size,
            skippedCount = accumulator.skippedCount,
            failedCount = accumulator.failedCount + outcome.failedIds.size,
            cancelledOrSupersededCount = outcome.obsoleteIds.size,
        )
    }

    /** 待機キュー同期を直列化して実行し、同一予約・別予約・削除済みを 3 分類する。 */
    private suspend fun confirmQueueSync(expectedReservations: Map<String, String>): QueueSyncOutcome =
        syncMutex.withLock {
            val expectedKeys = expectedReservations.map { (videoId, reservationId) ->
                DownloadReservationKey(videoId, reservationId)
            }
            val syncResult = syncQueuedAndAwait(expectedKeys)
            confirmExpectedReservations(
                expectedReservations = expectedReservations,
                syncResult = syncResult,
                downloadRepository = downloadRepository,
            )
        }

    private suspend fun resolveCurrentAccountKey(): String {
        val session = authPreferencesDataSource?.userSession?.first()
        return DownloadedVideoItem.accountKeyForSession(
            userId = session?.userId ?: 0L,
            isLoggedIn = session?.isLoggedIn == true,
        )
    }

    fun cancelDownload(videoId: String) {
        scope.launch(Dispatchers.Main.immediate) {
            OfflineDownloadService.cancelDownload(downloadRepository, videoId)
        }
    }

    fun deleteDownload(videoId: String) {
        scope.launch(Dispatchers.Main.immediate) {
            val current = withContext(Dispatchers.IO) { downloadRepository.getDownload(videoId) }
                ?: return@launch
            deleteDownloadTarget(DownloadDeleteTarget(videoId = videoId, reservationId = current.reservationId))
        }
    }

    /** 確認時の予約 ID に一致する場合のみ単一ダウンロードを削除する。 */
    suspend fun deleteDownloadTarget(target: DownloadDeleteTarget): DownloadDeleteOutcome =
        deleteSingleDownloadTarget(
            target = target,
            downloadRepository = downloadRepository,
            deleteFiles = offlineDownloader?.let { downloader ->
                { videoId -> downloader.deleteDownloadedFiles(videoId) }
            },
        )

    /** 確認時に固定した複数の削除対象を予約単位で安全に一括削除する。 */
    suspend fun deleteDownloads(targets: List<DownloadDeleteTarget>): BatchDownloadDeleteResult =
        deleteDownloadTargetsBatch(targets) { target ->
            deleteDownloadTarget(target)
        }

    fun isDownloaded(videoId: String): Boolean =
        downloadRepository.getDownload(videoId)?.status == DownloadStatus.COMPLETED

    fun getDownload(videoId: String): DownloadedVideoItem? =
        downloadRepository.getDownload(videoId)

    fun getDownloadFlow(videoId: String): Flow<DownloadedVideoItem?> =
        downloadRepository.getDownloadFlow(videoId)

    fun getTotalSizeBytes(): Long =
        downloadRepository.getTotalDownloadSizeBytes()
}
