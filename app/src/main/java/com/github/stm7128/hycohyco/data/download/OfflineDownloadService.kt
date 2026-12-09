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
import android.util.Log
import androidx.core.app.NotificationCompat
import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.DownloadType
import com.github.stm7128.hycohyco.domain.repository.DownloadRepository
import com.github.stm7128.hycohyco.domain.util.suspendRunCatching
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

/**
 * バックグラウンドで動画・音声・弾幕のダウンロードを実行・通知する Foreground Service
 */
class OfflineDownloadService : Service() {

    private val downloadRepository: DownloadRepository by inject()
    private val offlineDownloader: OfflineDownloader by inject()

    private val serviceJob = SupervisorJob()
    // キューと実行中の項目は、サービスへの操作と同じメインスレッドで管理する。
    private val serviceScope = CoroutineScope(Dispatchers.Main + serviceJob)
    private var currentDownloadJob: Job? = null
    private var currentVideoId: String? = null

    private val downloadQueue = ArrayDeque<OfflineDownloadTask>()
    private var queueWorkerJob: Job? = null
    private var queueSyncJob: Job? = null
    private val cancelledWhileSyncing = mutableSetOf<String>()

    private lateinit var notificationManager: NotificationManager

    companion object {
        const val CHANNEL_ID = "hyco_download_channel"
        const val NOTIFICATION_ID = 4001

        const val ACTION_START_DOWNLOAD = "com.github.stm7128.hycohyco.action.START_DOWNLOAD"
        const val ACTION_CANCEL_DOWNLOAD = "com.github.stm7128.hycohyco.action.CANCEL_DOWNLOAD"
        const val ACTION_SYNC_QUEUED = "com.github.stm7128.hycohyco.action.SYNC_QUEUED"

        const val EXTRA_VIDEO_ID = "extra_video_id"
        const val EXTRA_TITLE = "extra_title"
        const val EXTRA_DOWNLOAD_TYPE = "extra_download_type"
        fun startDownload(
            context: Context,
            videoId: String,
            title: String,
            downloadType: DownloadType
        ) {
            val intent = Intent(context, OfflineDownloadService::class.java).apply {
                action = ACTION_START_DOWNLOAD
                putExtra(EXTRA_VIDEO_ID, videoId)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_DOWNLOAD_TYPE, downloadType.name)
            }
            context.startForegroundService(intent)
        }

        fun cancelDownload(context: Context, videoId: String) {
            val intent = Intent(context, OfflineDownloadService::class.java).apply {
                action = ACTION_CANCEL_DOWNLOAD
                putExtra(EXTRA_VIDEO_ID, videoId)
            }
            context.startService(intent)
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
                if (task.isCancelled) {
                    withContext(Dispatchers.IO) {
                        reportSideEffect("保存の中止") { downloadRepository.markQueuedDownloadFailed(task.videoId, "ユーザーにより中止") }
                    }
                    continue
                }
                currentVideoId = task.videoId
                try {
                    runOfflineDownloadTask(
                        onStarted = { currentDownloadJob = it },
                        onCancelled = { recordFailure(task, "中断されました", notify = false) },
                        onFailure = { recordFailure(task, it.localizedMessage ?: "ダウンロードエラー", notify = true) },
                        download = { executeDownload(task) }
                    )
                } finally {
                    currentVideoId = null
                    currentDownloadJob = null
                }
            }
            if (queueSyncJob?.isActive != true) stopForegroundAndSelf()
        }
    }

    private suspend fun executeDownload(task: OfflineDownloadTask) {
        startForegroundNotification(task.title, 0)
        val completed = withContext(Dispatchers.IO) {
            if (downloadRepository.getDownload(task.videoId)?.status != DownloadStatus.QUEUED) return@withContext false
            downloadRepository.updateStatus(task.videoId, DownloadStatus.DOWNLOADING, 0)
            val result = offlineDownloader.downloadVideo(
                videoId = task.videoId,
                downloadType = task.downloadType,
                onProgress = { percent ->
                    downloadRepository.updateProgress(task.videoId, percent)
                    notificationManager.notify(NOTIFICATION_ID, buildNotification(task.title, percent))
                }
            )
            currentCoroutineContext().ensureActive()
            downloadRepository.markCompleted(
                videoId = task.videoId,
                mediaPath = result.mediaFilePath,
                commentsPath = result.commentsFilePath,
                thumbnailPath = result.thumbnailFilePath,
                mediaSize = result.mediaSizeBytes,
                commentsSize = result.commentsSizeBytes
            )
            true
        }
        if (completed) reportSideEffect("完了通知") { showCompletionNotification(task.title) }
    }

    private suspend fun recordFailure(task: OfflineDownloadTask, message: String, notify: Boolean) {
        withContext(Dispatchers.IO) {
            reportSideEffect("不完全な保存ファイルの削除") { offlineDownloader.deleteDownloadedFiles(task.videoId) }
            recordFailedStatus(task.videoId, message)
        }
        if (notify) reportSideEffect("失敗通知") { showErrorNotification(task.title, message) }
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
            Log.w("OfflineDownloadService", "${operation}に失敗しました", e)
        }
    }
    private fun syncQueue() {
        if (queueWorkerJob?.isActive != true) startForegroundNotification("保存キューを準備中", 0)
        queueSyncJob?.cancel()
        queueSyncJob = serviceScope.launch {
            val tasks = suspendRunCatching { downloadRepository.readQueuedDownloadTasks() }.getOrElse {
                Log.w("OfflineDownloadService", "保存キューを読み込めませんでした", it)
                emptyList()
            }
            downloadQueue.appendUnqueued(tasks, currentVideoId, cancelledWhileSyncing)
            cancelledWhileSyncing.clear()
            if (queueWorkerJob?.isActive != true) startQueueWorker()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_SYNC_QUEUED) {
            syncQueue()
            return START_NOT_STICKY
        }
        val videoId = intent?.getStringExtra(EXTRA_VIDEO_ID) ?: return START_NOT_STICKY

        if (action == ACTION_CANCEL_DOWNLOAD) {
            if (currentVideoId == videoId) {
                currentDownloadJob?.cancel()
            }
            val queued = downloadQueue.firstOrNull { it.videoId == videoId }
            queued?.isCancelled = true
            if (queued == null && currentVideoId != videoId) {
                if (queueSyncJob?.isActive == true) cancelledWhileSyncing.add(videoId)
                serviceScope.launch {
                    withContext(Dispatchers.IO) {
                        reportSideEffect("保存の中止") {
                            downloadRepository.markQueuedDownloadFailed(videoId, "ユーザーにより中止")
                        }
                    }
                    if (queueWorkerJob?.isActive != true && queueSyncJob?.isActive != true) stopSelf(startId)
                }
            }
            return START_NOT_STICKY
        }

        if (action == ACTION_START_DOWNLOAD) {
            val title = intent.getStringExtra(EXTRA_TITLE) ?: videoId
            val typeName = intent.getStringExtra(EXTRA_DOWNLOAD_TYPE)
            val downloadType = DownloadType.fromName(typeName)

            startForegroundNotification(title, 0)
            downloadQueue.appendUnqueued(listOf(OfflineDownloadTask(videoId, title, downloadType)), currentVideoId)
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
            .setProgress(100, progress, false)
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
