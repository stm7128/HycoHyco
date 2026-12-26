package com.github.stm7128.hycohyco.data.download

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import com.github.stm7128.hycohyco.domain.repository.DownloadRepository
import com.github.stm7128.hycohyco.util.safeLogW
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

/**
 * バックグラウンドで動画・音声・弾幕のダウンロードを実行・通知する Foreground Service
 */
class OfflineDownloadService : Service() {

    private val downloadRepository: DownloadRepository by inject()
    private val offlineDownloader: OfflineDownloader by inject()

    private val serviceJob = SupervisorJob()
    // キューと実行中の項目は、サービスへの操作と同じメインスレッドで管理する。
    private val serviceScope = CoroutineScope(Dispatchers.Main + serviceJob)
    private val syncController = ServiceQueueSyncController()
    private var queueWorkerJob: Job? = null
    private var lastStartId: Int? = null

    private lateinit var notificationManager: NotificationManager

    companion object {
        const val CHANNEL_ID = "hyco_download_channel"
        const val NOTIFICATION_ID = 4001

        const val ACTION_START_DOWNLOAD = "com.github.stm7128.hycohyco.action.START_DOWNLOAD"
        const val ACTION_SYNC_QUEUED = "com.github.stm7128.hycohyco.action.SYNC_QUEUED"

        const val EXTRA_VIDEO_ID = "extra_video_id"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_RESERVATION_ID = "extra_reservation_id"
        const val EXTRA_SYNC_REQUEST_ID = "extra_sync_request_id"

        fun startDownload(context: Context, videoId: String, title: String, reservationId: String) {
            val intent = Intent(context, OfflineDownloadService::class.java).apply {
                action = ACTION_START_DOWNLOAD
                putExtra(EXTRA_VIDEO_ID, videoId)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_RESERVATION_ID, reservationId)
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
        createDownloadNotificationChannel(notificationManager)
    }

    private fun startQueueWorker() {
        if (queueWorkerJob?.isActive == true) return
        queueWorkerJob = serviceScope.launch {
            while (true) {
                val task = syncController.takeNextTask() ?: break
                try {
                    offlineDownloadOperations.runTask(
                        videoId = task.videoId,
                        onCancelled = { recordFailure(task, "中断されました", notify = false) },
                        onFailure = { recordFailure(task, it.localizedMessage ?: "ダウンロードエラー", notify = true) },
                        download = { executeDownload(task) },
                    )
                } finally {
                    syncController.clearActiveTask()
                }
            }
            if (!syncController.hasActiveSync()) stopForegroundAndSelf()
        }
    }

    private suspend fun executeDownload(task: OfflineDownloadTask) {
        val completedTitle = executeReservedDownload(
            downloadRepository = downloadRepository,
            task = task,
            elapsedRealtimeMs = { SystemClock.elapsedRealtime() },
            onStarted = { title ->
                notificationManager.notify(
                    NOTIFICATION_ID,
                    buildDownloadProgressNotification(this@OfflineDownloadService, title, 0),
                )
            },
            onProgressUpdated = { title, percent ->
                notificationManager.notify(
                    NOTIFICATION_ID,
                    buildDownloadProgressNotification(this@OfflineDownloadService, title, percent),
                )
            },
            downloadBlock = { downloadType, accountKey, onProgress ->
                offlineDownloader.downloadVideo(
                    videoId = task.videoId,
                    downloadType = downloadType,
                    expectedAccountKey = accountKey,
                    onProgress = onProgress,
                )
            },
        )
        if (completedTitle != null) {
            reportSideEffect("完了通知") {
                showDownloadCompletionNotification(this, notificationManager, completedTitle)
            }
        }
    }

    private suspend fun recordFailure(task: OfflineDownloadTask, message: String, notify: Boolean) {
        val failedTitle = recordReservedDownloadFailure(
            downloadRepository = downloadRepository,
            deleteDownloadedFiles = { videoId ->
                reportSideEffect("不完全な保存ファイルの削除") { offlineDownloader.deleteDownloadedFiles(videoId) }
            },
            task = task,
            message = message,
            notify = notify,
        )
        if (failedTitle != null) {
            reportSideEffect("失敗通知") {
                showDownloadErrorNotification(this, notificationManager, failedTitle, message)
            }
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
        if (queueWorkerJob?.isActive != true && syncController.activeTaskKey == null) {
            startForegroundNotification("保存キューを準備中", 0)
        }
        syncController.requestSync(
            syncRequestId = syncRequestId,
            scope = serviceScope,
            readTasks = { downloadRepository.readQueuedDownloadTasks() },
            onTasksReady = {
                if (queueWorkerJob?.isActive != true) startQueueWorker()
            },
            onFinishedIdle = {
                if (queueWorkerJob?.isActive != true && syncController.activeTaskKey == null) {
                    stopForegroundAndSelf()
                }
            },
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        val action = intent?.action ?: return START_NOT_STICKY
        if (action == ACTION_SYNC_QUEUED) {
            val syncRequestId = intent.getLongExtra(EXTRA_SYNC_REQUEST_ID, -1L)
            syncQueue(syncRequestId)
            return START_NOT_STICKY
        }
        if (action == ACTION_START_DOWNLOAD) {
            val task = parseStartDownloadTask(
                action = action,
                videoId = intent.getStringExtra(EXTRA_VIDEO_ID),
                reservationId = intent.getStringExtra(EXTRA_RESERVATION_ID),
                title = intent.getStringExtra(EXTRA_TITLE),
            ) ?: return START_NOT_STICKY
            if (queueWorkerJob?.isActive != true && syncController.activeTaskKey == null) {
                startForegroundNotification("保存キューを準備中", 0)
            }
            syncController.enqueueTask(task)
            if (queueWorkerJob?.isActive != true) startQueueWorker()
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        super.onTimeout(startId, fgsType)
        syncController.failAllPendingWaiters(IllegalStateException("保存サービスがタイムアウトしました"))
        syncController.queueSyncJob?.cancel()
        queueWorkerJob?.cancel()
        stopForegroundAndSelf(forceStop = true)
    }

    private fun startForegroundNotification(title: String, progress: Int) {
        val notification = buildDownloadProgressNotification(this, title, progress)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun stopForegroundAndSelf(forceStop: Boolean = false) {
        val startId = lastStartId
        if (forceStop || startId == null) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        // 新規 startForegroundService() の startId が到達済みの場合は誤停止しない
        if (stopSelfResult(startId)) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        }
    }

    override fun onDestroy() {
        syncController.failAllPendingWaiters(IllegalStateException("保存サービスが停止されました"))
        serviceJob.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
