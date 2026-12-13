package com.github.stm7128.hycohyco.data.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.repository.DownloadRepository
import com.github.stm7128.hycohyco.domain.util.suspendRunCatching
import com.github.stm7128.hycohyco.util.safeLogW
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject

private const val PROGRESS_UPDATE_INTERVAL_MS = 500L
private const val PROGRESS_UPDATE_STEP_PERCENT = 5
private const val COMPLETE_PERCENT = 100

/**
 * バックグラウンドで動画・音声・弾幕のダウンロードを実行・通知する Foreground Service
 */
class OfflineDownloadService : Service() {

    private val downloadRepository: DownloadRepository by inject()
    private val offlineDownloader: OfflineDownloader by inject()

    private val serviceJob = SupervisorJob()
    // キューと実行中の項目は、サービスへの操作と同じメインスレッドで管理する。
    private val serviceScope = CoroutineScope(Dispatchers.Main + serviceJob)

    private val downloadQueue = ArrayDeque<OfflineDownloadTask>()
    private var queueWorkerJob: Job? = null
    private var queueSyncJob: Job? = null

    private lateinit var notificationManager: NotificationManager

    companion object {
        const val CHANNEL_ID = "hyco_download_channel"
        const val NOTIFICATION_ID = 4001

        const val ACTION_START_DOWNLOAD = "com.github.stm7128.hycohyco.action.START_DOWNLOAD"
        const val ACTION_SYNC_QUEUED = "com.github.stm7128.hycohyco.action.SYNC_QUEUED"

        const val EXTRA_VIDEO_ID = "extra_video_id"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_SYNC_REQUEST_ID = "extra_sync_request_id"
        fun startDownload(context: Context, videoId: String, title: String) {
            val intent = Intent(context, OfflineDownloadService::class.java).apply {
                action = ACTION_START_DOWNLOAD
                putExtra(EXTRA_VIDEO_ID, videoId)
                putExtra(EXTRA_TITLE, title)
            }
            context.startForegroundService(intent)
        }

        internal suspend fun cancelDownload(downloadRepository: DownloadRepository, videoId: String) {
            offlineDownloadOperations.cancel(videoId) {
                downloadRepository.markQueuedDownloadFailed(videoId, "ユーザーにより中止")
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        createNotificationChannel()
    }

    private fun startQueueWorker() {
        queueWorkerJob = serviceScope.launch {
            while (true) {
                val task = downloadQueue.removeFirstOrNull() ?: break
                offlineDownloadOperations.runTask(
                    videoId = task.videoId,
                    onCancelled = { recordFailure(task, "中断されました", notify = false) },
                    onFailure = { recordFailure(task, it.localizedMessage ?: "ダウンロードエラー", notify = true) },
                    download = { executeDownload(task.videoId) }
                )
            }
            if (queueSyncJob?.isActive != true) stopForegroundAndSelf()
        }
    }

    private suspend fun executeDownload(videoId: String) {
        val completedTitle = withContext(Dispatchers.IO) {
            val item = downloadRepository.getDownload(videoId)
                ?.takeIf { it.status == DownloadStatus.QUEUED } ?: return@withContext null
            if (!downloadRepository.updateStatusIfCurrent(videoId, DownloadStatus.QUEUED, DownloadStatus.DOWNLOADING, 0, expectedReservationId = item.reservationId)) {
                return@withContext null
            }
            notificationManager.notify(NOTIFICATION_ID, buildNotification(item.title, 0))
            val progressThrottle = OfflineProgressThrottle(SystemClock.elapsedRealtime())
            val result = offlineDownloader.downloadVideo(
                videoId = videoId,
                downloadType = item.downloadType,
                expectedAccountKey = item.ownerAccountKey,
                onProgress = { percent ->
                    if (progressThrottle.shouldUpdate(percent, SystemClock.elapsedRealtime())) {
                        downloadRepository.updateProgress(videoId, percent)
                        notificationManager.notify(NOTIFICATION_ID, buildNotification(item.title, percent))
                    }
                }
            )
            currentCoroutineContext().ensureActive()
            downloadRepository.markCompleted(
                videoId = videoId,
                mediaPath = result.mediaFilePath,
                commentsPath = result.commentsFilePath,
                thumbnailPath = result.thumbnailFilePath,
                mediaSize = result.mediaSizeBytes,
                commentsSize = result.commentsSizeBytes
            )
            item.title
        }
        if (completedTitle != null) reportSideEffect("完了通知") { showCompletionNotification(completedTitle) }
    }

    private suspend fun recordFailure(task: OfflineDownloadTask, message: String, notify: Boolean) {
        val recorded = withContext(Dispatchers.IO) {
            val status = suspendRunCatching { downloadRepository.getDownload(task.videoId)?.status }.getOrElse {
                safeLogW("OfflineDownloadService", "保存失敗の記録に必要な状態を読み込めませんでした", it)
                return@withContext false
            }
            if (status == DownloadStatus.DOWNLOADING) {
                reportSideEffect("不完全な保存ファイルの削除") { offlineDownloader.deleteDownloadedFiles(task.videoId) }
            }
            val incomplete = status == DownloadStatus.QUEUED || status == DownloadStatus.DOWNLOADING
            if (incomplete) recordFailedStatus(task.videoId, message)
            incomplete
        }
        if (recorded && notify) reportSideEffect("失敗通知") { showErrorNotification(task.title, message) }
    }

    private fun recordFailedStatus(videoId: String, message: String) {
        reportSideEffect("保存失敗の記録") {
            downloadRepository.updateStatus(videoId, DownloadStatus.FAILED, errorMessage = message)
        }
    }

    private inline fun reportSideEffect(operation: String, block: () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            safeLogW("OfflineDownloadService", "${operation}に失敗しました", e)
        }
    }
    private fun syncQueue(syncRequestId: Long) {
        if (queueWorkerJob?.isActive != true) startForegroundNotification("保存キューを準備中", 0)
        queueSyncJob?.cancel()
        queueSyncJob = serviceScope.launch {
            suspendRunCatching { downloadRepository.readQueuedDownloadTasks() }
                .onSuccess { tasks ->
                    downloadQueue.appendUnqueued(tasks)
                    if (syncRequestId > 0L) {
                        OfflineDownloadQueueSyncNotifier.notifySuccess(
                            syncRequestId,
                            downloadQueue.mapTo(HashSet()) { it.videoId },
                        )
                    }
                    if (queueWorkerJob?.isActive != true) startQueueWorker()
                }
                .onFailure { error ->
                    safeLogW("OfflineDownloadService", "保存キューを読み込めませんでした", error)
                    if (syncRequestId > 0L) {
                        OfflineDownloadQueueSyncNotifier.notifyFailure(syncRequestId, error)
                    }
                    if (queueWorkerJob?.isActive != true) stopForegroundAndSelf()
                }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_SYNC_QUEUED) {
            val syncRequestId = intent.getLongExtra(EXTRA_SYNC_REQUEST_ID, -1L)
            syncQueue(syncRequestId)
            return START_NOT_STICKY
        }
        val videoId = intent?.getStringExtra(EXTRA_VIDEO_ID) ?: return START_NOT_STICKY

        if (action == ACTION_START_DOWNLOAD) {
            val title = intent.getStringExtra(EXTRA_TITLE) ?: videoId
            startForegroundNotification(title, 0)
            downloadQueue.appendUnqueued(listOf(OfflineDownloadTask(videoId, title)))
            if (queueWorkerJob?.isActive != true) startQueueWorker()
        }

        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        super.onTimeout(startId, fgsType)
        queueSyncJob?.cancel()
        queueWorkerJob?.cancel()
        stopForegroundAndSelf()
    }

    private fun startForegroundNotification(title: String, progress: Int) {
        val notification = buildNotification(title, progress)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(title: String, progress: Int): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("動画・弾幕を保存中")
            .setContentText("$title ($progress%)")
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setProgress(COMPLETE_PERCENT, progress, false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun showCompletionNotification(title: String) {
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("ダウンロード完了")
            .setContentText("$title の保存が完了しました")
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setAutoCancel(true)
            .build()
        notificationManager.notify(System.currentTimeMillis().toInt(), notification)
    }

    private fun showErrorNotification(title: String, error: String) {
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("ダウンロード失敗")
            .setContentText("$title: $error")
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setAutoCancel(true)
            .build()
        notificationManager.notify(System.currentTimeMillis().toInt(), notification)
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "オフラインダウンロード",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "動画・音声・弾幕のダウンロード進捗通知"
        }
        notificationManager.createNotificationChannel(channel)
    }

    private fun stopForegroundAndSelf() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceJob.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}

/** 保存項目ごとに、DB と通知へ進捗を反映するタイミングを決める。 */
internal class OfflineProgressThrottle(startedAtMs: Long) {
    private var lastUpdateMs = startedAtMs
    private var lastPercent = 0

    fun shouldUpdate(percent: Int, nowMs: Long): Boolean {
        if (percent <= lastPercent) return false
        if (percent < COMPLETE_PERCENT &&
            percent - lastPercent < PROGRESS_UPDATE_STEP_PERCENT &&
            nowMs - lastUpdateMs < PROGRESS_UPDATE_INTERVAL_MS
        ) return false

        lastUpdateMs = nowMs
        lastPercent = percent
        return true
    }
}
