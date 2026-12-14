package com.github.stm7128.hycohyco.data.download

import com.github.stm7128.hycohyco.data.local.AuthPreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.repository.DownloadRepository
import com.github.stm7128.hycohyco.util.safeLogW
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

internal class DownloadAccountMismatchException(message: String) : IOException(message)

internal data class StartupRecoveryAction(
    val videoId: String,
    val reservationId: String,
    val expectedStatus: DownloadStatus,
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
                    reservationId = item.reservationId,
                    expectedStatus = item.status,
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
                        reservationId = item.reservationId,
                        expectedStatus = DownloadStatus.QUEUED,
                        errorMessage = reason,
                        deletePartialFiles = true,
                    )
                }
            }
        }
    }
    return StartupDownloadRecoveryPlan(resumableTasks = resumable, failActions = failActions)
}

/** 起動時復旧の失敗遷移を動画 ID 排他と予約一致条件付きで実行する。 */
internal suspend fun applyStartupRecoveryFailActions(
    failActions: List<StartupRecoveryAction>,
    downloadRepository: DownloadRepository,
    deletePartialFiles: (String) -> Unit,
) {
    for (action in failActions) {
        offlineDownloadOperations.recover(action.videoId) {
            val current = try {
                downloadRepository.getDownload(action.videoId)
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                safeLogW("OfflineDownloadManager", "起動時復旧の状態確認に失敗しました: ${action.videoId}", e)
                return@recover
            }
            if (current == null ||
                current.status != action.expectedStatus ||
                current.reservationId != action.reservationId
            ) {
                return@recover
            }
            try {
                if (action.deletePartialFiles) {
                    deletePartialFiles(action.videoId)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                safeLogW("OfflineDownloadManager", "中断ファイルの削除に失敗しました: ${action.videoId}", e)
            }
            try {
                if (action.reservationId.isEmpty()) {
                    downloadRepository.updateStatusIfLegacyEmptyReservation(
                        videoId = action.videoId,
                        expectedStatus = action.expectedStatus,
                        newStatus = DownloadStatus.FAILED,
                        errorMessage = action.errorMessage,
                    )
                } else {
                    downloadRepository.updateStatusIfCurrent(
                        videoId = action.videoId,
                        expectedStatus = action.expectedStatus,
                        newStatus = DownloadStatus.FAILED,
                        errorMessage = action.errorMessage,
                        expectedReservationId = action.reservationId,
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                safeLogW("OfflineDownloadManager", "起動時復旧のステータス更新に失敗しました: ${action.videoId}", e)
            }
        }
    }
}

/**
 * 再開対象待機タスクのうち空の `reservationId` へ新規 UUID を採番して永続化し、
 * 採番できた項目（および既存の非空 ID 項目）だけを同期対象リストとして返す。
 */
internal fun prepareResumableTasksWithReservationIds(
    tasks: List<OfflineDownloadTask>,
    downloadRepository: DownloadRepository,
    uuidFactory: () -> String = { UUID.randomUUID().toString() },
): List<OfflineDownloadTask> {
    val prepared = ArrayList<OfflineDownloadTask>(tasks.size)
    for (task in tasks) {
        if (task.reservationId.isNotBlank()) {
            prepared += task
            continue
        }
        val newId = uuidFactory()
        val assigned = try {
            downloadRepository.assignReservationIdIfEmpty(task.videoId, newId)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            safeLogW("OfflineDownloadManager", "起動時復旧の予約 ID 採番に失敗しました: ${task.videoId}", e)
            false
        }
        if (assigned) {
            prepared += task.copy(reservationId = newId)
        }
    }
    return prepared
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
