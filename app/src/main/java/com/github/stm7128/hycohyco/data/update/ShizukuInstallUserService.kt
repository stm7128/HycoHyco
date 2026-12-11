package com.github.stm7128.hycohyco.data.update

import android.os.ParcelFileDescriptor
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
        if (pfd == null || sizeBytes <= 0L) {
            return "$ERROR_PREFIX 無効な APK ファイル記述子です"
        }
        return pfd.use { descriptor ->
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
                writeProcess.outputStream.use { output -> input.copyTo(output) }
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
