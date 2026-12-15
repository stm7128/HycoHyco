package com.github.stm7128.hycohyco.domain.repository

import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncInterval
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncProgress
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncState
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncSummary
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncTrigger
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * クラウド視聴履歴の取り込み・差分同期およびアカウント別同期設定を管理するリポジトリ契約。
 */
interface WatchHistorySyncRepository {
    val syncProgress: StateFlow<WatchHistorySyncProgress>

    fun observeSyncState(accountId: Long): Flow<WatchHistorySyncState>

    suspend fun getSyncState(accountId: Long): WatchHistorySyncState

    suspend fun sync(
        trigger: WatchHistorySyncTrigger,
        fullReimport: Boolean = false,
        expectedSession: SessionRequestGuard? = null,
    ): WatchHistorySyncSummary

    suspend fun cancelActiveSync()

    /** 指定した実行だけを停止する。既に別の実行へ移った場合は何もしない。 */
    suspend fun cancelSync(runId: Long) {}

    /** 指定世代の実行だけを停止する。 */
    suspend fun cancelSessionSync(sessionGeneration: Long) {}

    /** 起動時・定期などの自動同期が実行中であれば中止する（手動同期は中止しない）。 */
    suspend fun cancelAutoSync() {}

    /** 指定世代の自動同期だけを停止する。 */
    suspend fun cancelAutoSync(sessionGeneration: Long) {}

    suspend fun updateSyncSettings(
        accountId: Long,
        interval: WatchHistorySyncInterval,
        wifiOnly: Boolean,
    )
}
