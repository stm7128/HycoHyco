package com.github.stm7128.hycohyco.data.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncStatus
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncTrigger
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.domain.repository.WatchHistoryAutoSyncPolicy
import com.github.stm7128.hycohyco.domain.repository.WatchHistorySyncScheduler
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import com.github.stm7128.hycohyco.domain.usecase.SyncWatchHistoryUseCase
import com.github.stm7128.hycohyco.util.NetworkHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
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
        val koin = GlobalContext.getOrNull() ?: return Result.retry()
        val authRepository = koin.get<AuthRepository>()
        val sessionTracker = koin.get<AccountSessionTracker>()
        val syncUseCase = koin.get<SyncWatchHistoryUseCase>()
        val scheduler = koin.get<WatchHistorySyncScheduler>()

        val expectedAccountId = inputData.getLong(WorkManagerWatchHistorySyncScheduler.KEY_ACCOUNT_ID, 0L)
        if (expectedAccountId <= 0L) {
            scheduler.cancelPeriodic()
            return Result.success()
        }

        // DataStore 読込完了前にゲストと誤認しないよう最初の確定セッションを待機
        val session = authRepository.userSession.first()
        if (!session.isLoggedIn || session.userId != expectedAccountId) {
            scheduler.cancelPeriodic()
            return Result.success()
        }

        val syncState = syncUseCase.getSyncState(expectedAccountId)
        if (WatchHistoryAutoSyncPolicy.resolvePeriodicHours(syncState.autoSyncInterval) == null) {
            scheduler.cancelPeriodic()
            return Result.success()
        }

        if (!WatchHistoryAutoSyncPolicy.isWifiSatisfied(syncState.wifiOnly, NetworkHelper.isWifiConnected(applicationContext))) {
            return Result.retry()
        }

        val currentGuard = sessionTracker.currentGuard()
        val guard = if (currentGuard.isLoggedIn && currentGuard.userId == expectedAccountId) {
            currentGuard
        } else {
            SessionRequestGuard(
                userId = session.userId,
                sessionCookie = session.formattedCookieHeader,
                generation = sessionTracker.currentState.generation,
            )
        }

        return try {
            val summary = syncUseCase.execute(
                trigger = WatchHistorySyncTrigger.PERIODIC,
                expectedSession = guard,
            )
            when {
                summary.status == WatchHistorySyncStatus.SUCCESS -> Result.success()
                summary.status == WatchHistorySyncStatus.CANCELLED -> Result.success()
                summary.requiresRelogin -> Result.failure()
                else -> Result.retry()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
