package com.github.stm7128.hycohyco.data.diagnostics

/**
 * 記録削除が保留されている契機。
 * アカウント ID・Cookie・時刻等の個人・端末識別情報は一切保持しない。
 */
enum class CrashRecordDeleteReason(internal val markerToken: String) {
    /** 利用者の手動操作による記録削除失敗。 */
    USER("record"),
    /** ログアウト・アカウント切替・再ログイン時の記録削除失敗。 */
    SESSION("session"),
    /** 診断無効化に伴う記録削除失敗。 */
    DISABLE("disable_record"),
}

/**
 * 永続化・削除処理で保留されている失敗種別。
 * 記録削除の失敗と無効化フラグの保存失敗を明確に区別する。
 */
enum class CrashDiagnosticsPendingFailure {
    /** 利用者の手動削除で記録ファイルが残存している。 */
    RECORD_DELETE,
    /** アカウント切替・ログアウト・再ログインに伴う削除で記録ファイルが残存している。 */
    SESSION_DELETE,
    /** 診断は無効化済みだが、保存済み記録の削除に失敗して残存している。 */
    DISABLE_RECORD_DELETE,
    /** 記録削除は完了（または記録なし）だが、無効化フラグの保存に失敗している。 */
    DISABLE_FLAG_SAVE,
    /** 無効化フラグの保存と記録ファイルの削除の両方に失敗している。 */
    DISABLE_FLAG_AND_RECORD,
}

/**
 * 永続状態（`delete_pending.flag`）へ保存する最小フラグ組。
 */
internal data class PendingMarkerState(
    val flagDisablePending: Boolean = false,
    val recordDeletePending: Boolean = false,
    val deleteReason: CrashRecordDeleteReason = CrashRecordDeleteReason.USER,
) {
    val isEmpty: Boolean get() = !flagDisablePending && !recordDeletePending

    fun toPendingFailure(): CrashDiagnosticsPendingFailure? = when {
        flagDisablePending && recordDeletePending -> CrashDiagnosticsPendingFailure.DISABLE_FLAG_AND_RECORD
        flagDisablePending -> CrashDiagnosticsPendingFailure.DISABLE_FLAG_SAVE
        recordDeletePending -> when (deleteReason) {
            CrashRecordDeleteReason.USER -> CrashDiagnosticsPendingFailure.RECORD_DELETE
            CrashRecordDeleteReason.SESSION -> CrashDiagnosticsPendingFailure.SESSION_DELETE
            CrashRecordDeleteReason.DISABLE -> CrashDiagnosticsPendingFailure.DISABLE_RECORD_DELETE
        }
        else -> null
    }

    fun toMarkerValue(): String = when {
        flagDisablePending && recordDeletePending -> MARKER_DISABLE_BOTH
        flagDisablePending -> MARKER_DISABLE_FLAG
        recordDeletePending -> deleteReason.markerToken
        else -> ""
    }

    companion object {
        private const val MARKER_DISABLE_FLAG = "disable_flag"
        private const val MARKER_DISABLE_BOTH = "disable_both"

        /**
         * マーカー文字列を解析する。未知・破損値は安全側（無効化・削除待ち）として扱う。
         */
        fun parseStrict(raw: String): PendingMarkerState = when (raw.trim()) {
            CrashRecordDeleteReason.USER.markerToken ->
                PendingMarkerState(recordDeletePending = true, deleteReason = CrashRecordDeleteReason.USER)
            CrashRecordDeleteReason.SESSION.markerToken ->
                PendingMarkerState(recordDeletePending = true, deleteReason = CrashRecordDeleteReason.SESSION)
            CrashRecordDeleteReason.DISABLE.markerToken ->
                PendingMarkerState(recordDeletePending = true, deleteReason = CrashRecordDeleteReason.DISABLE)
            MARKER_DISABLE_FLAG ->
                PendingMarkerState(flagDisablePending = true)
            MARKER_DISABLE_BOTH ->
                PendingMarkerState(flagDisablePending = true, recordDeletePending = true, deleteReason = CrashRecordDeleteReason.DISABLE)
            else ->
                // 破損・未知マーカーは旧記録露出と再有効化を防ぐためフェイルクローズにする。
                PendingMarkerState(flagDisablePending = true, recordDeletePending = true, deleteReason = CrashRecordDeleteReason.DISABLE)
        }
    }
}

/**
 * ストアの現在の永続状態・保留失敗を原子的に表すスナップショット。
 */
data class CrashDiagnosticsSnapshot(
    val isEnabled: Boolean = false,
    val recordResult: CrashRecordReadResult = CrashRecordReadResult.Empty,
    val pendingFailure: CrashDiagnosticsPendingFailure? = null,
    val storeGeneration: Long = 0L,
)

/**
 * プロセス寿命の共有コントローラが公開するクラッシュ診断状態。
 */
data class CrashDiagnosticsState(
    val isEnabled: Boolean = false,
    val recordResult: CrashRecordReadResult = CrashRecordReadResult.Empty,
    val pendingFailure: CrashDiagnosticsPendingFailure? = null,
    val isLoading: Boolean = true,
    val isMutating: Boolean = false,
    val isAvailable: Boolean = true,
    val storeGeneration: Long = 0L,
)
