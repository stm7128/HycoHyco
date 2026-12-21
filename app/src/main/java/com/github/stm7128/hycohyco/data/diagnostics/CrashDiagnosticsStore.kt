package com.github.stm7128.hycohyco.data.diagnostics

import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.ReentrantLock

/**
 * 端末内クラッシュ診断の設定フラグ・直近 1 件レコード・削除保留状態のストア契約。
 */
interface CrashDiagnosticsStore {
    val appVersion: String
    val apiLevel: Int

    /** 診断保存先が利用可能か（初期化失敗時のフォールバック実装は false）。 */
    val isAvailable: Boolean get() = true

    fun currentGeneration(): Long
    fun isEnabled(): Boolean
    fun pendingFailure(): CrashDiagnosticsPendingFailure?
    fun setEnabled(enabled: Boolean): Result<Unit>
    fun readRecord(): CrashRecordReadResult
    fun readSnapshot(): CrashDiagnosticsSnapshot = CrashDiagnosticsSnapshot(
        isEnabled = isEnabled(),
        recordResult = readRecord(),
        pendingFailure = pendingFailure(),
        storeGeneration = currentGeneration(),
    )
    fun writeRecordDuringCrash(record: CrashDiagnosticRecord, expectedGeneration: Long): Boolean
    fun writeRecord(record: CrashDiagnosticRecord): Result<Unit>
    fun deleteRecord(): Result<Unit>
    fun deleteRecord(reason: CrashRecordDeleteReason): Result<Unit> = deleteRecord()
    fun clearOnSessionChange(): Result<Unit>
}

/**
 * `noBackupFilesDir` 配下に有効フラグ・直近 1 件 JSON・削除保留マーカーを隔離保存する実装。
 *
 * - 初期オフ（フラグ欠損・破損・読取失敗はすべて無効扱い）
 * - 独自 JSON バックアップおよび Android Auto Backup / 端末移行の対象外
 * - 削除・無効化に失敗した場合は `delete_pending.flag` を永続化し、再読込・ViewModel 再生成・
 *   アプリ再起動後も旧記録を表示・コピーさせない（フェイルクローズ隔離）
 * - 新しい正常記録の上書き置換とマーカー消去が両方成功した場合のみ通常表示へ復帰する
 * - 永続マーカー自体の書込も失敗する環境では現プロセス内のみメモリ隔離し、再起動越えは FS 依存
 */
class FileCrashDiagnosticsStore(
    private val directory: File,
    override val appVersion: String,
    override val apiLevel: Int,
) : CrashDiagnosticsStore {

    private val fileLock = ReentrantLock()
    private val generation = AtomicLong(0L)
    private val toggleGeneration = AtomicLong(0L)

    private val enabledFlagFile = File(directory, CrashDiagnosticsFiles.ENABLED_FLAG_FILE_NAME)
    private val enabledTempFile = File(directory, CrashDiagnosticsFiles.ENABLED_TEMP_FILE_NAME)
    private val recordFile = File(directory, CrashDiagnosticsFiles.RECORD_FILE_NAME)
    private val recordTempFile = File(directory, CrashDiagnosticsFiles.RECORD_TEMP_FILE_NAME)
    private val deletePendingFlagFile = File(directory, CrashDiagnosticsFiles.DELETE_PENDING_FLAG_FILE_NAME)
    private val deletePendingTempFile = File(directory, CrashDiagnosticsFiles.DELETE_PENDING_TEMP_FILE_NAME)

    private val markerOps = CrashDiagnosticsMarkerOps(
        directory = directory,
        enabledFlagFile = enabledFlagFile,
        enabledTempFile = enabledTempFile,
        recordFile = recordFile,
        recordTempFile = recordTempFile,
        deletePendingFlagFile = deletePendingFlagFile,
        deletePendingTempFile = deletePendingTempFile,
    )

    @Volatile
    private var markerState: PendingMarkerState = CrashDiagnosticsFiles.readPendingMarkerSafe(deletePendingFlagFile)

    @Volatile
    private var enabledCache: Boolean = if (markerState.flagDisablePending) {
        false
    } else {
        CrashDiagnosticsFiles.readEnabledFlagSafe(enabledFlagFile)
    }

    override fun currentGeneration(): Long = generation.get()
    override fun isEnabled(): Boolean = enabledCache
    override fun pendingFailure(): CrashDiagnosticsPendingFailure? = markerState.toPendingFailure()

    override fun readSnapshot(): CrashDiagnosticsSnapshot {
        fileLock.lock()
        return try {
            CrashDiagnosticsSnapshot(
                isEnabled = enabledCache,
                recordResult = readRecordLocked(),
                pendingFailure = markerState.toPendingFailure(),
                storeGeneration = generation.get(),
            )
        } finally {
            fileLock.unlock()
        }
    }

    override fun setEnabled(enabled: Boolean): Result<Unit> {
        val opToggleGen = toggleGeneration.incrementAndGet()
        if (!enabled) {
            enabledCache = false
            generation.incrementAndGet()
        }
        fileLock.lock()
        return try {
            if (enabled) {
                enableLocked(opToggleGen)
            } else {
                val (nextMarker, result) = markerOps.disable(markerState)
                markerState = nextMarker
                result
            }
        } catch (error: IOException) {
            Result.failure(error)
        } catch (error: SecurityException) {
            Result.failure(error)
        } finally {
            fileLock.unlock()
        }
    }

    override fun readRecord(): CrashRecordReadResult {
        fileLock.lock()
        return try {
            readRecordLocked()
        } finally {
            fileLock.unlock()
        }
    }

    override fun writeRecordDuringCrash(record: CrashDiagnosticRecord, expectedGeneration: Long): Boolean {
        if (!enabledCache || generation.get() != expectedGeneration) return false
        if (!fileLock.tryLock()) return false
        return try {
            if (!enabledCache || generation.get() != expectedGeneration) return false
            CrashDiagnosticsFiles.ensureDirectory(directory)
            val encoded = CrashDiagnosticCodec.encodeBoundedJson(record)
            if (encoded.size > MAX_CRASH_RECORD_BYTES) return false
            CrashDiagnosticsFiles.writeTempBytes(recordTempFile, encoded)
            if (!enabledCache || generation.get() != expectedGeneration) {
                CrashDiagnosticsFiles.deleteIfExists(recordTempFile)
                return false
            }
            CrashDiagnosticsFiles.replaceAtomically(recordTempFile, recordFile)
            clearRecordPendingAfterOverwriteLocked()
            true
        } catch (_: Throwable) {
            CrashDiagnosticsFiles.safeDeleteTemp(recordTempFile)
            false
        } finally {
            fileLock.unlock()
        }
    }

    override fun writeRecord(record: CrashDiagnosticRecord): Result<Unit> {
        fileLock.lock()
        return try {
            if (!enabledCache) {
                return Result.failure(IllegalStateException("クラッシュ診断がオフのため記録できません"))
            }
            CrashDiagnosticsFiles.ensureDirectory(directory)
            val encoded = CrashDiagnosticCodec.encodeBoundedJson(record)
            if (encoded.size > MAX_CRASH_RECORD_BYTES) {
                return Result.failure(IOException("診断記録が上限サイズを超えています"))
            }
            CrashDiagnosticsFiles.writeAtomic(recordFile, recordTempFile, encoded)
            if (clearRecordPendingAfterOverwriteLocked()) {
                Result.success(Unit)
            } else {
                Result.failure(IOException("旧記録の削除保留状態を解除できませんでした"))
            }
        } catch (error: IOException) {
            Result.failure(error)
        } catch (error: SecurityException) {
            Result.failure(error)
        } finally {
            fileLock.unlock()
        }
    }

    override fun deleteRecord(): Result<Unit> = deleteRecord(CrashRecordDeleteReason.USER)

    override fun deleteRecord(reason: CrashRecordDeleteReason): Result<Unit> {
        generation.incrementAndGet()
        fileLock.lock()
        return try {
            val (nextMarker, result) = markerOps.deleteRecord(markerState, reason)
            markerState = nextMarker
            result
        } catch (error: IOException) {
            Result.failure(error)
        } catch (error: SecurityException) {
            Result.failure(error)
        } finally {
            fileLock.unlock()
        }
    }

    override fun clearOnSessionChange(): Result<Unit> = try {
        deleteRecord(CrashRecordDeleteReason.SESSION)
    } catch (error: Throwable) {
        Result.failure(error)
    }

    private fun enableLocked(opToggleGen: Long): Result<Unit> {
        if (toggleGeneration.get() != opToggleGen) {
            return Result.failure(IllegalStateException("より新しい設定変更により有効化を中断しました"))
        }
        CrashDiagnosticsFiles.ensureDirectory(directory)
        CrashDiagnosticsFiles.writeAtomic(enabledFlagFile, enabledTempFile, CrashDiagnosticsFiles.FLAG_ENABLED_BYTES)
        enabledCache = true
        val currentMarker = markerState
        if (currentMarker.flagDisablePending) {
            val nextMarker = currentMarker.copy(flagDisablePending = false)
            if (markerOps.writePendingMarker(nextMarker)) {
                markerState = nextMarker
            } else {
                // 永続マーカーを更新できない場合はディスクと整合させ、再起動後の状態不一致を防ぐ。
                enabledCache = false
                return Result.failure(IOException("無効化保留状態の解除に失敗しました"))
            }
        }
        return Result.success(Unit)
    }

    private fun clearRecordPendingAfterOverwriteLocked(): Boolean {
        val current = markerState
        if (!current.recordDeletePending) return true
        val next = PendingMarkerState(flagDisablePending = current.flagDisablePending)
        val cleared = markerOps.writePendingMarker(next)
        if (cleared) markerState = next
        return cleared
    }

    private fun readRecordLocked(): CrashRecordReadResult {
        if (markerState.recordDeletePending) return CrashRecordReadResult.PendingDeletion
        return try {
            if (!recordFile.exists()) return CrashRecordReadResult.Empty
            if (!recordFile.isFile) return CrashRecordReadResult.CorruptedOrUnsupported
            val declaredLength = recordFile.length()
            if (declaredLength <= 0L || declaredLength > MAX_CRASH_RECORD_BYTES.toLong()) {
                return CrashRecordReadResult.CorruptedOrUnsupported
            }
            val bytes = CrashDiagnosticsFiles.readBoundedBytes(recordFile, MAX_CRASH_RECORD_BYTES)
                ?: return CrashRecordReadResult.CorruptedOrUnsupported
            CrashDiagnosticCodec.decodeStrictJson(bytes)
        } catch (_: IOException) {
            CrashRecordReadResult.ReadError
        } catch (_: SecurityException) {
            CrashRecordReadResult.ReadError
        }
    }

    companion object {
        const val DIRECTORY_NAME: String = "crash_diagnostics"
        const val ENABLED_FLAG_FILE_NAME: String = CrashDiagnosticsFiles.ENABLED_FLAG_FILE_NAME
        const val RECORD_FILE_NAME: String = CrashDiagnosticsFiles.RECORD_FILE_NAME
        const val DELETE_PENDING_FLAG_FILE_NAME: String = CrashDiagnosticsFiles.DELETE_PENDING_FLAG_FILE_NAME
    }
}
