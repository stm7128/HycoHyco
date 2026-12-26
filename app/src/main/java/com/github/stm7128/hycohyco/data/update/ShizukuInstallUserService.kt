package com.github.stm7128.hycohyco.data.update

import android.os.Binder
import android.os.ParcelFileDescriptor
import com.github.stm7128.hycohyco.BuildConfig
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.concurrent.FutureTask
import kotlin.system.exitProcess

/**
 * Shizuku / Shevery の権限付きユーザーサービスプロセス上で動作し、
 * 渡された APK ファイル記述子を `pm install-create / write / commit` で適用する。
 */
class ShizukuInstallUserService : IApkInstallUserService.Stub() {

    override fun destroy() {
        // バインダが漏れた場合に第三者からサービスを止められないよう、呼び出し元を確認する
        if (isAllowedCaller()) exitProcess(0)
    }

    /** 呼び出し元 UID がこのビルドの自アプリのものかを確認する。 */
    private fun isAllowedCaller(): Boolean = try {
        val callingUid = Binder.getCallingUid()
        val userId = resolveAndroidUserId(callingUid)
        val result = runPmCommand(listOf("pm", "list", "packages", "-U", "--user", userId.toString()))
        result.exitCode == 0 &&
            isAllowedInstallerCaller(parsePackagesForUid(result.output, callingUid))
    } catch (_: Exception) {
        false
    }

    override fun installApk(
        pfd: ParcelFileDescriptor?,
        sizeBytes: Long,
        expectedDigest: ByteArray?,
    ): String {
        if (!isAllowedCaller()) {
            pfd?.close()
            return "$ERROR_PREFIX 呼び出し元を確認できませんでした"
        }
        if (pfd == null) {
            return "$ERROR_PREFIX 無効な APK ファイル記述子です"
        }
        if (expectedDigest == null || expectedDigest.size != SHA_256_DIGEST_BYTES) {
            pfd.close()
            return "$ERROR_PREFIX APK の検証用ダイジェストが不正です"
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
                val write = try {
                    writeApk(descriptor, sizeBytes, sessionId)
                } catch (e: Exception) {
                    return@use "$ERROR_PREFIX APK データの書き込みに失敗しました: ${e.message.orEmpty()}"
                }
                if (write.result.exitCode != 0) {
                    return@use "$ERROR_PREFIX APK の書き込みに失敗しました (${write.result.exitCode}): ${write.result.output.trim()}"
                }
                // 検証後にキャッシュが差し替わっていた場合は、確定せずセッションを破棄する。
                if (!isExpectedApkDigest(expectedDigest, write.digest)) {
                    return@use "$ERROR_PREFIX APK データが検証済みデータと一致しません"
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
    ): ApkWriteResult {
        val writeProcess = ProcessBuilder(
            "pm", "install-write", "-S", sizeBytes.toString(), sessionId, "base.apk", "-"
        ).redirectErrorStream(true).start()

        val readOutput = FutureTask { writeProcess.inputStream.bufferedReader().use { it.readText() } }
        try {
            Thread(readOutput, "pm-install-write-output").start()
            val digest = ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { input ->
                writeProcess.outputStream.use { output -> copyPrivilegedApk(input, output, sizeBytes) }
            }
            val output = readOutput.get()
            val exitCode = writeProcess.waitFor()
            return ApkWriteResult(PmCommandResult(exitCode, output), digest)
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

    private data class ApkWriteResult(val result: PmCommandResult, val digest: ByteArray)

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

internal const val SHA_256_DIGEST_BYTES = 32

internal fun isExpectedApkDigest(expectedDigest: ByteArray?, actualDigest: ByteArray): Boolean =
    expectedDigest != null &&
        expectedDigest.size == SHA_256_DIGEST_BYTES &&
        MessageDigest.isEqual(expectedDigest, actualDigest)

/** 待機後の再検証で APK ファイルの実サイズ・SHA-256 算出と `expectedSha256`（非 null 時）照合を行う。 */
internal fun computeAndVerifyPrivilegedApkDigest(
    apkFile: File,
    declaredSize: Long,
    expectedSha256: String?,
): ByteArray? {
    if (!isValidPrivilegedApkSize(declaredSize, declaredSize)) return null
    val hash = MessageDigest.getInstance("SHA-256")
    apkFile.inputStream().use { input ->
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var remaining = declaredSize
        while (remaining > 0L) {
            val read = input.read(buffer, 0, minOf(remaining, buffer.size.toLong()).toInt())
            if (read < 0) return null
            hash.update(buffer, 0, read)
            remaining -= read
        }
        if (input.read() != -1) return null
    }
    val digest = hash.digest()
    if (expectedSha256 != null) {
        val actualHex = digest.joinToString("") { "%02x".format(it) }
        if (actualHex != expectedSha256.trim().lowercase()) return null
    }
    return digest
}

/** 転送した実データの SHA-256 を返し、呼び出し側で検証済みダイジェストと照合する。 */
internal fun copyPrivilegedApk(input: InputStream, output: OutputStream, declaredSize: Long): ByteArray {
    val hash = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var remaining = declaredSize
    while (remaining > 0L) {
        val count = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
        if (count == -1) throw IOException("APK データが申告サイズより短くなっています")
        hash.update(buffer, 0, count)
        output.write(buffer, 0, count)
        remaining -= count
    }
    if (input.read() != -1) throw IOException("APK データが申告サイズを超えています")
    return hash.digest()
}

/** 特権インストールを依頼できるのは自アプリだけに限る。 */
internal fun isAllowedInstallerCaller(packages: Collection<String>): Boolean =
    packages.isNotEmpty() && packages.all { it == BuildConfig.APPLICATION_ID }

private const val PER_USER_RANGE = 100_000

/** UID から Android マルチユーザー（仕事用プロファイル / プライベートスペース等）のユーザー ID を算出する。 */
internal fun resolveAndroidUserId(uid: Int): Int = uid / PER_USER_RANGE

/** `pm list packages -U` の出力から指定 UID（カンマ区切り複数 UID 対応）のパッケージ名を取り出す。 */
internal fun parsePackagesForUid(output: String, uid: Int): List<String> =
    output.lineSequence().mapNotNull { line ->
        val parts = line.trim().split(Regex("\\s+"))
        val name = parts.firstOrNull()?.removePrefix("package:") ?: return@mapNotNull null
        val uidField = parts.firstOrNull { it.startsWith("uid:") }?.removePrefix("uid:") ?: return@mapNotNull null
        val uids = uidField.split(',').mapNotNull { it.trim().toIntOrNull() }
        name.takeIf { uid in uids && it.isNotEmpty() }
    }.toList()
