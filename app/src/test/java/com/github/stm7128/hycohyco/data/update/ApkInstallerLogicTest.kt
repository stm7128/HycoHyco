package com.github.stm7128.hycohyco.data.update

import com.github.stm7128.hycohyco.domain.model.AppInstallMethod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.MessageDigest

class ApkInstallerLogicTest {

    @Test
    fun `特権 APK 入力は 200 MiB 以下で申告長と一致する場合に許可する`() {
        assertTrue(isValidPrivilegedApkSize(1L, 1L))
        assertTrue(isValidPrivilegedApkSize(MAX_APK_SIZE_BYTES, -1L))
        assertTrue(isValidPrivilegedApkSize(MAX_APK_SIZE_BYTES, MAX_APK_SIZE_BYTES))
        assertFalse(isValidPrivilegedApkSize(0L, 0L))
        assertFalse(isValidPrivilegedApkSize(MAX_APK_SIZE_BYTES + 1, -1L))
        assertFalse(isValidPrivilegedApkSize(2L, 1L))
        assertFalse(isValidPrivilegedApkSize(2L, MAX_APK_SIZE_BYTES + 1))
    }

    @Test
    fun `実データが申告長を超えても申告長より先は転送しない`() {
        val input = byteArrayOf(1, 2, 3)
        val output = ByteArrayOutputStream()
        copyPrivilegedApk(input.inputStream(), output, 3L)
        assertEquals(input.toList(), output.toByteArray().toList())

        output.reset()
        assertThrows(IOException::class.java) { copyPrivilegedApk(input.inputStream(), output, 2L) }
        assertEquals(input.take(2), output.toByteArray().toList())
        assertThrows(IOException::class.java) { copyPrivilegedApk(input.inputStream(), output, 4L) }
    }

    @Test
    fun `転送した実データのダイジェストが検証済みデータと一致する場合だけ許可する`() {
        val input = byteArrayOf(1, 2, 3)
        val output = ByteArrayOutputStream()
        val digest = copyPrivilegedApk(input.inputStream(), output, 3L)
        val expected = MessageDigest.getInstance("SHA-256").digest(input)
        assertTrue(isExpectedApkDigest(expected, digest))
        assertFalse(isExpectedApkDigest(MessageDigest.getInstance("SHA-256").digest(byteArrayOf(9)), digest))
        assertFalse(isExpectedApkDigest(null, digest))
        assertFalse(isExpectedApkDigest(byteArrayOf(1), digest))
    }

    @Test
    fun `pm install-commit は終了コードと成功出力の両方を要求する`() {
        assertTrue(ShizukuInstallUserService.isCommitSuccessful(0, "SUCCESS\n"))
        assertFalse(ShizukuInstallUserService.isCommitSuccessful(1, "Success"))
        assertFalse(ShizukuInstallUserService.isCommitSuccessful(0, "Failure"))
        assertFalse(ShizukuInstallUserService.isCommitSuccessful(0, ""))
    }

    @Test
    fun `pm install-create の出力からセッションIDを抽出する`() {
        assertEquals(
            "1914420212",
            ShizukuInstallUserService.parseInstallSessionId("Success: created install session [1914420212]")
        )
        assertNull(ShizukuInstallUserService.parseInstallSessionId("Failure [INSTALL_FAILED_INSUFFICIENT_STORAGE]"))
    }

    @Test
    fun `特権インストールの呼び出し元は自アプリだけを許可する`() {
        val output = """
            package:com.example.other uid:10100
            package:com.github.stm7128.hycohyco uid:10200
            package:com.github.stm7128.hycohyco.debug uid:10201
        """.trimIndent()
        assertEquals(listOf("com.github.stm7128.hycohyco"), parsePackagesForUid(output, 10200))
        val release = parsePackagesForUid(output, 10200)
        val debug = parsePackagesForUid(output, 10201)
        val isDebug = com.github.stm7128.hycohyco.BuildConfig.DEBUG
        assertTrue(isAllowedInstallerCaller(if (isDebug) debug else release))
        assertFalse(isAllowedInstallerCaller(if (isDebug) release else debug))
        assertFalse(isAllowedInstallerCaller(release + debug))
        assertFalse(isAllowedInstallerCaller(parsePackagesForUid(output, 10100)))
        assertFalse(isAllowedInstallerCaller(parsePackagesForUid(output, 2000)))
        assertFalse(isAllowedInstallerCaller(emptyList()))
    }

    @Test
    fun `UserServiceの戻り値文字列をApkInstallOutcomeへ変換する`() {
        assertEquals(
            ApkInstallOutcome.Completed(AppInstallMethod.SHIZUKU),
            PrivilegedApkInstaller.interpretUserServiceResult(AppInstallMethod.SHIZUKU, "OK")
        )
        val failure = PrivilegedApkInstaller.interpretUserServiceResult(
            AppInstallMethod.SHEVERY,
            "ERR: Failure [INSTALL_FAILED_UPDATE_INCOMPATIBLE]"
        )
        assertTrue(failure is ApkInstallOutcome.Failed)
        assertEquals(
            "Failure [INSTALL_FAILED_UPDATE_INCOMPATIBLE]",
            (failure as ApkInstallOutcome.Failed).message
        )
    }

    @Test
    fun `標準NATIVE方式は非自アプリのシステムインストーラーを優先し無ければnullを返す`() {
        val self = "com.github.stm7128.hycohyco"
        val candidates = listOf(
            ApkInstallerCandidate(packageName = self, isSystemApp = true),
            ApkInstallerCandidate(packageName = "com.example.installer", isSystemApp = false),
            ApkInstallerCandidate(packageName = "com.google.android.packageinstaller", isSystemApp = true),
        )
        assertEquals(
            "com.google.android.packageinstaller",
            selectPreferredNativeInstallerPackage(candidates, self)
        )
        assertNull(
            selectPreferredNativeInstallerPackage(
                listOf(
                    ApkInstallerCandidate(packageName = self, isSystemApp = true),
                    ApkInstallerCandidate(packageName = "   ", isSystemApp = true),
                    ApkInstallerCandidate(packageName = "com.example.installer", isSystemApp = false),
                ),
                self
            )
        )
        assertNull(selectPreferredNativeInstallerPackage(emptyList(), self))
    }
}
