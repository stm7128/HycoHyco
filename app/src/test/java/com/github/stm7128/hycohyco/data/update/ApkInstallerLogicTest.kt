package com.github.stm7128.hycohyco.data.update

import com.github.stm7128.hycohyco.domain.model.AppInstallMethod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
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
    fun `マルチユーザーやカンマ区切り複数UIDの呼び出し元を正しく解決する`() {
        assertEquals(0, resolveAndroidUserId(10200))
        assertEquals(10, resolveAndroidUserId(1_010_200))
        assertEquals(999, resolveAndroidUserId(99_910_200))
        val multiUidOutput = """
            package:com.example.other uid:10100,1010100
            package:com.github.stm7128.hycohyco uid:10200,1010200
            package:com.github.stm7128.hycohyco.debug uid:10201,99910201
        """.trimIndent()
        assertEquals(listOf("com.github.stm7128.hycohyco"), parsePackagesForUid(multiUidOutput, 10200))
        assertEquals(listOf("com.github.stm7128.hycohyco"), parsePackagesForUid(multiUidOutput, 1_010_200))
        assertEquals(listOf("com.github.stm7128.hycohyco.debug"), parsePackagesForUid(multiUidOutput, 99_910_201))
        assertEquals(emptyList<String>(), parsePackagesForUid(multiUidOutput, 1_099_999))
    }

    @Test
    fun `特権インストール待機後のSHA256ダイジェスト照合が機能する`() {
        val tempFile = File.createTempFile("hyco-priv-apk-", ".apk")
        try {
            val content = "privileged-apk-payload".encodeToByteArray()
            tempFile.writeBytes(content)
            val expectedBytes = MessageDigest.getInstance("SHA-256").digest(content)
            val expectedHex = expectedBytes.joinToString("") { "%02x".format(it) }

            val matched = computeAndVerifyPrivilegedApkDigest(tempFile, content.size.toLong(), expectedHex.uppercase())
            assertTrue(matched != null && MessageDigest.isEqual(expectedBytes, matched))
            assertTrue(computeAndVerifyPrivilegedApkDigest(tempFile, content.size.toLong(), null) != null)
            assertNull(computeAndVerifyPrivilegedApkDigest(tempFile, content.size.toLong(), "0".repeat(64)))
            assertNull(computeAndVerifyPrivilegedApkDigest(tempFile, content.size.toLong() + 1L, expectedHex))
        } finally {
            tempFile.delete()
        }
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
