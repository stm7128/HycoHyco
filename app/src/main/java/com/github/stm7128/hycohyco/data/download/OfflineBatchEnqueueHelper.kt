package com.github.stm7128.hycohyco.data.download

import com.github.stm7128.hycohyco.domain.model.DownloadEnqueueResult
import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.DownloadType
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.repository.DownloadRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.util.safeLogW
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class BatchEnqueueAccountBinding(
    val ownerAccountKey: String,
    val expectedSessionGeneration: Long,
)

data class BatchEnqueueResult(
    val enqueuedCount: Int,
    val skippedCount: Int,
    val failedCount: Int = 0,
    val cancelledOrSupersededCount: Int = 0,
    val unattemptedCount: Int = 0,
    val abortedBySessionChange: Boolean = false,
)

internal fun filterEnqueueableVideos(
    videos: List<VideoSummary>,
    existingDownloads: List<DownloadedVideoItem>
): List<VideoSummary> {
    val encounteredIds = existingDownloads.filter { it.status != DownloadStatus.FAILED }
        .mapTo(HashSet()) { it.videoId }
    return videos.filter { it.contentId.isNotBlank() && encounteredIds.add(it.contentId) && !it.isShort }
}

/** 一括保存の予約結果を「予約成功」「重複スキップ」「失敗」に仕分ける集計器 */
internal class BatchEnqueueAccumulator(initialSkipped: Int) {
    var skippedCount: Int = initialSkipped
        private set
    var failedCount: Int = 0
        private set
    val reservedReservations = LinkedHashMap<String, String>()
    val reservedIds: List<String>
        get() = reservedReservations.keys.toList()

    fun record(videoId: String, result: DownloadEnqueueResult, reservationId: String) {
        when (result) {
            is DownloadEnqueueResult.Enqueued -> reservedReservations[videoId] = reservationId
            is DownloadEnqueueResult.AlreadyRegistered -> skippedCount++
            is DownloadEnqueueResult.DeletingInProgress,
            is DownloadEnqueueResult.ServiceStartFailed,
            is DownloadEnqueueResult.Failed -> failedCount++
        }
    }
}

internal fun isBatchBindingCurrent(
    binding: BatchEnqueueAccountBinding?,
    accountSessionTracker: AccountSessionTracker?,
): Boolean {
    if (binding == null) return true
    val tracker = accountSessionTracker ?: return false
    val current = tracker.state.value
    val currentKey = DownloadedVideoItem.accountKeyForSession(
        userId = current.session.userId,
        isLoggedIn = current.session.isLoggedIn,
    )
    return current.session.isLoggedIn &&
        current.generation == binding.expectedSessionGeneration &&
        currentKey == binding.ownerAccountKey
}

internal suspend fun executeBatchEnqueue(
    videos: List<VideoSummary>,
    existingDownloads: List<DownloadedVideoItem>,
    downloadType: DownloadType,
    accountBinding: BatchEnqueueAccountBinding?,
    accountSessionTracker: AccountSessionTracker?,
    stateMutex: Mutex,
    downloadRepository: DownloadRepository,
    offlineDownloadOperations: OfflineDownloadOperations,
    recoverInterruptedDownloads: suspend () -> Unit,
    resolveCurrentAccountKey: suspend () -> String,
    confirmQueueSync: suspend (Map<String, String>) -> QueueSyncOutcome,
): BatchEnqueueResult {
    currentCoroutineContext().ensureActive()
    fun aborted(total: Int) = BatchEnqueueResult(0, 0, 0, 0, unattemptedCount = total, abortedBySessionChange = true)
    if (!isBatchBindingCurrent(accountBinding, accountSessionTracker)) return aborted(videos.size)
    recoverInterruptedDownloads()
    currentCoroutineContext().ensureActive()
    if (!isBatchBindingCurrent(accountBinding, accountSessionTracker)) return aborted(videos.size)

    val accountKey = accountBinding?.ownerAccountKey ?: resolveCurrentAccountKey()
    var abortedBySessionChange = false
    var unattemptedCount = 0
    val reservedReservations = LinkedHashMap<String, String>()
    try {
        val accumulator = stateMutex.withLock {
            val latestDownloads = try {
                downloadRepository.getAllDownloads().firstOrNull()
            } catch (error: CancellationException) {
                throw error
            } catch (_: RuntimeException) {
                null
            } ?: existingDownloads
            val candidates = filterEnqueueableVideos(videos, latestDownloads)
            val loopContext = currentCoroutineContext()
            BatchEnqueueAccumulator(initialSkipped = videos.size - candidates.size).also { acc ->
                for (index in candidates.indices) {
                    loopContext.ensureActive()
                    if (!isBatchBindingCurrent(accountBinding, accountSessionTracker)) {
                        abortedBySessionChange = true
                        unattemptedCount = candidates.size - index
                        break
                    }
                    val video = candidates[index]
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
                    var abortedBeforeWrite = false
                    val result = try {
                        offlineDownloadOperations.reserve(item.videoId) {
                            loopContext.ensureActive()
                            if (!isBatchBindingCurrent(accountBinding, accountSessionTracker)) {
                                abortedBeforeWrite = true
                                DownloadEnqueueResult.Failed("セッション変更により中止")
                            } else {
                                downloadRepository.reserveDownload(item)
                            }
                        }
                    } catch (error: CancellationException) {
                        throw error
                    } catch (error: RuntimeException) {
                        safeLogW("OfflineDownloadManager", "一括保存を予約できませんでした", error)
                        DownloadEnqueueResult.Failed(error.localizedMessage)
                    }
                    if (abortedBeforeWrite) {
                        abortedBySessionChange = true
                        unattemptedCount = candidates.size - index
                        break
                    }
                    acc.record(item.videoId, result, reservationId)
                    if (result is DownloadEnqueueResult.Enqueued) {
                        reservedReservations[item.videoId] = reservationId
                    }
                }
            }
        }
        if (reservedReservations.isEmpty()) {
            return BatchEnqueueResult(
                enqueuedCount = 0,
                skippedCount = accumulator.skippedCount,
                failedCount = accumulator.failedCount,
                cancelledOrSupersededCount = 0,
                unattemptedCount = unattemptedCount,
                abortedBySessionChange = abortedBySessionChange,
            )
        }
        currentCoroutineContext().ensureActive()
        val outcome = confirmQueueSync(reservedReservations.toMap())
        return BatchEnqueueResult(
            enqueuedCount = outcome.confirmedIds.size,
            skippedCount = accumulator.skippedCount,
            failedCount = accumulator.failedCount + outcome.failedIds.size,
            cancelledOrSupersededCount = outcome.obsoleteIds.size,
            unattemptedCount = unattemptedCount,
            abortedBySessionChange = abortedBySessionChange,
        )
    } catch (ce: CancellationException) {
        if (reservedReservations.isNotEmpty()) {
            confirmExpectedReservations(
                expectedReservations = reservedReservations.toMap(),
                syncResult = Result.failure(ce),
                downloadRepository = downloadRepository,
            )
        }
        throw ce
    }
}
