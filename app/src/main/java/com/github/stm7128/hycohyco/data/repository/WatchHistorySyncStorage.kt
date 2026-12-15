package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.data.api.CloudRateLimitGroup
import com.github.stm7128.hycohyco.data.api.CloudRateLimitTracker
import com.github.stm7128.hycohyco.data.api.NicoApiException
import com.github.stm7128.hycohyco.data.api.NicoCloudHistoryApiClient
import com.github.stm7128.hycohyco.data.local.db.WatchHistorySyncStateDao
import com.github.stm7128.hycohyco.domain.model.CloudHistoryPage
import com.github.stm7128.hycohyco.domain.model.CloudWatchHistoryItem
import com.github.stm7128.hycohyco.domain.model.ImportedWatchHistoryRecord
import com.github.stm7128.hycohyco.domain.model.WatchHistoryContentType
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncInterval
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncState
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncStatus
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncSummary
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.session.SessionMismatchException
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

interface WatchHistorySyncStorage {
    fun getSyncState(accountId: Long): WatchHistorySyncState
    fun updateSyncSettings(accountId: Long, interval: WatchHistorySyncInterval, wifiOnly: Boolean)
    fun recordOutcomeWithoutAdvancingSuccess(accountId: Long, status: WatchHistorySyncStatus, message: String)
    fun commitSyncBatch(
        accountId: Long,
        candidates: List<ImportedWatchHistoryRecord>,
        completedAllPages: Boolean,
        excludedCount: Int,
        duplicateCount: Int,
        nowMs: Long,
        incompleteMessage: String? = null,
    ): WatchHistorySyncSummary
}

internal class DaoWatchHistorySyncStorage(
    private val dao: WatchHistorySyncStateDao,
) : WatchHistorySyncStorage {
    override fun getSyncState(accountId: Long) = dao.getSyncState(accountId)
    override fun updateSyncSettings(accountId: Long, interval: WatchHistorySyncInterval, wifiOnly: Boolean) =
        dao.updateSyncSettings(accountId, interval, wifiOnly)
    override fun recordOutcomeWithoutAdvancingSuccess(accountId: Long, status: WatchHistorySyncStatus, message: String) =
        dao.recordOutcomeWithoutAdvancingSuccess(accountId, status, message)
    override fun commitSyncBatch(
        accountId: Long,
        candidates: List<ImportedWatchHistoryRecord>,
        completedAllPages: Boolean,
        excludedCount: Int,
        duplicateCount: Int,
        nowMs: Long,
        incompleteMessage: String?,
    ) = dao.commitSyncBatch(accountId, candidates, completedAllPages, excludedCount, duplicateCount, nowMs, incompleteMessage)
}

internal fun CloudWatchHistoryItem.toImportedRecord(
    accountId: Long,
    watchedAtMs: Long,
    importedAtMs: Long,
): ImportedWatchHistoryRecord {
    val contentType = when {
        video.isShort -> WatchHistoryContentType.SHORT
        isContentTypeExplicit -> WatchHistoryContentType.LONG
        else -> WatchHistoryContentType.UNKNOWN
    }
    return ImportedWatchHistoryRecord(
        accountId = accountId,
        videoId = video.contentId,
        title = video.title,
        thumbnailUrl = video.thumbnailUrl,
        durationMs = (video.lengthSeconds.toLong().coerceAtLeast(0L)) * 1000L,
        lastPositionMs = playbackPositionMs ?: 0L,
        hasPlaybackPosition = hasPlaybackPosition,
        lastWatchedAt = watchedAtMs,
        ownerName = video.ownerName,
        ownerId = video.ownerId,
        contentType = contentType,
        viewCounter = video.viewCounter,
        commentCounter = video.commentCounter,
        likeCounter = video.likeCounter,
        mylistCounter = video.mylistCounter,
        importedAt = importedAtMs,
    )
}

internal class SyncConditionInvalidatedException(
    message: String = "自動同期の設定が変更されたため同期を中止しました",
) : IllegalStateException(message)

internal class WifiConstraintBlockedException(
    message: String = "Wi-Fi 接続時のみ同期する設定のため送信を保留しました",
) : IllegalStateException(message)

internal suspend fun fetchWatchHistoryPageWithRetry(
    apiClient: NicoCloudHistoryApiClient,
    rateLimitTracker: CloudRateLimitTracker,
    accountSessionTracker: AccountSessionTracker,
    guard: SessionRequestGuard,
    cursor: String?,
    pageSize: Int,
    maxRetries: Int,
    retryDelayMs: Long,
    validateBeforeGet: suspend () -> Unit = {},
): Result<CloudHistoryPage<CloudWatchHistoryItem>> {
    var attempt = 0
    while (true) {
        if (!accountSessionTracker.matches(guard)) throw SessionMismatchException()
        validateBeforeGet()
        try {
            rateLimitTracker.checkAllowed(guard.generation, CloudRateLimitGroup.WATCH_HISTORY)
        } catch (e: NicoApiException) {
            return Result.failure(e)
        }
        val result = apiClient.fetchWatchHistory(guard.sessionCookie, cursor = cursor, limit = pageSize)
        if (result.isSuccess) return result

        val err = result.exceptionOrNull()!!
        if (err is CancellationException) throw err
        val apiEx = err as? NicoApiException
        if (apiEx?.statusCode == 429) {
            rateLimitTracker.recordRateLimit(guard.generation, CloudRateLimitGroup.WATCH_HISTORY, apiEx.retryAfterSeconds)
            return result
        }
        if (apiEx?.statusCode == 401 || apiEx?.statusCode == 403) return result
        val retryable = apiEx == null || apiEx.statusCode >= 500
        if (!retryable || attempt >= maxRetries) return result
        attempt++
        if (retryDelayMs > 0L) delay(retryDelayMs)
        if (!accountSessionTracker.matches(guard)) throw SessionMismatchException()
        validateBeforeGet()
    }
}
