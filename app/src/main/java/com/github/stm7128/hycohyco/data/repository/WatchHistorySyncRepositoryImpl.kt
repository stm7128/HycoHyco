package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.data.api.CloudRateLimitGroup
import com.github.stm7128.hycohyco.data.api.CloudRateLimitTracker
import com.github.stm7128.hycohyco.data.api.NicoCloudHistoryApiClient
import com.github.stm7128.hycohyco.data.local.db.WatchHistorySyncStateDao
import com.github.stm7128.hycohyco.domain.model.CloudHistoryPage
import com.github.stm7128.hycohyco.domain.model.CloudWatchHistoryItem
import com.github.stm7128.hycohyco.domain.model.ImportedWatchHistoryRecord
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncFailureReason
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
import com.github.stm7128.hycohyco.util.safeLogW
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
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

    private val stateWriteMutex = Mutex()
    private val settingsVersionByAccount = ConcurrentHashMap<Long, AtomicLong>()
    private val stateUpdateSignal = MutableSharedFlow<Long>(replay = 1).apply { tryEmit(0L) }
    private val _syncProgress = MutableStateFlow(WatchHistorySyncProgress())
    override val syncProgress: StateFlow<WatchHistorySyncProgress> = _syncProgress.asStateFlow()

    private data class ActiveRun(
        val id: Long,
        val guard: SessionRequestGuard,
        val trigger: WatchHistorySyncTrigger,
        val job: Job?,
    )

    private val activeRun = AtomicReference<ActiveRun?>(null)
    private val runSequence = AtomicLong(0L)
    private val conditions = WatchHistorySyncConditions(
        accountSessionTracker, storage, isWifiConnected, ::currentSettingsVersion, ioDispatcher,
    )

    private fun currentSettingsVersion(accountId: Long): Long =
        settingsVersionByAccount.getOrPut(accountId) { AtomicLong(0L) }.get()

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
        stateWriteMutex.withLock {
            settingsVersionByAccount.getOrPut(accountId) { AtomicLong(0L) }.incrementAndGet()
            storage.updateSyncSettings(accountId, interval, wifiOnly)
        }
        stateUpdateSignal.emit(accountId)
    }

    override suspend fun cancelActiveSync() {
        activeRun.get()?.job?.cancel()
    }

    override suspend fun cancelSync(runId: Long) {
        activeRun.get()?.takeIf { it.id == runId }?.job?.cancel()
    }

    override suspend fun cancelSessionSync(sessionGeneration: Long) {
        activeRun.get()?.takeIf { it.guard.generation == sessionGeneration }?.job?.cancel()
    }

    override suspend fun cancelAutoSync() {
        val run = activeRun.get()
        if (run?.trigger == WatchHistorySyncTrigger.ON_LAUNCH || run?.trigger == WatchHistorySyncTrigger.PERIODIC) {
            run.job?.cancel()
        }
    }

    override suspend fun cancelAutoSync(sessionGeneration: Long) {
        val run = activeRun.get() ?: return
        if (run.guard.generation == sessionGeneration &&
            (run.trigger == WatchHistorySyncTrigger.ON_LAUNCH || run.trigger == WatchHistorySyncTrigger.PERIODIC)
        ) {
            run.job?.cancel()
        }
    }

    override suspend fun sync(
        trigger: WatchHistorySyncTrigger,
        fullReimport: Boolean,
        expectedSession: SessionRequestGuard?,
    ): WatchHistorySyncSummary {
        val guard = expectedSession ?: accountSessionTracker.currentGuard()
        val run = ActiveRun(runSequence.incrementAndGet(), guard, trigger, currentCoroutineContext()[Job])
        if (!activeRun.compareAndSet(null, run)) {
            return WatchHistorySyncSummary(
                status = WatchHistorySyncStatus.CANCELLED,
                message = "すでに同期を実行中です",
                failureReason = WatchHistorySyncFailureReason.ALREADY_RUNNING,
            )
        }
        try {
            if (!guard.isLoggedIn || !accountSessionTracker.matches(guard)) {
                return WatchHistorySyncSummary(
                    status = WatchHistorySyncStatus.FAILED,
                    message = "ログイン状態を確認してください",
                    requiresRelogin = true,
                    failureReason = WatchHistorySyncFailureReason.AUTH_REQUIRED,
                )
            }
            val initialVersion = currentSettingsVersion(guard.userId)
            conditions.validate(guard, trigger, initialVersion, checkWifi = true)

            _syncProgress.value = WatchHistorySyncProgress(
                isRunning = true, trigger = trigger, accountId = guard.userId,
                sessionGeneration = guard.generation, runId = run.id,
            )

            val result = executeSyncInternal(guard = guard, trigger = trigger, initialSettingsVersion = initialVersion, run = run)
            if (result.addedCount > 0 || result.updatedCount > 0) libraryRepository.notifyDataChanged()
            stateUpdateSignal.emit(guard.userId)
            return result
        } catch (e: SessionMismatchException) {
            return cancelledSummary(e.message ?: "アカウントが切り替わりました", WatchHistorySyncFailureReason.SESSION_MISMATCH)
        } catch (e: SyncConditionInvalidatedException) {
            return cancelledSummary(e.message ?: "自動同期の設定が変更されたため同期を中止しました", WatchHistorySyncFailureReason.CONDITION_INVALIDATED)
        } catch (e: WifiConstraintBlockedException) {
            return WatchHistorySyncSummary(
                status = WatchHistorySyncStatus.FAILED,
                message = e.message ?: "Wi-Fi 接続時のみ同期する設定のため送信を保留しました",
                failureReason = WatchHistorySyncFailureReason.WIFI_REQUIRED,
            )
        } catch (e: CancellationException) {
            try {
                withContext(NonCancellable + ioDispatcher) {
                    stateWriteMutex.withLock {
                        if (activeRun.get() === run && accountSessionTracker.matches(guard)) {
                            storage.recordOutcomeWithoutAdvancingSuccess(guard.userId, WatchHistorySyncStatus.CANCELLED, "同期を中止しました")
                            stateUpdateSignal.tryEmit(guard.userId)
                        }
                    }
                }
            } catch (_: Throwable) { }
            throw e
        } catch (e: Exception) {
            // DB 例外など想定外の失敗も、無言で伝播させず失敗として記録・返却する
            safeLogW(TAG, "視聴履歴の同期に失敗しました", e)
            val message = "視聴履歴の同期に失敗しました。しばらくしてから再試行してください"
            try {
                withContext(ioDispatcher) {
                    stateWriteMutex.withLock {
                        if (accountSessionTracker.matches(guard)) {
                            storage.recordOutcomeWithoutAdvancingSuccess(guard.userId, WatchHistorySyncStatus.FAILED, message)
                        }
                    }
                }
                stateUpdateSignal.tryEmit(guard.userId)
            } catch (recordError: CancellationException) { throw recordError
            } catch (recordError: Exception) {
                safeLogW(TAG, "同期失敗の記録に失敗しました", recordError)
            }
            return WatchHistorySyncSummary(
                status = WatchHistorySyncStatus.FAILED, message = message,
                failureReason = WatchHistorySyncFailureReason.TRANSIENT_ERROR,
            )
        } finally {
            if (activeRun.get() === run) {
                _syncProgress.value = WatchHistorySyncProgress()
                activeRun.compareAndSet(run, null)
            }
        }
    }

    private suspend fun executeSyncInternal(
        guard: SessionRequestGuard,
        trigger: WatchHistorySyncTrigger,
        initialSettingsVersion: Long,
        run: ActiveRun,
    ): WatchHistorySyncSummary {
        val fetched = fetchAllWatchHistoryPages(
            apiClient = apiClient,
            rateLimitTracker = rateLimitTracker,
            accountSessionTracker = accountSessionTracker,
            guard = guard,
            trigger = trigger,
            clockMs = clockMs,
            retryDelayMs = retryDelayMs,
            onProgress = {
                _syncProgress.value = it.copy(accountId = guard.userId, sessionGeneration = guard.generation, runId = run.id)
            },
            validateBeforeGet = { conditions.validate(guard, trigger, initialSettingsVersion, checkWifi = true) },
        )
        fetched.failureSummary?.let { failure ->
            withContext(ioDispatcher) {
                stateWriteMutex.withLock {
                    if (accountSessionTracker.matches(guard)) {
                        storage.recordOutcomeWithoutAdvancingSuccess(guard.userId, WatchHistorySyncStatus.FAILED, failure.message)
                    }
                }
            }
            return failure
        }

        conditions.verifyGuardOrThrow(guard)
        return withContext(ioDispatcher) {
            stateWriteMutex.withLock {
                conditions.validateInTx(guard, trigger, initialSettingsVersion, checkWifi = false)
                val committed = storage.commitSyncBatch(
                    accountId = guard.userId,
                    candidates = fetched.candidates,
                    completedAllPages = fetched.completedAllPages,
                    excludedCount = fetched.excludedCount,
                    duplicateCount = fetched.duplicateCount,
                    nowMs = clockMs(),
                    incompleteMessage = fetched.incompleteReason,
                )
                if (committed.failureReason == null && fetched.partialFailureReason != null) {
                    committed.copy(failureReason = fetched.partialFailureReason)
                } else {
                    committed
                }
            }
        }
    }

    private fun cancelledSummary(message: String, reason: WatchHistorySyncFailureReason) =
        WatchHistorySyncSummary(status = WatchHistorySyncStatus.CANCELLED, message = message, failureReason = reason)

    companion object {
        private const val TAG = "WatchHistorySync"
        const val SYNC_PAGE_SIZE = 50
        const val MAX_SYNC_PAGES = 100
        const val MAX_SYNC_ITEMS = 5000
        const val MAX_SYNC_DURATION_MS = 90_000L
        const val MAX_TRANSIENT_RETRIES = 2
        const val DEFAULT_RETRY_DELAY_MS = 1_000L
    }
}
