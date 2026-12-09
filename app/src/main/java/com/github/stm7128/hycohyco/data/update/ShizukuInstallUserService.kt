package com.github.stm7128.hycohyco.data.update

import android.os.ParcelFileDescriptor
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
            val sessionId = parseInstallSessionId(createResult.output)
                ?: return@use "$ERROR_PREFIX インストールセッションの作成に失敗しました: ${createResult.output.trim()}"

            val writeProcess = ProcessBuilder(
                "pm", "install-write", "-S", sizeBytes.toString(), sessionId, "base.apk", "-"
            )
                .redirectErrorStream(true)
                .start()

            try {
                ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { input ->
                    writeProcess.outputStream.use { output ->
                        input.copyTo(output)
                        output.flush()
                    }
                }
            } catch (t: Throwable) {
                writeProcess.destroyForcibly()
                abandonSessionQuietly(sessionId)
                return@use "$ERROR_PREFIX APK データの書き込みに失敗しました: ${t.message.orEmpty()}"
            }

            val writeExit = writeProcess.waitFor()
            val writeOutput = writeProcess.inputStream.bufferedReader().readText()
            if (writeExit != 0) {
                abandonSessionQuietly(sessionId)
                return@use "$ERROR_PREFIX APK の書き込みに失敗しました ($writeExit): ${writeOutput.trim()}"
            }

            val commitResult = runPmCommand(listOf("pm", "install-commit", sessionId))
            if (commitResult.exitCode == 0 || commitResult.output.contains("Success", ignoreCase = true)) {
                RESULT_OK
            } else {
                abandonSessionQuietly(sessionId)
                "$ERROR_PREFIX インストールの確定に失敗しました: ${commitResult.output.trim()}"
            }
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
        val output = process.inputStream.bufferedReader().readText()
        val exitCode = process.waitFor()
        return PmCommandResult(exitCode = exitCode, output = output)
    }

    internal companion object {
        const val RESULT_OK = "OK"
        const val ERROR_PREFIX = "ERR:"
        private val SESSION_ID_REGEX = Regex("""\[(\d+)]""")

        internal fun parseInstallSessionId(output: String): String? =
            SESSION_ID_REGEX.find(output)?.groupValues?.getOrNull(1)
    }
}
