package com.github.stm7128.hycohyco.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.stm7128.hycohyco.data.diagnostics.CrashDiagnosticsActionResult
import com.github.stm7128.hycohyco.data.diagnostics.CrashDiagnosticsController
import com.github.stm7128.hycohyco.data.diagnostics.CrashDiagnosticsPendingFailure
import com.github.stm7128.hycohyco.data.diagnostics.CrashDiagnosticsState
import com.github.stm7128.hycohyco.data.diagnostics.CrashRecordDeleteReason
import com.github.stm7128.hycohyco.data.diagnostics.CrashRecordReadResult
import com.github.stm7128.hycohyco.data.diagnostics.formatCrashDiagnosticForDisplay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 設定画面「クラッシュ診断」の UI 状態管理 ViewModel。
 *
 * - 永続化・削除・セッション監視・世代競合制御はプロセス共有の [CrashDiagnosticsController] が一元管理する
 * - 本 ViewModel は共有状態を購読し、シート開閉・確認ダイアログ・一時通知などの UI 状態のみを保持する
 * - 再読込（[refresh]）で進行中の書込操作をキャンセルせず、保留中の削除/無効化失敗表示を消さない
 */
class SettingsCrashDiagnosticsViewModel(
    private val controller: CrashDiagnosticsController,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        controller.state.value.toUiState(
            current = SettingsCrashDiagnosticsUiState(),
        ),
    )
    val uiState: StateFlow<SettingsCrashDiagnosticsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            controller.state.collect { shared ->
                _uiState.update { current -> shared.toUiState(current) }
            }
        }
        refresh()
    }

    /**
     * 保存済みの設定状態・記録・削除保留状態を再読み込みする。
     * 保留中の削除・無効化失敗（`pendingFailure`）は維持し、一時的な読込エラーのみ更新する。
     */
    fun refresh() {
        _uiState.update { it.copy(transientErrorMessage = null) }
        controller.refresh()
    }

    /** 診断機能の有効・無効を切り替える。無効化時は新規記録を停止し、既存記録を削除する。 */
    fun setEnabled(enabled: Boolean) {
        _uiState.update {
            it.copy(
                isDeleteConfirmVisible = if (!enabled) false else it.isDeleteConfirmVisible,
                transientErrorMessage = null,
                statusMessage = null,
            )
        }
        controller.setEnabled(enabled) { result ->
            when (result) {
                CrashDiagnosticsActionResult.Succeeded -> {
                    _uiState.update {
                        it.copy(
                            transientErrorMessage = null,
                            statusMessage = if (enabled) {
                                CrashDiagnosticsMessages.ENABLED
                            } else {
                                CrashDiagnosticsMessages.DISABLED_AND_DELETED
                            },
                        )
                    }
                }
                is CrashDiagnosticsActionResult.Failed -> {
                    if (enabled) {
                        _uiState.update { it.copy(transientErrorMessage = CrashDiagnosticsMessages.ENABLE_FAILED) }
                    }
                }
                CrashDiagnosticsActionResult.Superseded -> Unit
            }
        }
    }

    /** 保存済みの診断記録を削除する。 */
    fun deleteRecord() {
        _uiState.update {
            it.copy(isDeleteConfirmVisible = false, transientErrorMessage = null, statusMessage = null)
        }
        controller.deleteRecord(CrashRecordDeleteReason.USER) { result ->
            if (result is CrashDiagnosticsActionResult.Succeeded) {
                _uiState.update {
                    it.copy(transientErrorMessage = null, statusMessage = CrashDiagnosticsMessages.DELETED)
                }
            }
        }
    }

    /** 保留中の無効化・削除失敗を実際の失敗種別に応じて再試行する。 */
    fun retryPendingDelete() {
        val pendingBefore = controller.state.value.pendingFailure
        val wasDisableRetry = pendingBefore == CrashDiagnosticsPendingFailure.DISABLE_FLAG_SAVE ||
            pendingBefore == CrashDiagnosticsPendingFailure.DISABLE_RECORD_DELETE ||
            pendingBefore == CrashDiagnosticsPendingFailure.DISABLE_FLAG_AND_RECORD ||
            (pendingBefore == null && !controller.state.value.isEnabled)
        _uiState.update { it.copy(transientErrorMessage = null, statusMessage = null) }
        controller.retryPendingFailure { result ->
            if (result is CrashDiagnosticsActionResult.Succeeded) {
                _uiState.update {
                    it.copy(
                        transientErrorMessage = null,
                        statusMessage = if (wasDisableRetry) {
                            CrashDiagnosticsMessages.DISABLED_AND_DELETED
                        } else {
                            CrashDiagnosticsMessages.DELETED
                        },
                    )
                }
            }
        }
    }

    /** デバッグビルド専用: クラッシュを発生させずに合成サンプル記録を保存する。 */
    fun createDebugSample() {
        _uiState.update { it.copy(transientErrorMessage = null, statusMessage = null) }
        controller.createDebugSample { result ->
            when (result) {
                CrashDiagnosticsActionResult.Succeeded -> {
                    _uiState.update {
                        it.copy(transientErrorMessage = null, statusMessage = CrashDiagnosticsMessages.SAMPLE_CREATED)
                    }
                }
                is CrashDiagnosticsActionResult.Failed -> {
                    _uiState.update { it.copy(transientErrorMessage = CrashDiagnosticsMessages.SAMPLE_FAILED) }
                }
                CrashDiagnosticsActionResult.Superseded -> Unit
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
        val recordState = _uiState.value.recordState
        if (recordState is CrashDiagnosticsRecordState.Available ||
            recordState is CrashDiagnosticsRecordState.CorruptedOrUnsupported
        ) {
            _uiState.update { it.copy(isDeleteConfirmVisible = true) }
        }
    }

    fun dismissDeleteConfirm() {
        _uiState.update { it.copy(isDeleteConfirmVisible = false) }
    }

    fun onPreviewCopied() {
        if (_uiState.value.recordState is CrashDiagnosticsRecordState.Available) {
            _uiState.update { it.copy(statusMessage = CrashDiagnosticsMessages.COPIED) }
        }
    }

    private fun CrashDiagnosticsState.toUiState(
        current: SettingsCrashDiagnosticsUiState,
    ): SettingsCrashDiagnosticsUiState {
        val mappedRecord = recordResult.toRecordState()
        val canShowDeleteDialog = mappedRecord is CrashDiagnosticsRecordState.Available ||
            mappedRecord is CrashDiagnosticsRecordState.CorruptedOrUnsupported
        return current.copy(
            isEnabled = isEnabled,
            isLoading = isLoading,
            isBusy = isMutating,
            isAvailable = isAvailable,
            recordState = mappedRecord,
            pendingFailure = pendingFailure,
            transientErrorMessage = when {
                !isAvailable -> CrashDiagnosticsMessages.UNAVAILABLE
                mappedRecord is CrashDiagnosticsRecordState.ReadError -> CrashDiagnosticsMessages.READ_FAILED
                else -> current.transientErrorMessage
            },
            isDeleteConfirmVisible = current.isDeleteConfirmVisible && canShowDeleteDialog && !isMutating,
        )
    }

    private fun CrashRecordReadResult.toRecordState(): CrashDiagnosticsRecordState = when (this) {
        CrashRecordReadResult.Empty -> CrashDiagnosticsRecordState.Empty
        is CrashRecordReadResult.Valid -> CrashDiagnosticsRecordState.Available(
            record = record,
            previewText = formatCrashDiagnosticForDisplay(record),
        )
        CrashRecordReadResult.CorruptedOrUnsupported -> CrashDiagnosticsRecordState.CorruptedOrUnsupported
        CrashRecordReadResult.ReadError -> CrashDiagnosticsRecordState.ReadError
        CrashRecordReadResult.PendingDeletion -> CrashDiagnosticsRecordState.PendingDeletion
    }
}
