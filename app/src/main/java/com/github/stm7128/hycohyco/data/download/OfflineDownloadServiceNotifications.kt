package com.github.stm7128.hycohyco.data.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.DownloadType
import com.github.stm7128.hycohyco.domain.repository.DownloadRepository
import com.github.stm7128.hycohyco.domain.util.suspendRunCatching
import com.github.stm7128.hycohyco.util.safeLogW
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

private const val PROGRESS_UPDATE_INTERVAL_MS = 500L
private const val PROGRESS_UPDATE_STEP_PERCENT = 5
private const val COMPLETE_PERCENT = 100

/** 保存項目ごとに、DB と通知へ進捗を反映するタイミングを決める。 */
internal class OfflineProgressThrottle(startedAtMs: Long) {
    private var lastUpdateMs = startedAtMs
    private var lastPercent = 0

    fun shouldUpdate(percent: Int, nowMs: Long): Boolean {
        if (percent <= lastPercent) return false
        if (percent < COMPLETE_PERCENT &&
            percent - lastPercent < PROGRESS_UPDATE_STEP_PERCENT &&
            nowMs - lastUpdateMs < PROGRESS_UPDATE_INTERVAL_MS
        ) {
            return false
        }
        lastUpdateMs = nowMs
        lastPercent = percent
        return true
    }
}

internal fun createDownloadNotificationChannel(notificationManager: NotificationManager) {
    val channel = NotificationChannel(
        OfflineDownloadService.CHANNEL_ID,
        "オフラインダウンロード",
        NotificationManager.IMPORTANCE_LOW,
    ).apply {
        description = "動画・音声・弾幕のダウンロード進捗通知"
    }
    notificationManager.createNotificationChannel(channel)
}

internal fun buildDownloadProgressNotification(
    context: Context,
    title: String,
    progress: Int,
): Notification = NotificationCompat.Builder(context, OfflineDownloadService.CHANNEL_ID)
    .setContentTitle("動画・弾幕を保存中")
    .setContentText("$title ($progress%)")
    .setSmallIcon(android.R.drawable.stat_sys_download)
    .setProgress(COMPLETE_PERCENT, progress, false)
    .setOngoing(true)
    .setOnlyAlertOnce(true)
    .build()

internal fun showDownloadCompletionNotification(
    context: Context,
    notificationManager: NotificationManager,
    title: String,
) {
    val notification = NotificationCompat.Builder(context, OfflineDownloadService.CHANNEL_ID)
        .setContentTitle("ダウンロード完了")
        .setContentText("$title の保存が完了しました")
        .setSmallIcon(android.R.drawable.stat_sys_download_done)
        .setAutoCancel(true)
        .build()
    notificationManager.notify(System.currentTimeMillis().toInt(), notification)
}

internal fun showDownloadErrorNotification(
    context: Context,
    notificationManager: NotificationManager,
    title: String,
    error: String,
) {
    val notification = NotificationCompat.Builder(context, OfflineDownloadService.CHANNEL_ID)
        .setContentTitle("ダウンロード失敗")
        .setContentText("$title: $error")
        .setSmallIcon(android.R.drawable.stat_notify_error)
        .setAutoCancel(true)
        .build()
    notificationManager.notify(System.currentTimeMillis().toInt(), notification)
}

/** 予約識別子が一致する待機中ダウンロードのみを実行し、進捗・完了・通知更新を原子的遷移に限定する。 */
internal suspend fun executeReservedDownload(
    downloadRepository: DownloadRepository,
    task: OfflineDownloadTask,
    elapsedRealtimeMs: () -> Long,
    onStarted: (title: String) -> Unit,
    onProgressUpdated: (title: String, percent: Int) -> Unit,
    downloadBlock: suspend (DownloadType, accountKey: String, onProgress: (Int) -> Unit) -> OfflineDownloader.DownloadResult,
): String? = withContext(Dispatchers.IO) {
    val item = downloadRepository.getDownload(task.videoId)
        ?.takeIf { it.status == DownloadStatus.QUEUED && it.reservationId == task.reservationId }
        ?: return@withContext null
    if (!downloadRepository.updateStatusIfCurrent(
            videoId = task.videoId,
            expectedStatus = DownloadStatus.QUEUED,
            newStatus = DownloadStatus.DOWNLOADING,
            progressPercent = 0,
            expectedReservationId = task.reservationId,
        )
    ) {
        return@withContext null
    }
    onStarted(item.title)
    val progressThrottle = OfflineProgressThrottle(elapsedRealtimeMs())
    val result = downloadBlock(item.downloadType, item.ownerAccountKey) { percent ->
        if (progressThrottle.shouldUpdate(percent, elapsedRealtimeMs())) {
            val updated = downloadRepository.updateProgressIfCurrent(
                videoId = task.videoId,
                expectedReservationId = task.reservationId,
                progressPercent = percent,
            )
            if (updated) {
                onProgressUpdated(item.title, percent)
            }
        }
    }
    currentCoroutineContext().ensureActive()
    val completed = downloadRepository.markCompletedIfCurrent(
        videoId = task.videoId,
        expectedReservationId = task.reservationId,
        mediaPath = result.mediaFilePath,
        commentsPath = result.commentsFilePath,
        thumbnailPath = result.thumbnailFilePath,
        mediaSize = result.mediaSizeBytes,
        commentsSize = result.commentsSizeBytes,
    )
    if (completed) item.title + if (result.commentsAvailable) "" else "（コメント未保存）" else null
}

/** 予約識別子が一致する未完了レコードに限り、途中ファイル削除と失敗記録を行い通知用 DB タイトルを返す。 */
internal suspend fun recordReservedDownloadFailure(
    downloadRepository: DownloadRepository,
    deleteDownloadedFiles: (String) -> Unit,
    task: OfflineDownloadTask,
    message: String,
    notify: Boolean,
): String? = withContext(Dispatchers.IO) {
    val current = suspendRunCatching { downloadRepository.getDownload(task.videoId) }.getOrElse {
        safeLogW("OfflineDownloadService", "保存失敗の記録に必要な状態を読み込めませんでした", it)
        return@withContext null
    } ?: return@withContext null
    if (current.reservationId != task.reservationId) {
        return@withContext null
    }
    if (current.status == DownloadStatus.DOWNLOADING) {
        deleteDownloadedFiles(task.videoId)
    }
    if (current.status != DownloadStatus.QUEUED && current.status != DownloadStatus.DOWNLOADING) {
        return@withContext null
    }
    val updated = try {
        downloadRepository.updateStatusIfCurrent(
            videoId = task.videoId,
            expectedStatus = current.status,
            newStatus = DownloadStatus.FAILED,
            errorMessage = message,
            expectedReservationId = task.reservationId,
        )
    } catch (ce: CancellationException) {
        throw ce
    } catch (e: Exception) {
        safeLogW("OfflineDownloadService", "保存失敗の記録に失敗しました", e)
        false
    }
    if (updated && notify) current.title else null
}
