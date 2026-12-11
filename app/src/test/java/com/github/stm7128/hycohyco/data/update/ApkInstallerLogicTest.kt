package com.github.stm7128.hycohyco.data.update

import com.github.stm7128.hycohyco.domain.model.AppInstallMethod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ApkInstallerLogicTest {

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
