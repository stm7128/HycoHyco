package com.github.stm7128.hycohyco.data.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncInterval
import com.github.stm7128.hycohyco.domain.repository.WatchHistoryAutoSyncPolicy
import com.github.stm7128.hycohyco.domain.repository.WatchHistorySyncScheduler
import java.util.concurrent.TimeUnit

/**
 * WorkManager を用いた視聴履歴の定期同期スケジューラ。
 * 永続化する予約には非秘密の accountId のみを載せ、Cookie や履歴内容は保存しない。
 */
class WorkManagerWatchHistorySyncScheduler(
    private val context: Context,
) : WatchHistorySyncScheduler {

    override fun schedulePeriodic(
        accountId: Long,
        interval: WatchHistorySyncInterval,
        wifiOnly: Boolean,
    ) {
        val hours = if (accountId > 0L) WatchHistoryAutoSyncPolicy.resolvePeriodicHours(interval) else null
        if (hours == null) {
            cancelPeriodic()
            return
        }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .build()
        val request = PeriodicWorkRequestBuilder<WatchHistorySyncWorker>(hours, TimeUnit.HOURS)
            .setConstraints(constraints)
            .setInputData(workDataOf(KEY_ACCOUNT_ID to accountId))
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    override fun cancelPeriodic() {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
    }

    companion object {
        const val UNIQUE_WORK_NAME = "hyco_watch_history_periodic_sync"
        const val KEY_ACCOUNT_ID = "account_id"
    }
}
