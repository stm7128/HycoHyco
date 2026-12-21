package com.github.stm7128.hycohyco.data.diagnostics

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.ReentrantLock

/**
 * 端末内クラッシュ診断の設定フラグと直近 1 件レコードのストア契約。
 */
interface CrashDiagnosticsStore {
    val appVersion: String
    val apiLevel: Int

    fun currentGeneration(): Long
    fun isEnabled(): Boolean
    fun setEnabled(enabled: Boolean): Result<Unit>
    fun readRecord(): CrashRecordReadResult
    fun writeRecordDuringCrash(record: CrashDiagnosticRecord, expectedGeneration: Long): Boolean
    fun writeRecord(record: CrashDiagnosticRecord): Result<Unit>
    fun deleteRecord(): Result<Unit>
    fun clearOnSessionChange(): Result<Unit>
}

/**
 * `noBackupFilesDir` 配下に有効フラグと直近 1 件の診断 JSON を隔離保存する実装。
 *
 * - 初期オフ（フラグ欠損・破損・読取失敗はすべて無効扱い）
 * - 独自 JSON バックアップおよび Android Auto Backup / 端末移行の対象外
 * - クラッシュ発生時は `tryLock()` で非ブロッキング保存を試み、競合・失敗時は即座に諦める
 * - 世代番号（`generation`）により、無効化・削除・アカウント切替後の古い保存/読込復活を防ぐ
 */
class FileCrashDiagnosticsStore(
    private val directory: File,
    override val appVersion: String,
    override val apiLevel: Int,
) : CrashDiagnosticsStore {

    private val fileLock = ReentrantLock()
    private val generation = AtomicLong(0L)
    private val enabledFlagFile = File(directory, ENABLED_FLAG_FILE_NAME)
    private val enabledTempFile = File(directory, ENABLED_TEMP_FILE_NAME)
    private val recordFile = File(directory, RECORD_FILE_NAME)
    private val recordTempFile = File(directory, RECORD_TEMP_FILE_NAME)

    @Volatile
    private var enabledCache: Boolean = readEnabledFlagSafe()

    override fun currentGeneration(): Long = generation.get()

    override fun isEnabled(): Boolean = enabledCache

    override fun setEnabled(enabled: Boolean): Result<Unit> {
        if (!enabled) {
            // 新規クラッシュ記録を即座に抑止し、進行中の保存も世代不一致で無効化する。
            enabledCache = false
            generation.incrementAndGet()
        }

        fileLock.lock()
        return try {
            if (enabled) {
                ensureDirectory()
                writeAtomic(enabledFlagFile, enabledTempFile, FLAG_ENABLED_BYTES)
                enabledCache = true
                Result.success(Unit)
            } else {
                val flagDeleted = deleteIfExists(enabledFlagFile) && deleteIfExists(enabledTempFile)
                val recordDeleted = deleteRecordFilesLocked()
                when {
                    !flagDeleted && !recordDeleted ->
                        Result.failure(IOException("診断の無効化と記録削除に失敗しました"))
                    !flagDeleted ->
                        Result.failure(IOException("診断の無効化状態の保存に失敗しました"))
                    !recordDeleted ->
                        Result.failure(IOException("診断を無効化しましたが記録の削除に失敗しました"))
                    else -> Result.success(Unit)
                }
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
            if (!recordFile.exists()) return CrashRecordReadResult.Empty
            if (!recordFile.isFile) return CrashRecordReadResult.CorruptedOrUnsupported
            val declaredLength = recordFile.length()
            if (declaredLength <= 0L || declaredLength > MAX_CRASH_RECORD_BYTES.toLong()) {
                return CrashRecordReadResult.CorruptedOrUnsupported
            }
            val bytes = readBoundedBytes(recordFile, MAX_CRASH_RECORD_BYTES)
                ?: return CrashRecordReadResult.CorruptedOrUnsupported
            CrashDiagnosticCodec.decodeStrictJson(bytes)
        } catch (_: IOException) {
            CrashRecordReadResult.ReadError
        } catch (_: SecurityException) {
            CrashRecordReadResult.ReadError
        } finally {
            fileLock.unlock()
        }
    }

    override fun writeRecordDuringCrash(
        record: CrashDiagnosticRecord,
        expectedGeneration: Long,
    ): Boolean {
        if (!enabledCache || generation.get() != expectedGeneration) return false
        if (!fileLock.tryLock()) return false
        return try {
            if (!enabledCache || generation.get() != expectedGeneration) return false
            ensureDirectory()
            val encoded = CrashDiagnosticCodec.encodeBoundedJson(record)
            if (encoded.size > MAX_CRASH_RECORD_BYTES) return false
            writeTempBytes(recordTempFile, encoded)
            if (!enabledCache || generation.get() != expectedGeneration) {
                deleteIfExists(recordTempFile)
                return false
            }
            replaceAtomically(recordTempFile, recordFile)
            true
        } catch (_: Throwable) {
            safeDeleteTemp(recordTempFile)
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
            ensureDirectory()
            val encoded = CrashDiagnosticCodec.encodeBoundedJson(record)
            if (encoded.size > MAX_CRASH_RECORD_BYTES) {
                return Result.failure(IOException("診断記録が上限サイズを超えています"))
            }
            writeAtomic(recordFile, recordTempFile, encoded)
            Result.success(Unit)
        } catch (error: IOException) {
            Result.failure(error)
        } catch (error: SecurityException) {
            Result.failure(error)
        } finally {
            fileLock.unlock()
        }
    }

    override fun deleteRecord(): Result<Unit> {
        generation.incrementAndGet()
        fileLock.lock()
        return try {
            if (deleteRecordFilesLocked()) {
                Result.success(Unit)
            } else {
                Result.failure(IOException("診断記録の削除に失敗しました"))
            }
        } catch (error: IOException) {
            Result.failure(error)
        } catch (error: SecurityException) {
            Result.failure(error)
        } finally {
            fileLock.unlock()
        }
    }

    override fun clearOnSessionChange(): Result<Unit> = try {
        deleteRecord()
    } catch (error: Throwable) {
        Result.failure(error)
    }

    private fun readEnabledFlagSafe(): Boolean = try {
        if (!enabledFlagFile.isFile) {
            false
        } else {
            val bytes = readBoundedBytes(enabledFlagFile, maxBytes = 8) ?: return false
            String(bytes, StandardCharsets.UTF_8).trim() == FLAG_ENABLED_VALUE
        }
    } catch (_: Throwable) {
        false
    }

    private fun ensureDirectory() {
        if (!directory.exists() && !directory.mkdirs() && !directory.exists()) {
            throw IOException("診断保存先ディレクトリを作成できませんでした")
        }
        if (!directory.isDirectory) {
            throw IOException("診断保存先がディレクトリではありません")
        }
    }

    private fun deleteRecordFilesLocked(): Boolean {
        val tempDeleted = deleteIfExists(recordTempFile)
        val mainDeleted = deleteIfExists(recordFile)
        return tempDeleted && mainDeleted
    }

    private fun deleteIfExists(file: File): Boolean {
        if (!file.exists()) return true
        return try {
            file.delete() || !file.exists()
        } catch (_: SecurityException) {
            false
        }
    }

    private fun safeDeleteTemp(file: File) {
        try {
            if (file.exists()) file.delete()
        } catch (_: Throwable) {
            // 後始末失敗は無視して既存記録と例外委譲を守る
        }
    }

    private fun writeAtomic(target: File, temp: File, bytes: ByteArray) {
        try {
            writeTempBytes(temp, bytes)
            replaceAtomically(temp, target)
        } catch (error: Throwable) {
            safeDeleteTemp(temp)
            throw error
        }
    }

    private fun writeTempBytes(temp: File, bytes: ByteArray) {
        FileOutputStream(temp, false).use { out ->
            out.write(bytes)
            out.flush()
        }
    }

    private fun replaceAtomically(source: File, target: File) {
        val srcPath = source.toPath()
        val dstPath = target.toPath()
        try {
            Files.move(
                srcPath,
                dstPath,
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(srcPath, dstPath, StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private fun readBoundedBytes(file: File, maxBytes: Int): ByteArray? {
        FileInputStream(file).use { input ->
            val out = ByteArrayOutputStream(minOf(maxBytes, 1024))
            val buffer = ByteArray(1024)
            var total = 0
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                total += read
                if (total > maxBytes) return null
                out.write(buffer, 0, read)
            }
            return out.toByteArray()
        }
    }

    companion object {
        const val DIRECTORY_NAME: String = "crash_diagnostics"
        const val ENABLED_FLAG_FILE_NAME: String = "enabled.flag"
        const val RECORD_FILE_NAME: String = "latest_crash.json"
        private const val ENABLED_TEMP_FILE_NAME: String = "enabled.flag.tmp"
        private const val RECORD_TEMP_FILE_NAME: String = "latest_crash.tmp"
        private const val FLAG_ENABLED_VALUE: String = "1"
        private val FLAG_ENABLED_BYTES: ByteArray =
            FLAG_ENABLED_VALUE.toByteArray(StandardCharsets.UTF_8)
    }
}
