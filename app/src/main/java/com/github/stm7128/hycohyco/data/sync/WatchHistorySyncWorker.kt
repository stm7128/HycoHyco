package com.github.stm7128.hycohyco.data.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncFailureReason
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncStatus
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncSummary
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncTrigger
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.domain.repository.WatchHistoryAutoSyncPolicy
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.usecase.SyncWatchHistoryUseCase
import com.github.stm7128.hycohyco.util.NetworkHelper
import com.github.stm7128.hycohyco.util.safeLogW
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.core.context.GlobalContext

/**
 * バックグラウンド定期同期を実行する WorkManager Worker。
 * 認証状態の読込完了を待ってから対象アカウントと設定を再照合する。
 */
class WatchHistorySyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val koin = GlobalContext.getOrNull() ?: return retryOrFinish(runAttemptCount)
        val authRepository = koin.get<AuthRepository>()
        val sessionTracker = koin.get<AccountSessionTracker>()
        val syncUseCase = koin.get<SyncWatchHistoryUseCase>()

        val expectedAccountId = inputData.getLong(WorkManagerWatchHistorySyncScheduler.KEY_ACCOUNT_ID, 0L)
        if (expectedAccountId <= 0L) {
            return Result.success()
        }

        // DataStore 読込完了前にゲストと誤認しないよう最初の確定セッションを待機し、古い予約は cancelPeriodic() せず終了
        val session = authRepository.userSession.first()
        if (!session.isLoggedIn || session.userId != expectedAccountId) {
            return Result.success()
        }

        val trackerState = withTimeoutOrNull(5_000L) {
            sessionTracker.state.first {
                it.session.userId == session.userId &&
                    it.session.formattedCookieHeader == session.formattedCookieHeader
            }
        } ?: return retryOrFinish(runAttemptCount)
        val guard = trackerState.toGuard()
        if (!guard.isLoggedIn || guard.userId != expectedAccountId) {
            return Result.success()
        }

        val syncState = syncUseCase.getSyncState(expectedAccountId)
        if (WatchHistoryAutoSyncPolicy.resolvePeriodicHours(syncState.autoSyncInterval) == null) {
            return Result.success()
        }

        if (!WatchHistoryAutoSyncPolicy.isWifiSatisfied(syncState.wifiOnly, NetworkHelper.isWifiConnected(applicationContext))) {
            return retryOrFinish(runAttemptCount)
        }

        return try {
            val summary = syncUseCase.execute(
                trigger = WatchHistorySyncTrigger.PERIODIC,
                expectedSession = guard,
            )
            decidePeriodicWorkResult(summary, runAttemptCount)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            safeLogW(TAG, "定期同期に失敗しました", e)
            retryOrFinish(runAttemptCount)
        }
    }

    companion object {
        private const val TAG = "WatchHistorySyncWorker"
        const val MAX_PERIODIC_ATTEMPTS = 3

        /** 周期内の再試行上限に達したら次回周期に委ねる。 */
        internal fun retryOrFinish(runAttemptCount: Int): Result =
            if (runAttemptCount < MAX_PERIODIC_ATTEMPTS - 1) Result.retry() else Result.success()

        internal fun decidePeriodicWorkResult(
            summary: WatchHistorySyncSummary,
            runAttemptCount: Int,
        ): Result = when (summary.status) {
            WatchHistorySyncStatus.SUCCESS,
            WatchHistorySyncStatus.CANCELLED,
            WatchHistorySyncStatus.PARTIAL -> Result.success()
            WatchHistorySyncStatus.FAILED,
            WatchHistorySyncStatus.NEVER -> {
                val reason = summary.failureReason
                when {
                    summary.requiresRelogin || reason == WatchHistorySyncFailureReason.AUTH_REQUIRED -> Result.failure()
                    reason == WatchHistorySyncFailureReason.WIFI_REQUIRED ||
                        reason == WatchHistorySyncFailureReason.TRANSIENT_ERROR ||
                        reason == WatchHistorySyncFailureReason.RATE_LIMITED ||
                        reason == null -> {
                        retryOrFinish(runAttemptCount)
                    }
                    else -> Result.success()
                }
            }
        }
    }
}
