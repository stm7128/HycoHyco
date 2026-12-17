package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.data.api.CloudRateLimitTracker
import com.github.stm7128.hycohyco.data.api.NicoApiException
import com.github.stm7128.hycohyco.data.api.NicoCloudHistoryApiClient
import com.github.stm7128.hycohyco.domain.model.ImportedWatchHistoryRecord
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncFailureReason
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncProgress
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncStatus
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncSummary
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncTrigger
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.session.SessionMismatchException
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import com.github.stm7128.hycohyco.util.safeLogW

internal data class WatchHistoryPageFetchResult(
    val candidates: List<ImportedWatchHistoryRecord> = emptyList(),
    val completedAllPages: Boolean = false,
    val excludedCount: Int = 0,
    val duplicateCount: Int = 0,
    val incompleteReason: String? = null,
    val partialFailureReason: WatchHistorySyncFailureReason? = null,
    val failureSummary: WatchHistorySyncSummary? = null,
)

internal suspend fun fetchAllWatchHistoryPages(
    apiClient: NicoCloudHistoryApiClient,
    rateLimitTracker: CloudRateLimitTracker,
    accountSessionTracker: AccountSessionTracker,
    guard: SessionRequestGuard,
    trigger: WatchHistorySyncTrigger,
    clockMs: () -> Long,
    retryDelayMs: Long,
    onProgress: (WatchHistorySyncProgress) -> Unit,
    validateBeforeGet: suspend () -> Unit,
): WatchHistoryPageFetchResult {
    val startMs = clockMs()
    val visitedCursors = HashSet<String>()
    val candidatesByVideoId = LinkedHashMap<String, ImportedWatchHistoryRecord>()
    var cursor: String? = null
    var pagesFetched = 0
    var itemsReceived = 0
    var excludedCount = 0
    var duplicateCount = 0
    var completedAllPages = false
    var incompleteReason: String? = null
    var partialFailureReason: WatchHistorySyncFailureReason? = null

    while (true) {
        if (!accountSessionTracker.matches(guard)) throw SessionMismatchException()
        if (pagesFetched >= WatchHistorySyncRepositoryImpl.MAX_SYNC_PAGES ||
            itemsReceived >= WatchHistorySyncRepositoryImpl.MAX_SYNC_ITEMS ||
            (clockMs() - startMs) >= WatchHistorySyncRepositoryImpl.MAX_SYNC_DURATION_MS
        ) {
            incompleteReason = "取得上限に達したため一部のみ反映しました"
            partialFailureReason = WatchHistorySyncFailureReason.LIMIT_REACHED
            break
        }

        val page = fetchWatchHistoryPageWithRetry(
            apiClient = apiClient,
            rateLimitTracker = rateLimitTracker,
            accountSessionTracker = accountSessionTracker,
            guard = guard,
            cursor = cursor,
            pageSize = WatchHistorySyncRepositoryImpl.SYNC_PAGE_SIZE,
            maxRetries = WatchHistorySyncRepositoryImpl.MAX_TRANSIENT_RETRIES,
            retryDelayMs = retryDelayMs,
            validateBeforeGet = validateBeforeGet,
        ).getOrElse { err ->
            if (err is SessionMismatchException || err is SyncConditionInvalidatedException || err is WifiConstraintBlockedException) {
                throw err
            }
            val apiEx = err as? NicoApiException
            val requiresRelogin = apiEx?.statusCode == 401 || apiEx?.statusCode == 403
            val reason = when {
                requiresRelogin -> WatchHistorySyncFailureReason.AUTH_REQUIRED
                apiEx?.statusCode == 429 -> WatchHistorySyncFailureReason.RATE_LIMITED
                apiEx == null || apiEx.statusCode >= 500 -> WatchHistorySyncFailureReason.TRANSIENT_ERROR
                else -> WatchHistorySyncFailureReason.INVALID_RESPONSE_OR_CURSOR
            }
            // 生の例外メッセージは表示・永続化せず、理由ごとの固定文言にする
            safeLogW("WatchHistorySync", "視聴履歴ページの取得に失敗しました", err)
            val message = when (reason) {
                WatchHistorySyncFailureReason.AUTH_REQUIRED ->
                    "セッションの有効期限が切れました。再ログインしてください"
                WatchHistorySyncFailureReason.RATE_LIMITED ->
                    "レート制限中です。しばらく待ってから再試行してください"
                WatchHistorySyncFailureReason.TRANSIENT_ERROR ->
                    "通信エラーが発生しました。しばらくしてから再試行してください"
                else -> "視聴履歴の取得に失敗しました"
            }
            return WatchHistoryPageFetchResult(
                failureSummary = WatchHistorySyncSummary(
                    status = WatchHistorySyncStatus.FAILED,
                    excludedCount = excludedCount,
                    duplicateCount = duplicateCount,
                    message = message,
                    requiresRelogin = requiresRelogin,
                    retryAfterSeconds = apiEx?.retryAfterSeconds,
                    failureReason = reason,
                ),
            )
        }

        if (!accountSessionTracker.matches(guard)) throw SessionMismatchException()
        pagesFetched++
        itemsReceived += page.rawItemCount
        excludedCount += page.excludedCount
        onProgress(
            WatchHistorySyncProgress(
                isRunning = true,
                trigger = trigger,
                pagesFetched = pagesFetched,
                itemsReceived = itemsReceived,
            )
        )

        val nowMs = clockMs()
        for (item in page.items) {
            val watchedAtMs = item.viewedAtEpochMs
            if (watchedAtMs == null) {
                excludedCount++
                continue
            }
            val record = item.toImportedRecord(guard.userId, watchedAtMs, nowMs)
            val existing = candidatesByVideoId[record.videoId]
            if (existing == null) {
                candidatesByVideoId[record.videoId] = record
            } else {
                duplicateCount++
                if (record.lastWatchedAt > existing.lastWatchedAt) {
                    candidatesByVideoId[record.videoId] = record
                }
            }
        }

        val next = page.nextCursor
        if (!page.hasNext || next.isNullOrBlank()) {
            completedAllPages = true
            break
        }
        if (page.rawItemCount == 0) {
            incompleteReason = "ページ取得が進まないため中断しました"
            partialFailureReason = WatchHistorySyncFailureReason.INVALID_RESPONSE_OR_CURSOR
            break
        }
        if (!visitedCursors.add(next)) {
            incompleteReason = "ページ位置が循環したため中断しました"
            partialFailureReason = WatchHistorySyncFailureReason.INVALID_RESPONSE_OR_CURSOR
            break
        }
        cursor = next
    }

    return WatchHistoryPageFetchResult(
        candidates = candidatesByVideoId.values.toList(),
        completedAllPages = completedAllPages,
        excludedCount = excludedCount,
        duplicateCount = duplicateCount,
        incompleteReason = incompleteReason,
        partialFailureReason = partialFailureReason,
    )
}
