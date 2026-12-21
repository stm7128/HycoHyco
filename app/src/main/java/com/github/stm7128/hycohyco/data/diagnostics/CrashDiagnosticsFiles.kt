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

/**
 * `noBackupFilesDir/crash_diagnostics/` 配下の原子的ファイル操作と境界付き読込ヘルパー。
 */
internal object CrashDiagnosticsFiles {
    const val ENABLED_FLAG_FILE_NAME: String = "enabled.flag"
    const val ENABLED_TEMP_FILE_NAME: String = "enabled.flag.tmp"
    const val RECORD_FILE_NAME: String = "latest_crash.json"
    const val RECORD_TEMP_FILE_NAME: String = "latest_crash.tmp"
    const val DELETE_PENDING_FLAG_FILE_NAME: String = "delete_pending.flag"
    const val DELETE_PENDING_TEMP_FILE_NAME: String = "delete_pending.flag.tmp"

    const val FLAG_ENABLED_VALUE: String = "1"
    val FLAG_ENABLED_BYTES: ByteArray = FLAG_ENABLED_VALUE.toByteArray(StandardCharsets.UTF_8)

    private const val MAX_FLAG_BYTES: Int = 32

    fun ensureDirectory(directory: File) {
        if (!directory.exists() && !directory.mkdirs() && !directory.exists()) {
            throw IOException("診断保存先ディレクトリを作成できませんでした")
        }
        if (!directory.isDirectory) {
            throw IOException("診断保存先がディレクトリではありません")
        }
    }

    fun deleteIfExists(file: File): Boolean {
        if (!file.exists()) return true
        return try {
            file.delete() || !file.exists()
        } catch (_: SecurityException) {
            false
        }
    }

    fun safeDeleteTemp(file: File) {
        try {
            if (file.exists()) file.delete()
        } catch (_: Throwable) {
            // 後始末失敗は無視して既存記録と例外委譲を守る
        }
    }

    fun writeAtomic(target: File, temp: File, bytes: ByteArray) {
        try {
            writeTempBytes(temp, bytes)
            replaceAtomically(temp, target)
        } catch (error: Throwable) {
            safeDeleteTemp(temp)
            throw error
        }
    }

    fun writeTempBytes(temp: File, bytes: ByteArray) {
        FileOutputStream(temp, false).use { out ->
            out.write(bytes)
            out.flush()
        }
    }

    fun replaceAtomically(source: File, target: File) {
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

    fun readBoundedBytes(file: File, maxBytes: Int): ByteArray? {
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

    fun readEnabledFlagSafe(enabledFlagFile: File): Boolean = try {
        if (!enabledFlagFile.isFile) {
            false
        } else {
            val bytes = readBoundedBytes(enabledFlagFile, maxBytes = 8) ?: return false
            String(bytes, StandardCharsets.UTF_8).trim() == FLAG_ENABLED_VALUE
        }
    } catch (_: Throwable) {
        false
    }

    /**
     * `delete_pending.flag` を読み取る。ファイルが存在して読めない・破損している場合は
     * 安全側（無効化・削除待ち）を返す。
     */
    fun readPendingMarkerSafe(markerFile: File): PendingMarkerState {
        return try {
            if (!markerFile.exists()) return PendingMarkerState()
            if (!markerFile.isFile) {
                return PendingMarkerState(
                    flagDisablePending = true,
                    recordDeletePending = true,
                    deleteReason = CrashRecordDeleteReason.DISABLE,
                )
            }
            val bytes = readBoundedBytes(markerFile, maxBytes = MAX_FLAG_BYTES)
                ?: return PendingMarkerState(
                    flagDisablePending = true,
                    recordDeletePending = true,
                    deleteReason = CrashRecordDeleteReason.DISABLE,
                )
            PendingMarkerState.parseStrict(String(bytes, StandardCharsets.UTF_8))
        } catch (_: Throwable) {
            PendingMarkerState(
                flagDisablePending = true,
                recordDeletePending = true,
                deleteReason = CrashRecordDeleteReason.DISABLE,
            )
        }
    }

    fun tryWritePendingMarker(
        directory: File,
        markerFile: File,
        markerTempFile: File,
        state: PendingMarkerState,
    ): Boolean = try {
        if (state.isEmpty) {
            deleteIfExists(markerFile) && deleteIfExists(markerTempFile)
        } else {
            ensureDirectory(directory)
            val bytes = state.toMarkerValue().toByteArray(StandardCharsets.UTF_8)
            writeAtomic(markerFile, markerTempFile, bytes)
            true
        }
    } catch (_: Throwable) {
        false
    }
}
