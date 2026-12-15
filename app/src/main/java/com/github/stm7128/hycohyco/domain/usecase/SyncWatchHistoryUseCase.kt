package com.github.stm7128.hycohyco.domain.usecase

import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncProgress
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncState
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncSummary
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncTrigger
import com.github.stm7128.hycohyco.domain.repository.WatchHistorySyncRepository
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * クラウド視聴履歴の取り込み・同期を実行するユースケース。
 * 手動取り込み・起動時同期・定期同期のすべてで同一の調停経路を使用する。
 */
class SyncWatchHistoryUseCase(
    private val syncRepository: WatchHistorySyncRepository,
) {
    val progress: StateFlow<WatchHistorySyncProgress>
        get() = syncRepository.syncProgress

    fun observeSyncState(accountId: Long): Flow<WatchHistorySyncState> =
        syncRepository.observeSyncState(accountId)

    suspend fun getSyncState(accountId: Long): WatchHistorySyncState =
        syncRepository.getSyncState(accountId)

    suspend fun execute(
        trigger: WatchHistorySyncTrigger,
        fullReimport: Boolean = false,
        expectedSession: SessionRequestGuard? = null,
    ): WatchHistorySyncSummary =
        syncRepository.sync(
            trigger = trigger,
            fullReimport = fullReimport,
            expectedSession = expectedSession,
        )

    suspend fun cancel() {
        syncRepository.cancelActiveSync()
    }

    suspend fun cancel(runId: Long) {
        syncRepository.cancelSync(runId)
    }
}
