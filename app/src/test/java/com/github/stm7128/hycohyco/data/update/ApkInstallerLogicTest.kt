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
}
