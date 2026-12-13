package com.github.stm7128.hycohyco.domain.model

/**
 * オフライン保存の予約結果
 */
sealed interface DownloadEnqueueResult {
    data object Enqueued : DownloadEnqueueResult
    data object AlreadyRegistered : DownloadEnqueueResult
    data object DeletingInProgress : DownloadEnqueueResult
    data class ServiceStartFailed(val reason: String? = null) : DownloadEnqueueResult
    data class Failed(val reason: String? = null) : DownloadEnqueueResult

    val isEnqueued: Boolean
        get() = this is Enqueued
}

/** 呼び出し元の通知用途向けに予約結果を日本語メッセージへ整形する */
fun DownloadEnqueueResult.feedbackMessage(successMessage: String): String = when (this) {
    is DownloadEnqueueResult.Enqueued -> successMessage
    is DownloadEnqueueResult.AlreadyRegistered -> "すでに保存済みまたは保存待機中です"
    is DownloadEnqueueResult.DeletingInProgress -> "削除処理中のため保存を開始できませんでした"
    is DownloadEnqueueResult.ServiceStartFailed -> "保存サービスを開始できませんでした"
    is DownloadEnqueueResult.Failed -> "保存を予約できませんでした"
}
