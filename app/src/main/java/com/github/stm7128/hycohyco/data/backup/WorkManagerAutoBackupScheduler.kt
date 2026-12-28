package com.github.stm7128.hycohyco.data.backup

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.github.stm7128.hycohyco.domain.model.AutoBackupSettings
import java.util.concurrent.TimeUnit

/**
 * WorkManager を用いた自動バックアップの周期スケジューラ。
 */
class WorkManagerAutoBackupScheduler(
    private val context: Context,
) {
    /**
     * 現在の [settings] に合わせて周期バックアップジョブを登録・更新または解除する。
     */
    fun syncSchedule(settings: AutoBackupSettings) {
        val hours = if (settings.isConfiguredAndEnabled) settings.interval.intervalHours else null
        if (hours == null) {
            cancelPeriodic()
            return
        }
        val constraints = Constraints.Builder()
            .setRequiresBatteryNotLow(true)
            .setRequiresStorageNotLow(true)
            .build()
        val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(hours, TimeUnit.HOURS)
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    /** 登録済みの自動バックアップ周期ジョブを解除する */
    fun cancelPeriodic() {
        WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_WORK_NAME)
    }

    companion object {
        const val UNIQUE_WORK_NAME = "hyco_auto_backup_periodic"
    }
}
