package com.github.stm7128.hycohyco.data.download

import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem
import com.github.stm7128.hycohyco.domain.repository.DownloadRepository
import com.github.stm7128.hycohyco.domain.util.suspendRunCatching
import com.github.stm7128.hycohyco.util.safeLogW
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal data class QueueSyncOutcome(
    val confirmedIds: Set<String>,
    val failedIds: Set<String>,
    val obsoleteIds: Set<String>,
)

/**
 * 同期応答と最新 DB 状態に基づき、期待していた予約を `confirmed` / `failed` / `obsolete` の
 * 互いに素な 3 集合へ分類する。
 */
internal fun confirmExpectedReservations(
    expectedReservations: Map<String, String>,
    syncResult: Result<Set<DownloadReservationKey>>,
    downloadRepository: DownloadRepository,
): QueueSyncOutcome {
    val syncedKeys = syncResult.getOrNull()
    val confirmedIds = linkedSetOf<String>()
    val failedIds = linkedSetOf<String>()
    val obsoleteIds = linkedSetOf<String>()

    expectedReservations.forEach { (videoId, expectedReservationId) ->
        if (expectedReservationId.isBlank()) {
            failedIds += videoId
            return@forEach
        }
        val current = try {
            downloadRepository.getDownload(videoId)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            safeLogW("OfflineDownloadSync", "同期結果の状態照合に失敗しました: $videoId", e)
            failedIds += videoId
            return@forEach
        }

        when (classifySyncedItem(current, expectedReservationId, syncedKeys)) {
            SyncClassification.OBSOLETE -> obsoleteIds += videoId
            SyncClassification.CONFIRMED -> confirmedIds += videoId
            SyncClassification.FAILED -> failedIds += videoId
            SyncClassification.NEEDS_FAIL_TRANSITION -> {
                val transitioned = try {
                    downloadRepository.markQueuedDownloadFailed(
                        videoId = videoId,
                        message = "待機中の保存を開始できませんでした",
                        expectedReservationId = expectedReservationId,
                    )
                } catch (ce: CancellationException) {
                    throw ce
                } catch (e: Exception) {
                    safeLogW("OfflineDownloadSync", "待機失敗の記録に失敗しました: $videoId", e)
                    failedIds += videoId
                    return@forEach
                }
                if (transitioned) {
                    failedIds += videoId
                } else {
                    val latest = try {
                        downloadRepository.getDownload(videoId)
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        safeLogW("OfflineDownloadSync", "競合後の再照合に失敗しました: $videoId", e)
                        failedIds += videoId
                        return@forEach
                    }
                    when (classifySyncedItem(latest, expectedReservationId, syncedKeys)) {
                        SyncClassification.OBSOLETE -> obsoleteIds += videoId
                        SyncClassification.CONFIRMED -> confirmedIds += videoId
                        SyncClassification.FAILED,
                        SyncClassification.NEEDS_FAIL_TRANSITION -> failedIds += videoId
                    }
                }
            }
        }
    }

    return QueueSyncOutcome(
        confirmedIds = confirmedIds,
        failedIds = failedIds,
        obsoleteIds = obsoleteIds,
    )
}

private enum class SyncClassification {
    OBSOLETE,
    CONFIRMED,
    FAILED,
    NEEDS_FAIL_TRANSITION,
}

private fun classifySyncedItem(
    item: DownloadedVideoItem?,
    expectedReservationId: String,
    syncedKeys: Set<DownloadReservationKey>?,
): SyncClassification {
    if (item == null || item.reservationId != expectedReservationId) {
        return SyncClassification.OBSOLETE
    }
    return when (item.status) {
        DownloadStatus.DOWNLOADING, DownloadStatus.COMPLETED -> SyncClassification.CONFIRMED
        DownloadStatus.FAILED, DownloadStatus.PAUSED -> SyncClassification.FAILED
        DownloadStatus.QUEUED -> {
            val expectedKey = DownloadReservationKey(item.videoId, expectedReservationId)
            if (syncedKeys != null && expectedKey in syncedKeys) {
                SyncClassification.CONFIRMED
            } else {
                SyncClassification.NEEDS_FAIL_TRANSITION
            }
        }
    }
}

/**
 * [OfflineDownloadService] 内の単一メインスレッド上でキュー同期の 2 フェーズ再読込と
 * 実行中タスクキーを含む通知・waiter 解放を制御する。
 */
internal class ServiceQueueSyncController(
    private val notifier: DownloadSyncWaiterRegistry = OfflineDownloadQueueSyncNotifier,
) {
    private val downloadQueue = ArrayDeque<OfflineDownloadTask>()
    private val currentSyncRequestIds = LinkedHashSet<Long>()
    private val nextSyncRequestIds = LinkedHashSet<Long>()
    private var inFlightBatchIds: List<Long> = emptyList()

    var activeTaskKey: DownloadReservationKey? = null
        private set
    var isSyncReading: Boolean = false
        private set
    var queueSyncJob: Job? = null
        private set

    fun enqueueTask(task: OfflineDownloadTask): Boolean {
        if (task.videoId.isBlank() || task.reservationId.isBlank()) return false
        val beforeSize = downloadQueue.size
        downloadQueue.appendUnqueued(listOf(task), excludeKey = activeTaskKey)
        return downloadQueue.size > beforeSize
    }

    fun takeNextTask(): OfflineDownloadTask? {
        val next = downloadQueue.removeFirstOrNull() ?: return null
        activeTaskKey = DownloadReservationKey(next.videoId, next.reservationId)
        return next
    }

    fun clearActiveTask() {
        activeTaskKey = null
    }

    fun hasActiveSync(): Boolean =
        isSyncReading || queueSyncJob?.isActive == true ||
            currentSyncRequestIds.isNotEmpty() || nextSyncRequestIds.isNotEmpty()

    fun snapshotConfirmedKeys(): Set<DownloadReservationKey> = buildSet {
        activeTaskKey?.let { add(it) }
        downloadQueue.forEach { add(DownloadReservationKey(it.videoId, it.reservationId)) }
    }

    fun requestSync(
        syncRequestId: Long,
        scope: CoroutineScope,
        readTasks: suspend () -> List<OfflineDownloadTask>,
        onTasksReady: () -> Unit,
        onFinishedIdle: () -> Unit,
    ) {
        if (syncRequestId > 0L) {
            if (isSyncReading) {
                nextSyncRequestIds.add(syncRequestId)
            } else {
                currentSyncRequestIds.add(syncRequestId)
            }
        }
        if (queueSyncJob?.isActive == true) {
            return
        }
        queueSyncJob = scope.launch {
            try {
                while (true) {
                    if (nextSyncRequestIds.isNotEmpty()) {
                        currentSyncRequestIds.addAll(nextSyncRequestIds)
                        nextSyncRequestIds.clear()
                    }
                    inFlightBatchIds = currentSyncRequestIds.toList()
                    currentSyncRequestIds.clear()
                    isSyncReading = true

                    val tasksResult = suspendRunCatching { readTasks() }
                    isSyncReading = false

                    tasksResult.onSuccess { tasks ->
                        downloadQueue.appendUnqueued(tasks, excludeKey = activeTaskKey)
                        val confirmedKeys = snapshotConfirmedKeys()
                        inFlightBatchIds.forEach { id -> notifier.notifySuccess(id, confirmedKeys) }
                        inFlightBatchIds = emptyList()
                        onTasksReady()
                    }.onFailure { error ->
                        safeLogW("OfflineDownloadService", "保存キューを読み込めませんでした", error)
                        inFlightBatchIds.forEach { id -> notifier.notifyFailure(id, error) }
                        inFlightBatchIds = emptyList()
                    }

                    if (currentSyncRequestIds.isEmpty() && nextSyncRequestIds.isEmpty()) {
                        break
                    }
                }
            } finally {
                isSyncReading = false
                failAllPendingWaiters(IllegalStateException("保存キュー同期が中断されました"))
                queueSyncJob = null
                onFinishedIdle()
            }
        }
    }

    fun failAllPendingWaiters(error: Throwable) {
        if (inFlightBatchIds.isNotEmpty()) {
            inFlightBatchIds.forEach { id -> notifier.notifyFailure(id, error) }
            inFlightBatchIds = emptyList()
        }
        if (currentSyncRequestIds.isNotEmpty()) {
            currentSyncRequestIds.forEach { id -> notifier.notifyFailure(id, error) }
            currentSyncRequestIds.clear()
        }
        if (nextSyncRequestIds.isNotEmpty()) {
            nextSyncRequestIds.forEach { id -> notifier.notifyFailure(id, error) }
            nextSyncRequestIds.clear()
        }
    }
}
