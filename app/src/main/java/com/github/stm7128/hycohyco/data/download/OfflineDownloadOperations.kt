package com.github.stm7128.hycohyco.data.download

import com.github.stm7128.hycohyco.domain.model.DownloadDeleteOutcome
import com.github.stm7128.hycohyco.domain.model.DownloadEnqueueResult
import com.github.stm7128.hycohyco.util.safeLogW
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext

/** 実行中の書き込みと後始末・削除・起動時復旧を動画 ID ごとに調停する。 */
internal class OfflineDownloadOperations {
    private class Operation {
        var downloadJob: Job? = null
        var cancelRequested: Boolean = false
        val finished = CompletableDeferred<Unit>()
    }

    private val reservationLock = Any()
    private val running = mutableMapOf<String, Operation>()
    private val reserving = mutableMapOf<String, MutableSet<CompletableDeferred<Unit>>>()
    private val deleting = mutableMapOf<String, CompletableDeferred<Unit>>()

    fun reserve(videoId: String, reserveDownload: () -> DownloadEnqueueResult): DownloadEnqueueResult {
        val reservation = CompletableDeferred<Unit>()
        synchronized(reservationLock) {
            if (videoId in deleting) return DownloadEnqueueResult.DeletingInProgress
            reserving.getOrPut(videoId) { mutableSetOf() }.add(reservation)
        }
        try {
            return reserveDownload()
        } finally {
            synchronized(reservationLock) {
                val pending = reserving.getValue(videoId)
                pending.remove(reservation)
                if (pending.isEmpty()) reserving.remove(videoId)
            }
            reservation.complete(Unit)
        }
    }

    suspend fun runTask(
        videoId: String,
        onCancelled: suspend () -> Unit,
        onFailure: suspend (Exception) -> Unit,
        download: suspend () -> Unit
    ) = withOperation(videoId) { operation ->
        runOfflineDownloadTask(
            onStarted = { job ->
                val shouldCancel = synchronized(reservationLock) {
                    operation.downloadJob = job
                    operation.cancelRequested
                }
                if (shouldCancel) job.cancel()
            },
            onCancelled = onCancelled,
            onFailure = onFailure,
            download = download
        )
    }

    suspend fun cancel(videoId: String, markQueuedFailed: () -> Unit) {
        val activeJob = synchronized(reservationLock) {
            if (videoId in deleting) return
            running[videoId]?.let { op ->
                op.cancelRequested = true
                op.downloadJob
            }
        }
        if (activeJob != null) {
            activeJob.cancel()
            return
        }
        if (synchronized(reservationLock) { videoId in running }) {
            return
        }
        withOperation(videoId) { withContext(Dispatchers.IO) { markQueuedFailed() } }
    }

    suspend fun recover(videoId: String, block: suspend () -> Unit) {
        withOperation(videoId) {
            withContext(Dispatchers.IO) { block() }
        }
    }

    /**
     * 動画 ID 排他と予約 ID 一致確認の下で安全に削除を実行する（ロック保持中は I/O・suspend を行わない）。
     *
     * 1. 削除中フラグ設定 → 2. 先行予約待機 → 3. 対象 `reservationId` 一致確認 →
     * 4. Worker キャンセル待機 → 5. ファイル削除 → 6. 条件付き DB 削除 → 7. finally 解除
     */
    suspend fun delete(
        videoId: String,
        shouldProceedDelete: () -> Boolean,
        deleteFilesAndRecord: () -> Int,
    ): DownloadDeleteOutcome {
        val deletion = CompletableDeferred<Unit>()
        val previousReservations: List<CompletableDeferred<Unit>>
        synchronized(reservationLock) {
            if (videoId in deleting) return DownloadDeleteOutcome.ALREADY_DELETING
            deleting[videoId] = deletion
            previousReservations = reserving[videoId]?.toList().orEmpty()
        }
        try {
            previousReservations.forEach { it.await() }

            val shouldProceed = try {
                withContext(Dispatchers.IO) { shouldProceedDelete() }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                safeLogW("OfflineDownloadOps", "削除対象の予約確認に失敗しました: $videoId", e)
                return DownloadDeleteOutcome.FAILED
            }
            if (!shouldProceed) {
                return DownloadDeleteOutcome.OBSOLETE
            }

            val activeOperation = synchronized(reservationLock) {
                running[videoId]?.also { it.cancelRequested = true }
            }
            activeOperation?.let { operation ->
                operation.downloadJob?.cancel()
                operation.finished.await()
            }

            return try {
                val deletedRows = withContext(Dispatchers.IO) { deleteFilesAndRecord() }
                if (deletedRows > 0) DownloadDeleteOutcome.DELETED else DownloadDeleteOutcome.OBSOLETE
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                safeLogW("OfflineDownloadOps", "ダウンロードの削除に失敗しました: $videoId", e)
                DownloadDeleteOutcome.FAILED
            }
        } finally {
            synchronized(reservationLock) { deleting.remove(videoId) }
            deletion.complete(Unit)
        }
    }

    fun activeAndDeletingVideoIds(): Set<String> = synchronized(reservationLock) {
        deleting.keys + reserving.keys + running.keys
    }

    private suspend fun withOperation(videoId: String, block: suspend (Operation) -> Unit) {
        lateinit var operation: Operation
        while (true) {
            val blocker = synchronized(reservationLock) {
                val existing = deleting[videoId] ?: running[videoId]?.finished
                if (existing != null) {
                    existing
                } else {
                    operation = Operation()
                    running[videoId] = operation
                    null
                }
            }
            if (blocker == null) break
            blocker.await()
        }
        try {
            block(operation)
        } finally {
            synchronized(reservationLock) {
                if (running[videoId] === operation) {
                    running.remove(videoId)
                }
            }
            operation.finished.complete(Unit)
        }
    }
}

internal val offlineDownloadOperations = OfflineDownloadOperations()
