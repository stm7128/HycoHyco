package com.github.stm7128.hycohyco.data.diagnostics

import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/** クラッシュ診断の操作完了結果。 */
sealed interface CrashDiagnosticsActionResult {
    data object Succeeded : CrashDiagnosticsActionResult
    data class Failed(val error: Throwable?) : CrashDiagnosticsActionResult
    data object Superseded : CrashDiagnosticsActionResult
}

/**
 * プロセス寿命でクラッシュ診断の設定・記録読込・変更・削除・セッション監視を一元管理するコントローラ。
 *
 * - 読込（`refreshJob`）と書込系（`mutationMutex`）を分離し、再読込で進行中の書込を中断しない
 * - `activeMutationCount` を `finally` で確実に減算し、取消・例外・世代不一致時も `isMutating` を残留させない
 * - `sessionEpoch` / `mutationRevision` / ストア世代照合により、古い読込・書込による記録復活を防ぐ
 */
class CrashDiagnosticsController(
    private val store: CrashDiagnosticsStore,
    private val scope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val refreshLock = Any()
    private val mutationMutex = Mutex()
    private val refreshSeq = AtomicLong(0L)
    private val mutationRevision = AtomicLong(0L)
    private val sessionEpoch = AtomicLong(0L)
    private val activeMutationCount = AtomicInteger(0)

    private var refreshJob: Job? = null
    private val sessionObserver = CrashDiagnosticsSessionObserver(scope) { clearOnSessionChange() }

    private val _state = MutableStateFlow(
        CrashDiagnosticsState(
            isAvailable = store.isAvailable,
            storeGeneration = store.currentGeneration(),
        ),
    )
    val state: StateFlow<CrashDiagnosticsState> = _state.asStateFlow()

    /** アカウント切替・ログアウト・明示的再ログインをプロセス寿命で監視する（重複呼び出しは無視）。 */
    fun startSessionObserver(tracker: AccountSessionTracker) {
        sessionObserver.start(tracker)
    }

    /** 保存済みの設定・記録・削除保留状態を非同期に再読み込みする（書込中は中断せず無視する）。 */
    fun refresh(): Job? {
        if (activeMutationCount.get() > 0) return null
        val opId = refreshSeq.incrementAndGet()
        val startMutationRev = mutationRevision.get()
        val startStoreGen = store.currentGeneration()
        synchronized(refreshLock) {
            refreshJob?.cancel()
            val job = scope.launch {
                _state.update { current ->
                    if (!isRefreshCurrent(opId, startMutationRev, startStoreGen)) current else current.copy(isLoading = true)
                }
                try {
                    val outcome = runIoSafely { store.readSnapshot() }
                    _state.update { current ->
                        if (!isRefreshCurrent(opId, startMutationRev, startStoreGen)) {
                            current
                        } else {
                            outcome.fold(
                                onSuccess = { snapshot ->
                                    current.copy(
                                        isEnabled = snapshot.isEnabled,
                                        recordResult = snapshot.recordResult,
                                        pendingFailure = snapshot.pendingFailure,
                                        isLoading = false,
                                        isAvailable = store.isAvailable,
                                        storeGeneration = snapshot.storeGeneration,
                                    )
                                },
                                onFailure = {
                                    current.copy(
                                        isLoading = false,
                                        recordResult = if (current.pendingFailure.isRecordQuarantined()) {
                                            CrashRecordReadResult.PendingDeletion
                                        } else {
                                            CrashRecordReadResult.ReadError
                                        },
                                    )
                                },
                            )
                        }
                    }
                } finally {
                    if (refreshSeq.get() == opId) {
                        _state.update { it.copy(isLoading = false) }
                    }
                }
            }
            refreshJob = job
            return job
        }
    }

    /** 診断機能の有効・無効を切り替える。無効化時は新規記録を停止し既存記録を削除する。 */
    fun setEnabled(
        enabled: Boolean,
        onComplete: (CrashDiagnosticsActionResult) -> Unit = {},
    ): Job = launchMutation(
        beforeLock = {
            _state.update {
                if (!enabled) {
                    it.copy(isEnabled = false, isLoading = false, isMutating = true, recordResult = CrashRecordReadResult.Empty)
                } else {
                    it.copy(isLoading = false, isMutating = true)
                }
            }
        },
        action = { startEpoch ->
            val result = runIoSafely { store.setEnabled(enabled) }.getOrElse { Result.failure(it) }
            applyPostMutationSnapshot(result, startEpoch, keepExistingPendingOnSnapshotFailure = true)
        },
        onComplete = onComplete,
    )

    /** 保存済みの診断記録を削除する。 */
    fun deleteRecord(
        reason: CrashRecordDeleteReason = CrashRecordDeleteReason.USER,
        onComplete: (CrashDiagnosticsActionResult) -> Unit = {},
    ): Job = launchMutation(
        beforeLock = {
            _state.update { it.copy(isLoading = false, isMutating = true, recordResult = CrashRecordReadResult.PendingDeletion) }
        },
        action = { startEpoch ->
            val result = runIoSafely { store.deleteRecord(reason) }.getOrElse { Result.failure(it) }
            applyPostMutationSnapshot(result, startEpoch)
        },
        onComplete = onComplete,
    )

    /** アカウント切替・ログアウト・再ログインに伴う記録破棄を実行する（失敗を認証処理へ波及させない）。 */
    fun clearOnSessionChange(
        onComplete: (CrashDiagnosticsActionResult) -> Unit = {},
    ): Job {
        sessionEpoch.incrementAndGet()
        return launchMutation(
            beforeLock = {
                _state.update { it.copy(isLoading = false, isMutating = true, recordResult = CrashRecordReadResult.PendingDeletion) }
            },
            action = { startEpoch ->
                val result = runIoSafely { store.clearOnSessionChange() }.getOrElse { Result.failure(it) }
                applyPostMutationSnapshot(result, startEpoch)
            },
            onComplete = onComplete,
        )
    }

    /** 保留中の無効化・削除失敗を種別に応じて再試行する。 */
    fun retryPendingFailure(onComplete: (CrashDiagnosticsActionResult) -> Unit = {}): Job =
        when (_state.value.pendingFailure) {
            CrashDiagnosticsPendingFailure.DISABLE_FLAG_SAVE,
            CrashDiagnosticsPendingFailure.DISABLE_RECORD_DELETE,
            CrashDiagnosticsPendingFailure.DISABLE_FLAG_AND_RECORD -> setEnabled(false, onComplete)
            CrashDiagnosticsPendingFailure.SESSION_DELETE -> deleteRecord(CrashRecordDeleteReason.SESSION, onComplete)
            CrashDiagnosticsPendingFailure.RECORD_DELETE -> deleteRecord(CrashRecordDeleteReason.USER, onComplete)
            null -> if (!_state.value.isEnabled) setEnabled(false, onComplete) else deleteRecord(CrashRecordDeleteReason.USER, onComplete)
        }

    /** デバッグビルド専用: クラッシュなしで合成サンプル記録を作成する。 */
    fun createDebugSample(onComplete: (CrashDiagnosticsActionResult) -> Unit = {}): Job = launchMutation(
        beforeLock = { _state.update { it.copy(isLoading = false, isMutating = true) } },
        action = { startEpoch ->
            if (sessionEpoch.get() != startEpoch) return@launchMutation CrashDiagnosticsActionResult.Superseded
            val sample = createSyntheticCrashDiagnosticSample(store.appVersion, store.apiLevel)
            val result = runIoSafely { store.writeRecord(sample) }.getOrElse { Result.failure(it) }
            applyPostMutationSnapshot(result, startEpoch)
        },
        onComplete = onComplete,
    )

    private fun launchMutation(
        beforeLock: () -> Unit,
        action: suspend (Long) -> CrashDiagnosticsActionResult,
        onComplete: (CrashDiagnosticsActionResult) -> Unit,
    ): Job {
        val startEpoch = sessionEpoch.get()
        mutationRevision.incrementAndGet()
        cancelActiveRefresh()
        activeMutationCount.incrementAndGet()
        beforeLock()
        return try {
            scope.launch {
                var result: CrashDiagnosticsActionResult = CrashDiagnosticsActionResult.Superseded
                try {
                    result = mutationMutex.withLock { action(startEpoch) }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (error: Throwable) {
                    result = CrashDiagnosticsActionResult.Failed(error)
                } finally {
                    finishMutation()
                }
                onComplete(result)
            }
        } catch (error: Throwable) {
            finishMutation()
            throw error
        }
    }

    private fun finishMutation() {
        if (activeMutationCount.decrementAndGet() <= 0) {
            _state.update { it.copy(isMutating = false, isLoading = false) }
        }
    }

    private suspend fun applyPostMutationSnapshot(
        result: Result<Unit>,
        startEpoch: Long,
        keepExistingPendingOnSnapshotFailure: Boolean = false,
    ): CrashDiagnosticsActionResult {
        val snapshot = runIoSafely { store.readSnapshot() }.getOrNull()
        val superseded = sessionEpoch.get() != startEpoch
        _state.update { current ->
            val nextPending = if (snapshot != null) {
                snapshot.pendingFailure
            } else if (keepExistingPendingOnSnapshotFailure) {
                current.pendingFailure
            } else {
                store.pendingFailure()
            }
            current.copy(
                isEnabled = snapshot?.isEnabled ?: store.isEnabled(),
                recordResult = when {
                    superseded && snapshot?.pendingFailure.isRecordQuarantined() -> CrashRecordReadResult.PendingDeletion
                    superseded -> CrashRecordReadResult.Empty
                    else -> snapshot?.recordResult ?: CrashRecordReadResult.ReadError
                },
                pendingFailure = nextPending,
                isLoading = false,
                isAvailable = store.isAvailable,
                storeGeneration = snapshot?.storeGeneration ?: store.currentGeneration(),
            )
        }
        return when {
            superseded -> CrashDiagnosticsActionResult.Superseded
            result.isSuccess -> CrashDiagnosticsActionResult.Succeeded
            else -> CrashDiagnosticsActionResult.Failed(result.exceptionOrNull())
        }
    }

    private fun cancelActiveRefresh() {
        refreshSeq.incrementAndGet()
        synchronized(refreshLock) {
            refreshJob?.cancel()
            refreshJob = null
        }
    }

    private fun isRefreshCurrent(opId: Long, startMutationRev: Long, startStoreGen: Long): Boolean =
        refreshSeq.get() == opId &&
            mutationRevision.get() == startMutationRev &&
            store.currentGeneration() == startStoreGen &&
            activeMutationCount.get() == 0

    private fun CrashDiagnosticsPendingFailure?.isRecordQuarantined(): Boolean =
        this != null && this != CrashDiagnosticsPendingFailure.DISABLE_FLAG_SAVE

    private suspend fun <T> runIoSafely(block: () -> T): Result<T> = try {
        Result.success(withContext(ioDispatcher) { block() })
    } catch (ce: CancellationException) {
        throw ce
    } catch (error: Throwable) {
        Result.failure(error)
    }
}
