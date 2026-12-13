package com.github.stm7128.hycohyco.data.download

import android.content.Context
import android.content.Intent
import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.repository.DownloadRepository
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal data class OfflineDownloadTask(
    val videoId: String,
    val title: String,
    val reservationId: String = "",
)

internal fun requestQueuedDownloadSync(context: Context, syncRequestId: Long) {
    val intent = Intent(context, OfflineDownloadService::class.java)
        .setAction(OfflineDownloadService.ACTION_SYNC_QUEUED)
        .putExtra(OfflineDownloadService.EXTRA_SYNC_REQUEST_ID, syncRequestId)
    context.startForegroundService(intent)
}

/**
 * [OfflineDownloadService.syncQueue] からのキュー反映完了/失敗通知を要求 ID ごとに待ち受ける軽量ブリッジ。
 */
internal object OfflineDownloadQueueSyncNotifier {
    private val lock = Any()
    private val nextRequestId = AtomicLong(1L)
    private val waiters = LinkedHashMap<Long, CompletableDeferred<Result<Set<String>>>>()

    fun prepareWaiter(): Pair<Long, CompletableDeferred<Result<Set<String>>>> = synchronized(lock) {
        val requestId = nextRequestId.getAndIncrement()
        val waiter = CompletableDeferred<Result<Set<String>>>()
        waiters[requestId] = waiter
        requestId to waiter
    }

    fun clearWaiter(requestId: Long, target: CompletableDeferred<Result<Set<String>>>) {
        synchronized(lock) {
            if (waiters[requestId] === target) {
                waiters.remove(requestId)
            }
        }
        target.cancel()
    }

    fun notifySuccess(requestId: Long, queuedIds: Set<String>) {
        val pending = synchronized(lock) { waiters.remove(requestId) } ?: return
        pending.complete(Result.success(queuedIds))
    }

    fun notifyFailure(requestId: Long, error: Throwable) {
        val pending = synchronized(lock) { waiters.remove(requestId) } ?: return
        pending.complete(Result.failure(error))
    }

    suspend fun awaitSync(
        requestId: Long,
        waitHandle: CompletableDeferred<Result<Set<String>>>,
        timeoutMs: Long = 5_000L,
    ): Result<Set<String>> {
        val result = withTimeoutOrNull(timeoutMs) { waitHandle.await() }
        if (result != null) return result
        clearWaiter(requestId, waitHandle)
        return Result.failure(IllegalStateException("保存キュー同期の確認がタイムアウトしました"))
    }
}

internal suspend fun DownloadRepository.readQueuedDownloadTasks(): List<OfflineDownloadTask> = withContext(Dispatchers.IO) {
    getAllDownloads().first()
        .filter { it.status == DownloadStatus.QUEUED }
        .sortedBy { it.createdAt }
        .map { OfflineDownloadTask(it.videoId, it.title, it.reservationId) }
}

/** 待機中かつ予約識別子が一致する場合だけ失敗へ原子的に遷移させ、別予約・進行中・完了済みなら false を返す。 */
internal fun DownloadRepository.markQueuedDownloadFailed(
    videoId: String,
    message: String,
    expectedReservationId: String? = null,
): Boolean {
    if (updateStatusIfCurrent(videoId, DownloadStatus.QUEUED, DownloadStatus.FAILED, errorMessage = message, expectedReservationId = expectedReservationId)) {
        return true
    }
    val latest = getDownload(videoId) ?: return false
    if (expectedReservationId != null && latest.reservationId != expectedReservationId) return false
    return latest.status != DownloadStatus.DOWNLOADING && latest.status != DownloadStatus.COMPLETED
}

/** 待機中の ID を除いて追加し、実行の可否は取り出し時の DB 状態で判断する。 */
internal fun ArrayDeque<OfflineDownloadTask>.appendUnqueued(candidates: List<OfflineDownloadTask>) {
    val scheduledIds = mapTo(HashSet()) { it.videoId }
    for (candidate in candidates) {
        if (scheduledIds.add(candidate.videoId)) {
            addLast(candidate)
        }
    }
}

/** 項目の失敗を呼び出し側で処理し、項目単独のキャンセルと親のキャンセルを区別する。 */
internal suspend fun runOfflineDownloadTask(
    onStarted: (Job) -> Unit,
    onCancelled: suspend () -> Unit,
    onFailure: suspend (Exception) -> Unit,
    download: suspend () -> Unit
): Unit = supervisorScope {
    val task = async(start = CoroutineStart.LAZY) { download() }
    onStarted(task)
    try {
        task.await()
    } catch (_: CancellationException) {
        withContext(NonCancellable) {
            task.join()
            onCancelled()
        }
        currentCoroutineContext().ensureActive()
    } catch (e: Exception) {
        withContext(NonCancellable) { onFailure(e) }
        currentCoroutineContext().ensureActive()
    }
}
