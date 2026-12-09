package com.github.stm7128.hycohyco.data.download

import android.content.Context
import android.content.Intent
import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.DownloadType
import com.github.stm7128.hycohyco.domain.repository.DownloadRepository
import kotlinx.coroutines.CancellationException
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

internal data class OfflineDownloadTask(
    val videoId: String,
    val title: String,
    val downloadType: DownloadType,
    var isCancelled: Boolean = false
)

internal fun requestQueuedDownloadSync(context: Context) {
    val intent = Intent(context, OfflineDownloadService::class.java).setAction(OfflineDownloadService.ACTION_SYNC_QUEUED)
    context.startForegroundService(intent)
}

internal suspend fun DownloadRepository.readQueuedDownloadTasks(): List<OfflineDownloadTask> = withContext(Dispatchers.IO) {
    getAllDownloads().first()
        .filter { it.status == DownloadStatus.QUEUED }
        .sortedBy { it.createdAt }
        .map { OfflineDownloadTask(it.videoId, it.title, it.downloadType) }
}

internal fun DownloadRepository.markQueuedDownloadFailed(videoId: String, message: String) {
    if (getDownload(videoId)?.status == DownloadStatus.QUEUED) {
        updateStatus(videoId, DownloadStatus.FAILED, errorMessage = message)
    }
}

/** サービスが保持する待機中・実行中の ID を除いて、DB 予約済みの項目を追加する。 */
internal fun ArrayDeque<OfflineDownloadTask>.appendUnqueued(
    candidates: List<OfflineDownloadTask>,
    currentVideoId: String?,
    cancelledIds: Set<String> = emptySet()
) {
    val scheduledIds = mapTo(HashSet()) { it.videoId }
    if (currentVideoId != null) scheduledIds.add(currentVideoId)
    for (candidate in candidates) {
        if (scheduledIds.add(candidate.videoId)) {
            addLast(candidate.copy(isCancelled = candidate.videoId in cancelledIds))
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
