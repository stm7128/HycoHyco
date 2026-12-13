package com.github.stm7128.hycohyco.data.download

import com.github.stm7128.hycohyco.data.local.AuthPreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem
import com.github.stm7128.hycohyco.domain.model.UserSession
import java.io.IOException
import kotlinx.coroutines.flow.first

internal class DownloadAccountMismatchException(message: String) : IOException(message)

internal data class StartupRecoveryAction(
    val videoId: String,
    val errorMessage: String,
    val deletePartialFiles: Boolean,
)

internal data class StartupDownloadRecoveryPlan(
    val resumableTasks: List<OfflineDownloadTask>,
    val failActions: List<StartupRecoveryAction>,
)

/**
 * 起動時のオフライン保存一覧・現在アカウント・プロセス内稼働状況から復旧計画を決定する純粋関数。
 */
internal fun resolveStartupDownloadRecoveryPlan(
    downloads: List<DownloadedVideoItem>,
    currentAccountKey: String,
    activeVideoIds: Set<String> = emptySet(),
): StartupDownloadRecoveryPlan {
    val resumable = mutableListOf<OfflineDownloadTask>()
    val failActions = mutableListOf<StartupRecoveryAction>()

    for (item in downloads.sortedBy { it.createdAt }) {
        if (item.videoId in activeVideoIds) continue
        when (item.status) {
            DownloadStatus.COMPLETED, DownloadStatus.FAILED -> Unit
            DownloadStatus.DOWNLOADING, DownloadStatus.PAUSED -> {
                failActions += StartupRecoveryAction(
                    videoId = item.videoId,
                    errorMessage = "前回の保存が中断されました",
                    deletePartialFiles = true,
                )
            }
            DownloadStatus.QUEUED -> {
                if (item.ownerAccountKey == currentAccountKey) {
                    resumable += OfflineDownloadTask(item.videoId, item.title, item.reservationId)
                } else {
                    val reason = if (item.ownerAccountKey == DownloadedVideoItem.ACCOUNT_KEY_UNKNOWN) {
                        "予約元のアカウントを確認できないため保存を中断しました"
                    } else {
                        "アカウント切替により保存を中断しました"
                    }
                    failActions += StartupRecoveryAction(
                        videoId = item.videoId,
                        errorMessage = reason,
                        deletePartialFiles = true,
                    )
                }
            }
        }
    }
    return StartupDownloadRecoveryPlan(resumableTasks = resumable, failActions = failActions)
}

internal suspend fun resolveVerifiedDownloadCookie(
    authPreferencesDataSource: AuthPreferencesDataSource?,
    expectedAccountKey: String,
): String {
    val session = authPreferencesDataSource?.userSession?.first()
    return verifySessionForDownload(expectedAccountKey, session)
}

/** ダウンロード実行直前の予約元アカウント一致を検証し、使用する Cookie ヘッダーを確定する。 */
internal fun verifySessionForDownload(
    expectedAccountKey: String,
    session: UserSession?,
): String {
    if (expectedAccountKey == DownloadedVideoItem.ACCOUNT_KEY_UNKNOWN) {
        throw DownloadAccountMismatchException("予約元のアカウントを確認できないため保存を中断しました")
    }
    val currentKey = DownloadedVideoItem.accountKeyForSession(
        userId = session?.userId ?: 0L,
        isLoggedIn = session?.isLoggedIn == true,
    )
    if (currentKey != expectedAccountKey) {
        throw DownloadAccountMismatchException("アカウント切替により保存を中断しました")
    }
    return if (currentKey == DownloadedVideoItem.ACCOUNT_KEY_GUEST) {
        ""
    } else {
        session?.formattedCookieHeader.orEmpty()
    }
}
