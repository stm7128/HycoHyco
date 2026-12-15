package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.data.api.CloudRateLimitGroup
import com.github.stm7128.hycohyco.data.api.CloudRateLimitTracker
import com.github.stm7128.hycohyco.data.api.NicoApiException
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
import com.github.stm7128.hycohyco.domain.repository.WatchHistoryAutoSyncPolicy
import com.github.stm7128.hycohyco.domain.repository.WatchHistorySyncRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.session.SessionMismatchException
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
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

    private val activeSyncLock = AtomicBoolean(false)
    private val stateWriteMutex = Mutex()
    private val settingsVersionByAccount = ConcurrentHashMap<Long, AtomicLong>()
    private val stateUpdateSignal = MutableSharedFlow<Long>(replay = 1).apply { tryEmit(0L) }
    private val _syncProgress = MutableStateFlow(WatchHistorySyncProgress())
    override val syncProgress: StateFlow<WatchHistorySyncProgress> = _syncProgress.asStateFlow()

    @Volatile
    private var activeJob: Job? = null
    @Volatile
    private var activeTrigger: WatchHistorySyncTrigger? = null
    private val activeRunOwnerId = AtomicLong(0L)
    private val runSequence = AtomicLong(0L)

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
        activeJob?.cancel()
    }

    override suspend fun cancelAutoSync() {
        val trigger = activeTrigger
        if (trigger == WatchHistorySyncTrigger.ON_LAUNCH || trigger == WatchHistorySyncTrigger.PERIODIC) {
            activeJob?.cancel()
        }
    }

    override suspend fun sync(
        trigger: WatchHistorySyncTrigger,
        fullReimport: Boolean,
        expectedSession: SessionRequestGuard?,
    ): WatchHistorySyncSummary {
        if (!activeSyncLock.compareAndSet(false, true)) {
            return WatchHistorySyncSummary(
                status = WatchHistorySyncStatus.CANCELLED,
                message = "すでに同期を実行中です",
                failureReason = WatchHistorySyncFailureReason.ALREADY_RUNNING,
            )
        }
        val guard = expectedSession ?: accountSessionTracker.currentGuard()
        val runId = runSequence.incrementAndGet()
        activeRunOwnerId.set(runId)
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
            validateConditions(guard, trigger, initialVersion, checkWifi = true)

            activeTrigger = trigger
            activeJob = currentCoroutineContext()[Job]
            _syncProgress.value = WatchHistorySyncProgress(isRunning = true, trigger = trigger, pagesFetched = 0, itemsReceived = 0)

            val result = executeSyncInternal(guard = guard, trigger = trigger, initialSettingsVersion = initialVersion)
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
                        if (activeRunOwnerId.get() == runId && accountSessionTracker.matches(guard)) {
                            storage.recordOutcomeWithoutAdvancingSuccess(guard.userId, WatchHistorySyncStatus.CANCELLED, "同期を中止しました")
                            stateUpdateSignal.tryEmit(guard.userId)
                        }
                    }
                }
            } catch (_: Throwable) { }
            throw e
        } finally {
            if (activeRunOwnerId.compareAndSet(runId, 0L)) {
                activeJob = null
                activeTrigger = null
                _syncProgress.value = WatchHistorySyncProgress()
                activeSyncLock.set(false)
            }
        }
    }

    private suspend fun executeSyncInternal(
        guard: SessionRequestGuard,
        trigger: WatchHistorySyncTrigger,
        initialSettingsVersion: Long,
    ): WatchHistorySyncSummary {
        val fetched = fetchAllWatchHistoryPages(
            apiClient = apiClient,
            rateLimitTracker = rateLimitTracker,
            accountSessionTracker = accountSessionTracker,
            guard = guard,
            trigger = trigger,
            clockMs = clockMs,
            retryDelayMs = retryDelayMs,
            onProgress = { _syncProgress.value = it },
            validateBeforeGet = { validateConditions(guard, trigger, initialSettingsVersion, checkWifi = true) },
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

        verifyGuardOrThrow(guard)
        return withContext(ioDispatcher) {
            stateWriteMutex.withLock {
                validateConditionsInTx(guard, trigger, initialSettingsVersion, checkWifi = false)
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

    private suspend fun validateConditions(
        guard: SessionRequestGuard,
        trigger: WatchHistorySyncTrigger,
        initialSettingsVersion: Long,
        checkWifi: Boolean,
    ) {
        currentCoroutineContext().ensureActive()
        verifyGuardOrThrow(guard)
        withContext(ioDispatcher) { validateConditionsInTx(guard, trigger, initialSettingsVersion, checkWifi) }
    }

    private fun validateConditionsInTx(
        guard: SessionRequestGuard,
        trigger: WatchHistorySyncTrigger,
        initialSettingsVersion: Long,
        checkWifi: Boolean,
    ) {
        verifyGuardOrThrow(guard)
        val state = storage.getSyncState(guard.userId)
        val currentVersion = currentSettingsVersion(guard.userId)
        val invalidated = when (trigger) {
            WatchHistorySyncTrigger.ON_LAUNCH ->
                currentVersion != initialSettingsVersion || state.autoSyncInterval != WatchHistorySyncInterval.ON_LAUNCH
            WatchHistorySyncTrigger.PERIODIC ->
                currentVersion != initialSettingsVersion || WatchHistoryAutoSyncPolicy.resolvePeriodicHours(state.autoSyncInterval) == null
            else -> false
        }
        if (invalidated) throw SyncConditionInvalidatedException()
        if (checkWifi && !WatchHistoryAutoSyncPolicy.isWifiSatisfied(state.wifiOnly, isWifiConnected())) {
            throw WifiConstraintBlockedException()
        }
    }

    private fun verifyGuardOrThrow(guard: SessionRequestGuard) {
        if (!accountSessionTracker.matches(guard)) throw SessionMismatchException()
    }

    private fun cancelledSummary(message: String, reason: WatchHistorySyncFailureReason) =
        WatchHistorySyncSummary(status = WatchHistorySyncStatus.CANCELLED, message = message, failureReason = reason)

    companion object {
        const val SYNC_PAGE_SIZE = 50
        const val MAX_SYNC_PAGES = 100
        const val MAX_SYNC_ITEMS = 5000
        const val MAX_SYNC_DURATION_MS = 90_000L
        const val MAX_TRANSIENT_RETRIES = 2
        const val DEFAULT_RETRY_DELAY_MS = 1_000L
    }
}
