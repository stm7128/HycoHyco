package com.github.stm7128.hycohyco.data.download

import android.content.Context
import android.content.Intent
import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.repository.DownloadRepository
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
    val title: String
)

internal fun requestQueuedDownloadSync(context: Context) {
    val intent = Intent(context, OfflineDownloadService::class.java).setAction(OfflineDownloadService.ACTION_SYNC_QUEUED)
    context.startForegroundService(intent)
}

/**
 * [OfflineDownloadService.syncQueue] からのキュー反映完了/失敗通知を待ち受ける軽量ブリッジ。
 */
internal object OfflineDownloadQueueSyncNotifier {
    private val lock = Any()
    private val waiters = LinkedHashSet<CompletableDeferred<Result<Set<String>>>>()

    fun prepareWaiter(): CompletableDeferred<Result<Set<String>>> = synchronized(lock) {
        CompletableDeferred<Result<Set<String>>>().also { waiters.add(it) }
    }

    fun clearWaiter(target: CompletableDeferred<Result<Set<String>>>) {
        synchronized(lock) {
            waiters.remove(target)
        }
        target.cancel()
    }

    fun notifySuccess(queuedIds: Set<String>) {
        val pending = synchronized(lock) {
            waiters.toList().also { waiters.clear() }
        }
        val result = Result.success(queuedIds)
        pending.forEach { it.complete(result) }
    }

    fun notifyFailure(error: Throwable) {
        val pending = synchronized(lock) {
            waiters.toList().also { waiters.clear() }
        }
        val result = Result.failure<Set<String>>(error)
        pending.forEach { it.complete(result) }
    }

    suspend fun awaitSync(
        waitHandle: CompletableDeferred<Result<Set<String>>>,
        timeoutMs: Long = 5_000L,
    ): Result<Set<String>> {
        val result = withTimeoutOrNull(timeoutMs) { waitHandle.await() }
        if (result != null) return result
        clearWaiter(waitHandle)
        return Result.failure(IllegalStateException("保存キュー同期の確認がタイムアウトしました"))
    }
}

internal suspend fun DownloadRepository.readQueuedDownloadTasks(): List<OfflineDownloadTask> = withContext(Dispatchers.IO) {
    getAllDownloads().first()
        .filter { it.status == DownloadStatus.QUEUED }
        .sortedBy { it.createdAt }
        .map { OfflineDownloadTask(it.videoId, it.title) }
}

internal fun DownloadRepository.markQueuedDownloadFailed(videoId: String, message: String) {
    if (getDownload(videoId)?.status == DownloadStatus.QUEUED) {
        updateStatus(videoId, DownloadStatus.FAILED, errorMessage = message)
    }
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
