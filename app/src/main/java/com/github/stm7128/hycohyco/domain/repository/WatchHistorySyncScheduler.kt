package com.github.stm7128.hycohyco.domain.repository

import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncInterval

/**
 * 自動同期のスケジュール判定ポリシー。
 */
object WatchHistoryAutoSyncPolicy {
    fun resolvePeriodicHours(interval: WatchHistorySyncInterval): Long? = when (interval) {
        WatchHistorySyncInterval.EVERY_1H -> 1L
        WatchHistorySyncInterval.EVERY_6H -> 6L
        WatchHistorySyncInterval.EVERY_12H -> 12L
        WatchHistorySyncInterval.EVERY_24H -> 24L
        WatchHistorySyncInterval.OFF, WatchHistorySyncInterval.ON_LAUNCH -> null
    }

    fun isWifiSatisfied(wifiOnly: Boolean, isWifiConnected: Boolean): Boolean =
        !wifiOnly || isWifiConnected
}

/**
 * 視聴履歴の定期バックグラウンド同期を予約・解除するスケジューラ契約。
 */
interface WatchHistorySyncScheduler {
    fun schedulePeriodic(accountId: Long, interval: WatchHistorySyncInterval, wifiOnly: Boolean)
    fun cancelPeriodic()
}

/**
 * 視聴履歴の自動同期設定を永続化し、定期予約と同期させるドメイン契約。
 */
interface WatchHistorySyncSettingsController {
    suspend fun updateSettingsAndReschedule(
        accountId: Long,
        interval: WatchHistorySyncInterval,
        wifiOnly: Boolean,
    )
}
