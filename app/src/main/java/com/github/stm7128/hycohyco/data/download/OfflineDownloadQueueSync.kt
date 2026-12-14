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

/** 動画 ID と予約 ID の組を識別する予約キー。 */
internal data class DownloadReservationKey(
    val videoId: String,
    val reservationId: String,
)

internal data class OfflineDownloadTask(
    val videoId: String,
    val title: String,
    val reservationId: String,
)

/** `ACTION_START_DOWNLOAD` Intent の必須属性を検証し、空・空白の予約識別子や動画 ID を拒否する。 */
internal fun parseStartDownloadTask(
    action: String?,
    videoId: String?,
    reservationId: String?,
    title: String?,
): OfflineDownloadTask? {
    if (action != OfflineDownloadService.ACTION_START_DOWNLOAD) return null
    val safeVideoId = videoId?.takeIf { it.isNotBlank() } ?: return null
    val safeReservationId = reservationId?.takeIf { it.isNotBlank() } ?: return null
    return OfflineDownloadTask(safeVideoId, title ?: safeVideoId, safeReservationId)
}

internal fun requestQueuedDownloadSync(context: Context, syncRequestId: Long) {
    val intent = Intent(context, OfflineDownloadService::class.java)
        .setAction(OfflineDownloadService.ACTION_SYNC_QUEUED)
        .putExtra(OfflineDownloadService.EXTRA_SYNC_REQUEST_ID, syncRequestId)
    context.startForegroundService(intent)
}

/** 同期要求待機ハンドルへの通知インターフェース。 */
internal interface DownloadSyncWaiterRegistry {
    fun notifySuccess(requestId: Long, queuedKeys: Set<DownloadReservationKey>)
    fun notifyFailure(requestId: Long, error: Throwable)
}

/**
 * [OfflineDownloadService] からのキュー反映完了/失敗通知を要求 ID ごとに待ち受ける軽量ブリッジ。
 */
internal object OfflineDownloadQueueSyncNotifier : DownloadSyncWaiterRegistry {
    private val lock = Any()
    private val nextRequestId = AtomicLong(1L)
    private val waiters = LinkedHashMap<Long, CompletableDeferred<Result<Set<DownloadReservationKey>>>>()

    fun prepareWaiter(): Pair<Long, CompletableDeferred<Result<Set<DownloadReservationKey>>>> = synchronized(lock) {
        val requestId = nextRequestId.getAndIncrement()
        val waiter = CompletableDeferred<Result<Set<DownloadReservationKey>>>()
        waiters[requestId] = waiter
        requestId to waiter
    }

    fun clearWaiter(requestId: Long, target: CompletableDeferred<Result<Set<DownloadReservationKey>>>) {
        synchronized(lock) {
            if (waiters[requestId] === target) {
                waiters.remove(requestId)
            }
        }
        target.cancel()
    }

    override fun notifySuccess(requestId: Long, queuedKeys: Set<DownloadReservationKey>) {
        val pending = synchronized(lock) { waiters.remove(requestId) } ?: return
        pending.complete(Result.success(queuedKeys))
    }

    override fun notifyFailure(requestId: Long, error: Throwable) {
        val pending = synchronized(lock) { waiters.remove(requestId) } ?: return
        pending.complete(Result.failure(error))
    }

    suspend fun awaitSync(
        requestId: Long,
        waitHandle: CompletableDeferred<Result<Set<DownloadReservationKey>>>,
        timeoutMs: Long = DEFAULT_SYNC_TIMEOUT_MS,
    ): Result<Set<DownloadReservationKey>> {
        val result = withTimeoutOrNull(timeoutMs) { waitHandle.await() }
        if (result != null) return result
        clearWaiter(requestId, waitHandle)
        return Result.failure(IllegalStateException("保存キュー同期の確認がタイムアウトしました"))
    }

    private const val DEFAULT_SYNC_TIMEOUT_MS = 5_000L
}

internal suspend fun DownloadRepository.readQueuedDownloadTasks(): List<OfflineDownloadTask> = withContext(Dispatchers.IO) {
    getAllDownloads().first()
        .filter { it.status == DownloadStatus.QUEUED && it.reservationId.isNotBlank() }
        .sortedBy { it.createdAt }
        .map { OfflineDownloadTask(it.videoId, it.title, it.reservationId) }
}

/**
 * 待機中かつ予約識別子（指定時）が一致する場合だけ失敗へ原子的に遷移させ、
 * 別予約・進行中・完了済み・レコード不在なら false を返す。
 */
internal fun DownloadRepository.markQueuedDownloadFailed(
    videoId: String,
    message: String,
    expectedReservationId: String? = null,
): Boolean {
    if (expectedReservationId != null && expectedReservationId.isBlank()) return false
    return updateStatusIfCurrent(
        videoId = videoId,
        expectedStatus = DownloadStatus.QUEUED,
        newStatus = DownloadStatus.FAILED,
        errorMessage = message,
        expectedReservationId = expectedReservationId,
    )
}

/** 待機中・実行中の `(videoId, reservationId)` キーを除き、空の予約識別子を拒否して追加する。 */
internal fun ArrayDeque<OfflineDownloadTask>.appendUnqueued(
    candidates: List<OfflineDownloadTask>,
    excludeKey: DownloadReservationKey? = null,
) {
    val scheduledKeys = mapTo(HashSet()) { DownloadReservationKey(it.videoId, it.reservationId) }
    if (excludeKey != null) {
        scheduledKeys += excludeKey
    }
    for (candidate in candidates) {
        if (candidate.videoId.isBlank() || candidate.reservationId.isBlank()) continue
        val key = DownloadReservationKey(candidate.videoId, candidate.reservationId)
        if (scheduledKeys.add(key)) {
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
