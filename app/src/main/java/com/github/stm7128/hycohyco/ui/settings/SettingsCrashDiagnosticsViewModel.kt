package com.github.stm7128.hycohyco.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.stm7128.hycohyco.data.diagnostics.CrashDiagnosticsStore
import com.github.stm7128.hycohyco.data.diagnostics.CrashRecordReadResult
import com.github.stm7128.hycohyco.data.diagnostics.createSyntheticCrashDiagnosticSample
import com.github.stm7128.hycohyco.data.diagnostics.formatCrashDiagnosticForDisplay
import com.github.stm7128.hycohyco.data.diagnostics.isRealAccountTransition
import com.github.stm7128.hycohyco.domain.session.AccountSessionState
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

/**
 * 設定画面「クラッシュ診断」の状態管理 ViewModel。
 *
 * - 通常の入出力は [ioDispatcher] 上で非同期実行し、[CancellationException] は再送出する
 * - 無効化時は新規記録を停止したうえで保存済み記録を削除する
 * - ログアウト・アカウント切替時は表示状態と記録を破棄し、削除失敗をセッション処理へ波及させない
 * - [stateGeneration] とストア世代の照合により、古い読込・書込結果の復活を防ぐ
 */
class SettingsCrashDiagnosticsViewModel(
    private val store: CrashDiagnosticsStore,
    private val accountSessionTracker: AccountSessionTracker? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val stateGeneration = AtomicLong(0L)
    private var activeOperationJob: Job? = null

    private val _uiState = MutableStateFlow(SettingsCrashDiagnosticsUiState())
    val uiState: StateFlow<SettingsCrashDiagnosticsUiState> = _uiState.asStateFlow()

    init {
        refresh()
        accountSessionTracker?.let(::observeSessionChanges)
    }

    /** 保存済みの設定状態と診断記録を再読み込みする。 */
    fun refresh() {
        val storeGen = store.currentGeneration()
        launchExclusive(checkStoreGen = storeGen) { opGen ->
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val pair = runIoSafely { store.isEnabled() to store.readRecord() }
            if (!isCurrent(opGen, storeGen)) return@launchExclusive
            pair.fold(
                onSuccess = { (enabled, readResult) ->
                    _uiState.update {
                        it.copy(
                            isEnabled = enabled,
                            isLoading = false,
                            recordState = readResult.toRecordState(),
                            errorMessage = if (readResult is CrashRecordReadResult.ReadError) {
                                MSG_READ_FAILED
                            } else {
                                it.errorMessage
                            },
                        )
                    }
                },
                onFailure = {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            recordState = CrashDiagnosticsRecordState.ReadError,
                            errorMessage = MSG_READ_FAILED,
                        )
                    }
                },
            )
        }
    }

    /** 診断機能の有効・無効を切り替える。無効化時は新規記録を停止し、既存記録を削除する。 */
    fun setEnabled(enabled: Boolean) {
        launchExclusive { opGen ->
            _uiState.update {
                if (!enabled) {
                    it.copy(
                        isEnabled = false,
                        isLoading = false,
                        isBusy = true,
                        recordState = CrashDiagnosticsRecordState.Empty,
                        isDeleteConfirmVisible = false,
                        errorMessage = null,
                        statusMessage = null,
                    )
                } else {
                    it.copy(isBusy = true, errorMessage = null, statusMessage = null)
                }
            }
            val outcome = runIoSafely {
                val res = store.setEnabled(enabled)
                val read = if (enabled && res.isSuccess) store.readRecord() else null
                Triple(res, store.isEnabled(), read)
            }
            if (stateGeneration.get() != opGen) return@launchExclusive

            val (result, actualEnabled, readResult) = outcome.getOrElse { error ->
                Triple(Result.failure<Unit>(error), store.isEnabled(), null)
            }
            if (result.isSuccess) {
                _uiState.update {
                    it.copy(
                        isEnabled = actualEnabled,
                        isLoading = false,
                        isBusy = false,
                        recordState = readResult?.toRecordState() ?: CrashDiagnosticsRecordState.Empty,
                        errorMessage = null,
                        pendingDeleteRetry = false,
                        statusMessage = if (enabled) MSG_ENABLED else MSG_DISABLED_AND_DELETED,
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        isEnabled = actualEnabled,
                        isLoading = false,
                        isBusy = false,
                        errorMessage = if (!enabled) {
                            result.exceptionOrNull()?.message ?: MSG_DELETE_FAILED
                        } else {
                            MSG_ENABLE_FAILED
                        },
                        pendingDeleteRetry = !enabled,
                    )
                }
            }
        }
    }

    /** 保存済みの診断記録を削除する。 */
    fun deleteRecord() {
        launchExclusive { opGen ->
            _uiState.update {
                it.copy(isBusy = true, isDeleteConfirmVisible = false, errorMessage = null, statusMessage = null)
            }
            val result = runIoSafely { store.deleteRecord() }.getOrElse { Result.failure(it) }
            if (stateGeneration.get() != opGen) return@launchExclusive
            _uiState.update {
                if (result.isSuccess) {
                    it.copy(
                        isBusy = false,
                        recordState = CrashDiagnosticsRecordState.Empty,
                        errorMessage = null,
                        pendingDeleteRetry = false,
                        statusMessage = MSG_DELETED,
                    )
                } else {
                    it.copy(isBusy = false, errorMessage = MSG_DELETE_FAILED, pendingDeleteRetry = true)
                }
            }
        }
    }

    /** 失敗した無効化・削除処理を再試行する。 */
    fun retryPendingDelete() {
        if (!_uiState.value.isEnabled) setEnabled(false) else deleteRecord()
    }

    /** デバッグビルド専用: クラッシュを発生させずに合成サンプル記録を保存する。 */
    fun createDebugSample() {
        launchExclusive { opGen ->
            _uiState.update { it.copy(isBusy = true, errorMessage = null, statusMessage = null) }
            val outcome = runIoSafely {
                val sample = createSyntheticCrashDiagnosticSample(store.appVersion, store.apiLevel)
                val writeResult = store.writeRecord(sample)
                val readResult = if (writeResult.isSuccess) store.readRecord() else null
                writeResult to readResult
            }
            if (stateGeneration.get() != opGen) return@launchExclusive
            val (writeResult, readResult) = outcome.getOrElse { Result.failure<Unit>(it) to null }
            _uiState.update {
                if (writeResult.isSuccess && readResult != null) {
                    it.copy(
                        isBusy = false,
                        recordState = readResult.toRecordState(),
                        pendingDeleteRetry = false,
                        statusMessage = MSG_SAMPLE_CREATED,
                    )
                } else {
                    it.copy(isBusy = false, errorMessage = MSG_SAMPLE_FAILED)
                }
            }
        }
    }

    fun openSheet() {
        _uiState.update { it.copy(isSheetVisible = true, statusMessage = null) }
        refresh()
    }

    fun dismissSheet() {
        _uiState.update { it.copy(isSheetVisible = false, isDeleteConfirmVisible = false, statusMessage = null) }
    }

    fun requestDeleteConfirm() {
        _uiState.update { it.copy(isDeleteConfirmVisible = true) }
    }

    fun dismissDeleteConfirm() {
        _uiState.update { it.copy(isDeleteConfirmVisible = false) }
    }

    fun onPreviewCopied() {
        _uiState.update { it.copy(statusMessage = MSG_COPIED) }
    }

    private fun observeSessionChanges(tracker: AccountSessionTracker) {
        viewModelScope.launch {
            var initialized = false
            var lastSession: AccountSessionState? = null
            var lastExplicitCount = 0L

            combine(tracker.state, tracker.explicitTransitionCount) { s, c -> s to c }
                .collect { (sessionState, explicitCount) ->
                    if (!initialized) {
                        initialized = true
                        lastSession = sessionState
                        lastExplicitCount = explicitCount
                        return@collect
                    }
                    val shouldClear = isRealAccountTransition(lastSession, sessionState, lastExplicitCount, explicitCount)
                    lastSession = sessionState
                    lastExplicitCount = explicitCount
                    if (shouldClear) handleAccountTransition()
                }
        }
    }

    private fun handleAccountTransition() {
        launchExclusive { opGen ->
            _uiState.update {
                it.copy(
                    recordState = CrashDiagnosticsRecordState.Empty,
                    isDeleteConfirmVisible = false,
                    isLoading = false,
                    isBusy = false,
                    statusMessage = null,
                )
            }
            val result = runIoSafely { store.clearOnSessionChange() }.getOrElse { Result.failure(it) }
            if (stateGeneration.get() != opGen) return@launchExclusive
            _uiState.update {
                if (result.isFailure) {
                    it.copy(errorMessage = MSG_SESSION_DELETE_FAILED, pendingDeleteRetry = true)
                } else {
                    it.copy(errorMessage = null, pendingDeleteRetry = false)
                }
            }
        }
    }

    private fun launchExclusive(checkStoreGen: Long? = null, block: suspend (Long) -> Unit) {
        val opGen = stateGeneration.incrementAndGet()
        activeOperationJob?.cancel()
        activeOperationJob = viewModelScope.launch {
            if (checkStoreGen != null && !isCurrent(opGen, checkStoreGen)) return@launch
            block(opGen)
        }
    }

    private suspend fun <T> runIoSafely(block: () -> T): Result<T> = try {
        Result.success(withContext(ioDispatcher) { block() })
    } catch (ce: CancellationException) {
        throw ce
    } catch (error: Throwable) {
        Result.failure(error)
    }

    private fun isCurrent(opGen: Long, storeGen: Long): Boolean =
        stateGeneration.get() == opGen && store.currentGeneration() == storeGen

    private fun CrashRecordReadResult.toRecordState(): CrashDiagnosticsRecordState = when (this) {
        CrashRecordReadResult.Empty -> CrashDiagnosticsRecordState.Empty
        is CrashRecordReadResult.Valid -> CrashDiagnosticsRecordState.Available(
            record = record,
            previewText = formatCrashDiagnosticForDisplay(record),
        )
        CrashRecordReadResult.CorruptedOrUnsupported -> CrashDiagnosticsRecordState.CorruptedOrUnsupported
        CrashRecordReadResult.ReadError -> CrashDiagnosticsRecordState.ReadError
    }

    private companion object {
        const val MSG_READ_FAILED = "診断記録の読み込みに失敗しました。再試行してください。"
        const val MSG_ENABLED = "クラッシュ診断を有効にしました（端末内保存・外部送信なし）"
        const val MSG_DISABLED_AND_DELETED = "クラッシュ診断をオフにし、保存済みの記録を削除しました"
        const val MSG_ENABLE_FAILED = "クラッシュ診断の有効化を保存できませんでした。再試行してください。"
        const val MSG_DELETED = "診断記録を削除しました"
        const val MSG_DELETE_FAILED = "診断記録の削除に失敗しました。残存しているため再試行してください。"
        const val MSG_SESSION_DELETE_FAILED = "アカウント切替に伴う診断記録の削除に失敗しました。残存しているため再試行してください。"
        const val MSG_SAMPLE_CREATED = "テスト用の合成診断記録を作成しました（クラッシュは発生していません）"
        const val MSG_SAMPLE_FAILED = "サンプル記録を作成できませんでした（診断をオンにしてください）。"
        const val MSG_COPIED = "コピーしました。貼り付け先からの削除は保証できません。"
    }
}
