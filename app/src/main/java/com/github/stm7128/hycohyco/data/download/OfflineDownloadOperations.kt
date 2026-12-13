package com.github.stm7128.hycohyco.data.download

import com.github.stm7128.hycohyco.domain.model.DownloadEnqueueResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext

/** 実行中の書き込みと後始末を、サービスの寿命をまたいで動画 ID ごとに管理する。 */
internal class OfflineDownloadOperations {
    private class Operation {
        var downloadJob: Job? = null
        val finished = CompletableDeferred<Unit>()
    }

    // 実行中の操作はメインで管理し、予約と削除の登録だけを他スレッドとも共有する。
    private val running = mutableMapOf<String, Operation>()
    private val reservationLock = Any()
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
            onStarted = { operation.downloadJob = it },
            onCancelled = onCancelled,
            onFailure = onFailure,
            download = download
        )
    }

    suspend fun cancel(videoId: String, markQueuedFailed: () -> Unit) {
        if (synchronized(reservationLock) { videoId in deleting }) return
        val operation = running[videoId]
        if (operation != null) {
            operation.downloadJob?.cancel()
            return
        }
        withOperation(videoId) { withContext(Dispatchers.IO) { markQueuedFailed() } }
    }

    suspend fun delete(videoId: String, deleteFilesAndRecord: () -> Unit) {
        val deletion = CompletableDeferred<Unit>()
        val previousReservations = synchronized(reservationLock) {
            if (videoId in deleting) return
            deleting[videoId] = deletion
            reserving[videoId]?.toList().orEmpty()
        }
        try {
            running[videoId]?.let { operation ->
                operation.downloadJob?.cancel()
                operation.finished.await()
            }
            previousReservations.forEach { it.await() }
            withContext(Dispatchers.IO) { deleteFilesAndRecord() }
        } finally {
            synchronized(reservationLock) { deleting.remove(videoId) }
            deletion.complete(Unit)
        }
    }

    fun activeAndDeletingVideoIds(): Set<String> {
        val fromLock = synchronized(reservationLock) { deleting.keys + reserving.keys }
        return fromLock + running.keys
    }

    private suspend fun withOperation(videoId: String, block: suspend (Operation) -> Unit) {
        while (true) {
            val deletion = synchronized(reservationLock) { deleting[videoId] }
            val previous = deletion ?: running[videoId]?.finished ?: break
            previous.await()
        }

        val operation = Operation()
        running[videoId] = operation
        try {
            block(operation)
        } finally {
            running.remove(videoId)
            operation.finished.complete(Unit)
        }
    }
}

internal val offlineDownloadOperations = OfflineDownloadOperations()
