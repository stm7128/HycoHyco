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

        val settings = preferences.settings.first()
        if (!settings.isConfiguredAndEnabled) {
            return Result.success()
        }

        return try {
            when (executor.execute()) {
                AutoBackupStatus.SUCCESS -> Result.success()
                AutoBackupStatus.PERMISSION_LOST -> Result.failure()
                AutoBackupStatus.FAILED,
                AutoBackupStatus.IDLE -> retryOrFinish(runAttemptCount)
            }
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

        internal fun retryOrFinish(runAttemptCount: Int): Result =
            if (runAttemptCount < MAX_ATTEMPTS - 1) Result.retry() else Result.success()
    }
}
