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
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncProgress
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncState
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncStatus
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncSummary
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncTrigger
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import com.github.stm7128.hycohyco.domain.repository.WatchHistorySyncRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.session.SessionMismatchException
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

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

private class DaoWatchHistorySyncStorage(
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

/**
 * クラウド視聴履歴の一方向取り込み・差分同期リポジトリ実装。
 */
class WatchHistorySyncRepositoryImpl internal constructor(
    private val apiClient: NicoCloudHistoryApiClient,
    private val storage: WatchHistorySyncStorage,
    private val libraryRepository: LibraryRepository,
    private val accountSessionTracker: AccountSessionTracker,
    private val rateLimitTracker: CloudRateLimitTracker,
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val retryDelayMs: Long = DEFAULT_RETRY_DELAY_MS,
    private val isWifiConnected: () -> Boolean = { true },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : WatchHistorySyncRepository {

    constructor(
        apiClient: NicoCloudHistoryApiClient,
        syncStateDao: WatchHistorySyncStateDao,
        libraryRepository: LibraryRepository,
        accountSessionTracker: AccountSessionTracker,
        rateLimitTracker: CloudRateLimitTracker,
        isWifiConnected: () -> Boolean = { true },
    ) : this(
        apiClient = apiClient,
        storage = DaoWatchHistorySyncStorage(syncStateDao),
        libraryRepository = libraryRepository,
        accountSessionTracker = accountSessionTracker,
        rateLimitTracker = rateLimitTracker,
        isWifiConnected = isWifiConnected,
    )

    private val syncMutex = Mutex()
    private val stateUpdateSignal = MutableSharedFlow<Long>(replay = 1).apply { tryEmit(0L) }
    private val _syncProgress = MutableStateFlow(WatchHistorySyncProgress())
    override val syncProgress: StateFlow<WatchHistorySyncProgress> = _syncProgress.asStateFlow()

    @Volatile
    private var activeJob: Job? = null

    override fun observeSyncState(accountId: Long): Flow<WatchHistorySyncState> = flow {
        emit(storage.getSyncState(accountId))
        stateUpdateSignal.collect { updatedAccountId ->
            if (updatedAccountId == 0L || updatedAccountId == accountId) {
                emit(storage.getSyncState(accountId))
            }
        }
    }.flowOn(ioDispatcher)

    override suspend fun getSyncState(accountId: Long): WatchHistorySyncState = withContext(ioDispatcher) {
        storage.getSyncState(accountId)
    }

    override suspend fun updateSyncSettings(
        accountId: Long,
        interval: WatchHistorySyncInterval,
        wifiOnly: Boolean,
    ) = withContext(ioDispatcher) {
        storage.updateSyncSettings(accountId, interval, wifiOnly)
        stateUpdateSignal.emit(accountId)
    }

    override suspend fun cancelActiveSync() {
        activeJob?.cancel()
    }

    override suspend fun sync(
        trigger: WatchHistorySyncTrigger,
        fullReimport: Boolean,
        expectedSession: SessionRequestGuard?,
    ): WatchHistorySyncSummary = syncMutex.withLock {
        val guard = expectedSession ?: accountSessionTracker.currentGuard()
        if (!guard.isLoggedIn || !accountSessionTracker.matches(guard)) {
            return WatchHistorySyncSummary(
                status = WatchHistorySyncStatus.FAILED,
                message = "ログイン状態を確認してください",
                requiresRelogin = true,
            )
        }
        val currentSyncState = withContext(ioDispatcher) { storage.getSyncState(guard.userId) }
        if (currentSyncState.wifiOnly && !isWifiConnected()) {
            return WatchHistorySyncSummary(
                status = WatchHistorySyncStatus.FAILED,
                message = "Wi-Fi 接続時のみ同期する設定のため送信を保留しました",
            )
        }

        activeJob = currentCoroutineContext()[Job]
        _syncProgress.value = WatchHistorySyncProgress(isRunning = true, trigger = trigger, pagesFetched = 0, itemsReceived = 0)

        try {
            val result = executeSyncInternal(guard = guard, trigger = trigger)
            if (result.addedCount > 0 || result.updatedCount > 0) {
                libraryRepository.notifyDataChanged()
            }
            stateUpdateSignal.emit(guard.userId)
            result
        } catch (e: SessionMismatchException) {
            WatchHistorySyncSummary(
                status = WatchHistorySyncStatus.CANCELLED,
                message = e.message ?: "アカウントが切り替わりました",
            )
        } catch (e: CancellationException) {
            withContext(ioDispatcher) {
                if (accountSessionTracker.matches(guard)) {
                    storage.recordOutcomeWithoutAdvancingSuccess(
                        guard.userId,
                        WatchHistorySyncStatus.CANCELLED,
                        "同期を中止しました",
                    )
                    stateUpdateSignal.tryEmit(guard.userId)
                }
            }
            throw e
        } finally {
            activeJob = null
            _syncProgress.value = WatchHistorySyncProgress()
        }
    }

    private suspend fun executeSyncInternal(
        guard: SessionRequestGuard,
        trigger: WatchHistorySyncTrigger,
    ): WatchHistorySyncSummary {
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

        while (true) {
            verifyGuardOrThrow(guard)
            if (pagesFetched >= MAX_SYNC_PAGES || itemsReceived >= MAX_SYNC_ITEMS || (clockMs() - startMs) >= MAX_SYNC_DURATION_MS) {
                incompleteReason = "取得上限に達したため一部のみ反映しました"
                break
            }

            val page = fetchPageWithRetry(guard, cursor).getOrElse { err ->
                if (err is SessionMismatchException) {
                    return WatchHistorySyncSummary(status = WatchHistorySyncStatus.CANCELLED, message = err.message ?: "アカウントが切り替わりました")
                }
                val apiEx = err as? NicoApiException
                val requiresRelogin = apiEx?.statusCode == 401 || apiEx?.statusCode == 403
                val message = when {
                    requiresRelogin -> "セッションの有効期限が切れました。再ログインしてください"
                    apiEx?.statusCode == 429 -> apiEx.message ?: "レート制限中です。しばらく待ってから再試行してください"
                    else -> err.localizedMessage ?: "視聴履歴の取得に失敗しました"
                }
                withContext(ioDispatcher) {
                    if (accountSessionTracker.matches(guard)) {
                        storage.recordOutcomeWithoutAdvancingSuccess(guard.userId, WatchHistorySyncStatus.FAILED, message)
                    }
                }
                return WatchHistorySyncSummary(
                    status = WatchHistorySyncStatus.FAILED,
                    excludedCount = excludedCount,
                    duplicateCount = duplicateCount,
                    message = message,
                    requiresRelogin = requiresRelogin,
                    retryAfterSeconds = apiEx?.retryAfterSeconds,
                )
            }

            verifyGuardOrThrow(guard)
            pagesFetched++
            itemsReceived += page.rawItemCount
            excludedCount += page.excludedCount
            _syncProgress.value = WatchHistorySyncProgress(
                isRunning = true,
                trigger = trigger,
                pagesFetched = pagesFetched,
                itemsReceived = itemsReceived,
            )

            val nowMs = clockMs()
            for (item in page.items) {
                val watchedAtMs = item.viewedAtEpochMs
                if (watchedAtMs == null) {
                    excludedCount++
                    continue
                }
                val record = toImportedRecord(guard.userId, item, watchedAtMs, nowMs)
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
                break
            }
            if (!visitedCursors.add(next)) {
                incompleteReason = "ページ位置が循環したため中断しました"
                break
            }
            cursor = next
        }

        verifyGuardOrThrow(guard)
        return withContext(ioDispatcher) {
            verifyGuardOrThrow(guard)
            storage.commitSyncBatch(
                accountId = guard.userId,
                candidates = candidatesByVideoId.values.toList(),
                completedAllPages = completedAllPages,
                excludedCount = excludedCount,
                duplicateCount = duplicateCount,
                nowMs = clockMs(),
                incompleteMessage = incompleteReason,
            )
        }
    }

    private suspend fun fetchPageWithRetry(
        guard: SessionRequestGuard,
        cursor: String?,
    ): Result<CloudHistoryPage<CloudWatchHistoryItem>> {
        var attempt = 0
        while (true) {
            verifyGuardOrThrow(guard)
            try {
                rateLimitTracker.checkAllowed(guard.generation, CloudRateLimitGroup.WATCH_HISTORY)
            } catch (e: NicoApiException) {
                return Result.failure(e)
            }

            val result = apiClient.fetchWatchHistory(
                userSessionCookie = guard.sessionCookie,
                cursor = cursor,
                limit = SYNC_PAGE_SIZE,
            )
            if (result.isSuccess) return result

            val err = result.exceptionOrNull()!!
            if (err is CancellationException) throw err
            val apiEx = err as? NicoApiException
            if (apiEx?.statusCode == 429) {
                rateLimitTracker.recordRateLimit(guard.generation, CloudRateLimitGroup.WATCH_HISTORY, apiEx.retryAfterSeconds)
                return result
            }
            if (apiEx?.statusCode == 401 || apiEx?.statusCode == 403) {
                return result
            }
            val retryable = apiEx == null || apiEx.statusCode >= 500
            if (!retryable || attempt >= MAX_TRANSIENT_RETRIES) {
                return result
            }
            attempt++
            if (retryDelayMs > 0L) {
                delay(retryDelayMs)
            }
            verifyGuardOrThrow(guard)
        }
    }

    private fun verifyGuardOrThrow(guard: SessionRequestGuard) {
        if (!accountSessionTracker.matches(guard)) {
            throw SessionMismatchException()
        }
    }

    private fun toImportedRecord(
        accountId: Long,
        item: CloudWatchHistoryItem,
        watchedAtMs: Long,
        importedAtMs: Long,
    ): ImportedWatchHistoryRecord {
        val video = item.video
        val contentType = when {
            video.isShort -> WatchHistoryContentType.SHORT
            item.isContentTypeExplicit -> WatchHistoryContentType.LONG
            else -> WatchHistoryContentType.UNKNOWN
        }
        return ImportedWatchHistoryRecord(
            accountId = accountId,
            videoId = video.contentId,
            title = video.title,
            thumbnailUrl = video.thumbnailUrl,
            durationMs = (video.lengthSeconds.toLong().coerceAtLeast(0L)) * 1000L,
            lastPositionMs = item.playbackPositionMs ?: 0L,
            hasPlaybackPosition = item.hasPlaybackPosition,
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

    companion object {
        const val SYNC_PAGE_SIZE = 50
        const val MAX_SYNC_PAGES = 100
        const val MAX_SYNC_ITEMS = 5000
        const val MAX_SYNC_DURATION_MS = 90_000L
        const val MAX_TRANSIENT_RETRIES = 2
        const val DEFAULT_RETRY_DELAY_MS = 1_000L
    }
}
