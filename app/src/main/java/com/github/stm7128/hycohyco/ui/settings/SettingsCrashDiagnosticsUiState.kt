package com.github.stm7128.hycohyco.ui.settings

import com.github.stm7128.hycohyco.data.diagnostics.CrashDiagnosticRecord
import com.github.stm7128.hycohyco.data.diagnostics.CrashDiagnosticsPendingFailure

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
    data object PendingDeletion : CrashDiagnosticsRecordState
}

/**
 * 設定画面「アプリ情報 → クラッシュ診断」の状態。
 *
 * 永続的な削除・無効化失敗（[pendingFailure]）と一時的な読込/操作エラー（[transientErrorMessage]）を分離し、
 * 再読込やシート再表示で再試行導線が消えないようにする。
 */
data class SettingsCrashDiagnosticsUiState(
    val isEnabled: Boolean = false,
    val isLoading: Boolean = true,
    val isBusy: Boolean = false,
    val isAvailable: Boolean = true,
    val recordState: CrashDiagnosticsRecordState = CrashDiagnosticsRecordState.Empty,
    val pendingFailure: CrashDiagnosticsPendingFailure? = null,
    val transientErrorMessage: String? = null,
    val statusMessage: String? = null,
    val isSheetVisible: Boolean = false,
    val isDeleteConfirmVisible: Boolean = false,
) {
    /** 保留中の無効化・削除失敗が存在するか。 */
    val pendingDeleteRetry: Boolean get() = pendingFailure != null

    /** 保留中の失敗種別に応じた表示文言。 */
    val pendingFailureMessage: String?
        get() = when (pendingFailure) {
            CrashDiagnosticsPendingFailure.RECORD_DELETE -> CrashDiagnosticsMessages.DELETE_FAILED
            CrashDiagnosticsPendingFailure.SESSION_DELETE -> CrashDiagnosticsMessages.SESSION_DELETE_FAILED
            CrashDiagnosticsPendingFailure.DISABLE_RECORD_DELETE -> CrashDiagnosticsMessages.DISABLE_RECORD_DELETE_FAILED
            CrashDiagnosticsPendingFailure.DISABLE_FLAG_SAVE -> CrashDiagnosticsMessages.DISABLE_FLAG_SAVE_FAILED
            CrashDiagnosticsPendingFailure.DISABLE_FLAG_AND_RECORD -> CrashDiagnosticsMessages.DISABLE_BOTH_FAILED
            null -> null
        }

    /** 保留中の失敗種別に応じた再試行ボタン文言。 */
    val pendingRetryLabel: String
        get() = when (pendingFailure) {
            CrashDiagnosticsPendingFailure.DISABLE_FLAG_SAVE -> "無効化を再試行"
            CrashDiagnosticsPendingFailure.DISABLE_FLAG_AND_RECORD -> "無効化と削除を再試行"
            else -> "削除を再試行"
        }

    /** 設定行の要約表示文言。 */
    val preferenceSummary: String
        get() = when {
            !isAvailable -> "利用不可（保存先の初期化失敗）"
            isLoading -> "読み込み中..."
            pendingFailure == CrashDiagnosticsPendingFailure.DISABLE_FLAG_SAVE ->
                "無効化状態の保存に失敗しました（タップして再試行）"
            pendingFailure == CrashDiagnosticsPendingFailure.DISABLE_FLAG_AND_RECORD ->
                "無効化と記録削除に失敗しました（タップして再試行）"
            pendingFailure != null ->
                "削除に失敗しました（タップして再試行）"
            !isEnabled -> "オフ（端末内保存・外部送信なし）"
            recordState is CrashDiagnosticsRecordState.Available -> "オン（直近の記録 1 件あり）"
            recordState is CrashDiagnosticsRecordState.CorruptedOrUnsupported -> "オン（破損した記録あり）"
            recordState is CrashDiagnosticsRecordState.PendingDeletion -> "オン（削除待ちの記録あり）"
            recordState is CrashDiagnosticsRecordState.ReadError -> "オン（記録の読み込み失敗）"
            else -> "オン（記録なし）"
        }
}

internal object CrashDiagnosticsMessages {
    const val UNAVAILABLE = "クラッシュ診断の保存先を初期化できなかったため利用できません。"
    const val READ_FAILED = "診断記録の読み込みに失敗しました。再試行してください。"
    const val ENABLED = "クラッシュ診断を有効にしました（端末内保存・外部送信なし）"
    const val DISABLED_AND_DELETED = "クラッシュ診断をオフにし、保存済みの記録を削除しました"
    const val ENABLE_FAILED = "クラッシュ診断の有効化を保存できませんでした。再試行してください。"
    const val DELETED = "診断記録を削除しました"
    const val DELETE_FAILED = "診断記録の削除に失敗しました。残存しているため非表示にし、再試行できます。"
    const val SESSION_DELETE_FAILED = "アカウント切替に伴う診断記録の削除に失敗しました。旧記録は非表示にしています。再試行してください。"
    const val DISABLE_RECORD_DELETE_FAILED = "診断を無効化しましたが記録の削除に失敗しました。旧記録は非表示にしています。再試行してください。"
    const val DISABLE_FLAG_SAVE_FAILED = "診断の無効化状態の保存に失敗しました（この起動中は停止しています）。再試行してください。"
    const val DISABLE_BOTH_FAILED = "診断の無効化保存と記録削除の両方に失敗しました（この起動中は停止・非表示にしています）。再試行してください。"
    const val SAMPLE_CREATED = "テスト用の合成診断記録を作成しました（クラッシュは発生していません）"
    const val SAMPLE_FAILED = "サンプル記録を作成できませんでした（診断をオンにしてください）。"
    const val COPIED = "コピーしました。貼り付け先からの削除は保証できません。"
}
