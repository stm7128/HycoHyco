package com.github.stm7128.hycohyco.data.backup

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.github.stm7128.hycohyco.data.local.AutoBackupPreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.AutoBackupStatus
import com.github.stm7128.hycohyco.util.safeLogW
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import org.koin.core.context.GlobalContext

/**
 * WorkManager から定期的に自動バックアップを実行する Worker。
 */
class AutoBackupWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val koin = GlobalContext.getOrNull() ?: return retryOrFinish(runAttemptCount)
        val preferences = koin.get<AutoBackupPreferencesDataSource>()
        val executor = koin.get<AutoBackupExecutor>()
        val scheduler = koin.get<WorkManagerAutoBackupScheduler>()

        return try {
            val settings = preferences.settingsStrict.first()
            executeAutoBackupWorker(
                isConfiguredAndEnabled = settings.isConfiguredAndEnabled,
                runAttemptCount = runAttemptCount,
                execute = { executor.execute() },
                cancelPeriodic = { scheduler.cancelPeriodic() },
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            safeLogW(TAG, "自動バックアップ Worker の実行に失敗しました", e)
            retryOrFinish(runAttemptCount)
        }
    }

    companion object {
        private const val TAG = "AutoBackupWorker"
        const val MAX_ATTEMPTS = 3

        internal suspend fun executeAutoBackupWorker(
            isConfiguredAndEnabled: Boolean,
            runAttemptCount: Int,
            execute: suspend () -> AutoBackupStatus,
            cancelPeriodic: () -> Unit,
        ): Result {
            if (!isConfiguredAndEnabled) return Result.success()
            return when (execute()) {
                AutoBackupStatus.SUCCESS -> Result.success()
                AutoBackupStatus.PERMISSION_LOST -> {
                    cancelPeriodic()
                    Result.failure()
                }
                AutoBackupStatus.FAILED,
                AutoBackupStatus.IDLE -> retryOrFinish(runAttemptCount)
            }
        }

        internal fun retryOrFinish(runAttemptCount: Int): Result =
            if (runAttemptCount < MAX_ATTEMPTS - 1) Result.retry() else Result.success()
    }
}
