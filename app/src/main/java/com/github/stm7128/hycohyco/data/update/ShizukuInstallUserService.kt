package com.github.stm7128.hycohyco.data.update

import android.os.ParcelFileDescriptor
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.FutureTask
import kotlin.system.exitProcess

/**
 * Shizuku / Shevery の権限付きユーザーサービスプロセス上で動作し、
 * 渡された APK ファイル記述子を `pm install-create / write / commit` で適用する。
 */
class ShizukuInstallUserService : IApkInstallUserService.Stub() {

    override fun destroy() {
        exitProcess(0)
    }

    override fun installApk(pfd: ParcelFileDescriptor?, sizeBytes: Long): String {
        if (pfd == null) {
            return "$ERROR_PREFIX 無効な APK ファイル記述子です"
        }
        return pfd.use { descriptor ->
            if (!isValidPrivilegedApkSize(sizeBytes, descriptor.statSize)) {
                return@use "$ERROR_PREFIX APK サイズが不正か 200 MiB の上限を超えています"
            }
            val createResult = runPmCommand(
                listOf("pm", "install-create", "-S", sizeBytes.toString(), "-r")
            )
            if (createResult.exitCode != 0) {
                return@use "$ERROR_PREFIX インストールセッションの作成に失敗しました: ${createResult.output.trim()}"
            }
            val sessionId = parseInstallSessionId(createResult.output)
                ?: return@use "$ERROR_PREFIX インストールセッションの作成に失敗しました: ${createResult.output.trim()}"

            var committed = false
            try {
                val writeResult = try {
                    writeApk(descriptor, sizeBytes, sessionId)
                } catch (e: Exception) {
                    return@use "$ERROR_PREFIX APK データの書き込みに失敗しました: ${e.message.orEmpty()}"
                }
                if (writeResult.exitCode != 0) {
                    return@use "$ERROR_PREFIX APK の書き込みに失敗しました (${writeResult.exitCode}): ${writeResult.output.trim()}"
                }

                val commitResult = runPmCommand(listOf("pm", "install-commit", sessionId))
                committed = isCommitSuccessful(commitResult.exitCode, commitResult.output)
                if (committed) RESULT_OK
                else "$ERROR_PREFIX インストールの確定に失敗しました: ${commitResult.output.trim()}"
            } finally {
                if (!committed) abandonSessionQuietly(sessionId)
            }
        }
    }

    private fun writeApk(
        descriptor: ParcelFileDescriptor,
        sizeBytes: Long,
        sessionId: String
    ): PmCommandResult {
        val writeProcess = ProcessBuilder(
            "pm", "install-write", "-S", sizeBytes.toString(), sessionId, "base.apk", "-"
        ).redirectErrorStream(true).start()

        val readOutput = FutureTask { writeProcess.inputStream.bufferedReader().use { it.readText() } }
        try {
            Thread(readOutput, "pm-install-write-output").start()
            ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { input ->
                writeProcess.outputStream.use { output -> copyPrivilegedApk(input, output, sizeBytes) }
            }
            val output = readOutput.get()
            val exitCode = writeProcess.waitFor()
            return PmCommandResult(exitCode, output)
        } finally {
            if (writeProcess.isAlive) writeProcess.destroyForcibly()
            readOutput.cancel(true)
        }
    }

    private fun abandonSessionQuietly(sessionId: String) {
        try {
            runPmCommand(listOf("pm", "install-abandon", sessionId))
        } catch (_: Exception) {
        }
    }

    private data class PmCommandResult(val exitCode: Int, val output: String)

    private fun runPmCommand(command: List<String>): PmCommandResult {
        val process = ProcessBuilder(command).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        val exitCode = process.waitFor()
        return PmCommandResult(exitCode = exitCode, output = output)
    }

    internal companion object {
        const val RESULT_OK = "OK"
        const val ERROR_PREFIX = "ERR:"
        private val SESSION_ID_REGEX = Regex("""\[(\d+)]""")

        internal fun parseInstallSessionId(output: String): String? =
            SESSION_ID_REGEX.find(output)?.groupValues?.getOrNull(1)

        internal fun isCommitSuccessful(exitCode: Int, output: String): Boolean =
            exitCode == 0 && output.contains("Success", ignoreCase = true)
    }
}

internal const val MAX_APK_SIZE_BYTES = ApkUpdateDownloader.MAX_APK_BYTES

internal fun isValidPrivilegedApkSize(declaredSize: Long, fileSize: Long): Boolean =
    declaredSize in 1..MAX_APK_SIZE_BYTES && (fileSize == -1L || declaredSize == fileSize)

internal fun copyPrivilegedApk(input: InputStream, output: OutputStream, declaredSize: Long) {
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var remaining = declaredSize
    while (remaining > 0L) {
        val count = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
        if (count == -1) throw IOException("APK データが申告サイズより短くなっています")
        output.write(buffer, 0, count)
        remaining -= count
    }
    if (input.read() != -1) throw IOException("APK データが申告サイズを超えています")
}
