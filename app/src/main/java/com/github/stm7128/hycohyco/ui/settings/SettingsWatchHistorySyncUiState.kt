package com.github.stm7128.hycohyco.ui.settings

import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncFailureReason
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncInterval
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncProgress
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncState
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncStatus
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncSummary

/**
 * 設定画面の視聴履歴同期セクション用 UI 状態。
 */
data class SettingsWatchHistorySyncUiState(
    val isLoggedIn: Boolean = false,
    val accountId: Long = 0L,
    val accountName: String = "",
    val sessionGeneration: Long = 0L,
    val isSyncStateLoaded: Boolean = false,
    val syncState: WatchHistorySyncState = WatchHistorySyncState(accountId = 0L),
    val syncProgress: WatchHistorySyncProgress = WatchHistorySyncProgress(),
    val isSyncSubmitting: Boolean = false,
    val isSettingsSaving: Boolean = false,
    val isClearingImported: Boolean = false,
    val lastOperationFeedback: String? = null,
    val pendingAutoInterval: WatchHistorySyncInterval? = null,
    val clearDialogGuardGeneration: Long? = null,
    val runningDialogRunId: Long? = null,
) {
    val showClearImportedDialog: Boolean get() = clearDialogGuardGeneration != null
    val showSyncRunningDialog: Boolean get() = runningDialogRunId != null
}

internal fun WatchHistorySyncProgress.forSession(accountId: Long, generation: Long): WatchHistorySyncProgress =
    if (isRunning && this.accountId == accountId && sessionGeneration == generation) this else WatchHistorySyncProgress()

internal fun formatWatchHistorySyncFeedback(summary: WatchHistorySyncSummary): String = when (summary.status) {
    WatchHistorySyncStatus.SUCCESS ->
        "同期完了: ${summary.message.ifBlank { "最新の状態です" }}"
    WatchHistorySyncStatus.PARTIAL ->
        "一部のみ反映: ${summary.message.ifBlank { "一部ページのみ取得しました" }}"
    WatchHistorySyncStatus.CANCELLED -> when (summary.failureReason) {
        WatchHistorySyncFailureReason.ALREADY_RUNNING -> "すでに同期を実行中です"
        else -> summary.message.ifBlank { "同期を中止しました" }
    }
    WatchHistorySyncStatus.FAILED,
    WatchHistorySyncStatus.NEVER -> when {
        summary.failureReason == WatchHistorySyncFailureReason.WIFI_REQUIRED ->
            "Wi-Fi 接続時のみ同期する設定のため保留しました"
        summary.requiresRelogin || summary.failureReason == WatchHistorySyncFailureReason.AUTH_REQUIRED ->
            "セッションの有効期限が切れました。再ログインしてください"
        summary.failureReason == WatchHistorySyncFailureReason.RATE_LIMITED ->
            summary.retryAfterSeconds?.let { "アクセス制限中です（約 ${it} 秒後に再試行してください）" }
                ?: summary.message.ifBlank { "アクセス制限中です" }
        else -> "同期に失敗しました: ${summary.message.ifBlank { "不明なエラー" }}"
    }
}
