package com.github.stm7128.hycohyco.ui.settings

import com.github.stm7128.hycohyco.data.diagnostics.CrashDiagnosticRecord

/**
 * 端末内クラッシュ診断の保存済み記録表示状態。
 */
sealed interface CrashDiagnosticsRecordState {
    data object Empty : CrashDiagnosticsRecordState
    data class Available(
        val record: CrashDiagnosticRecord,
        val previewText: String,
    ) : CrashDiagnosticsRecordState
    data object CorruptedOrUnsupported : CrashDiagnosticsRecordState
    data object ReadError : CrashDiagnosticsRecordState
}

/**
 * 設定画面「アプリ情報 → クラッシュ診断」の状態。
 */
data class SettingsCrashDiagnosticsUiState(
    val isEnabled: Boolean = false,
    val isLoading: Boolean = true,
    val isBusy: Boolean = false,
    val recordState: CrashDiagnosticsRecordState = CrashDiagnosticsRecordState.Empty,
    val errorMessage: String? = null,
    val pendingDeleteRetry: Boolean = false,
    val statusMessage: String? = null,
    val isSheetVisible: Boolean = false,
    val isDeleteConfirmVisible: Boolean = false,
) {
    /** 設定行の要約表示文言。 */
    val preferenceSummary: String
        get() = when {
            isLoading -> "読み込み中..."
            pendingDeleteRetry -> "削除に失敗しました（タップして再試行）"
            !isEnabled -> "オフ（端末内保存・外部送信なし）"
            recordState is CrashDiagnosticsRecordState.Available -> "オン（直近の記録 1 件あり）"
            recordState is CrashDiagnosticsRecordState.CorruptedOrUnsupported -> "オン（破損した記録あり）"
            recordState is CrashDiagnosticsRecordState.ReadError -> "オン（記録の読み込み失敗）"
            else -> "オン（記録なし）"
        }
}

internal object CrashDiagnosticsMessages {
    const val READ_FAILED = "診断記録の読み込みに失敗しました。再試行してください。"
    const val ENABLED = "クラッシュ診断を有効にしました（端末内保存・外部送信なし）"
    const val DISABLED_AND_DELETED = "クラッシュ診断をオフにし、保存済みの記録を削除しました"
    const val ENABLE_FAILED = "クラッシュ診断の有効化を保存できませんでした。再試行してください。"
    const val DELETED = "診断記録を削除しました"
    const val DELETE_FAILED = "診断記録の削除に失敗しました。残存しているため再試行してください。"
    const val SESSION_DELETE_FAILED = "アカウント切替に伴う診断記録の削除に失敗しました。残存しているため再試行してください。"
    const val SAMPLE_CREATED = "テスト用の合成診断記録を作成しました（クラッシュは発生していません）"
    const val SAMPLE_FAILED = "サンプル記録を作成できませんでした（診断をオンにしてください）。"
    const val COPIED = "コピーしました。貼り付け先からの削除は保証できません。"
}
