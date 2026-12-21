package com.github.stm7128.hycohyco.data.diagnostics

import java.io.IOException

/**
 * 診断ストアの初期化に失敗した際にプロセスを起動させ続けるための安全なフォールバック実装。
 *
 * 記録の保存・有効化・削除はいずれも実行せず、未捕捉例外ハンドラの登録も行わない。
 */
internal class UnavailableCrashDiagnosticsStore(
    override val appVersion: String = UNKNOWN_APP_VERSION,
    override val apiLevel: Int = 0,
) : CrashDiagnosticsStore {
    override val isAvailable: Boolean = false
    override fun currentGeneration(): Long = 0L
    override fun isEnabled(): Boolean = false
    override fun pendingFailure(): CrashDiagnosticsPendingFailure? = null
    override fun setEnabled(enabled: Boolean): Result<Unit> =
        Result.failure(IOException(UNAVAILABLE_MESSAGE))
    override fun readRecord(): CrashRecordReadResult = CrashRecordReadResult.ReadError
    override fun writeRecordDuringCrash(record: CrashDiagnosticRecord, expectedGeneration: Long): Boolean = false
    override fun writeRecord(record: CrashDiagnosticRecord): Result<Unit> =
        Result.failure(IOException(UNAVAILABLE_MESSAGE))
    override fun deleteRecord(): Result<Unit> =
        Result.failure(IOException(UNAVAILABLE_MESSAGE))
    override fun clearOnSessionChange(): Result<Unit> = Result.success(Unit)

    private companion object {
        const val UNAVAILABLE_MESSAGE = "クラッシュ診断の保存先を初期化できませんでした"
    }
}
