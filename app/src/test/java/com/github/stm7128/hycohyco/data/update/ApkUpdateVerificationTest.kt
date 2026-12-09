package com.github.stm7128.hycohyco.data.update

import com.github.stm7128.hycohyco.domain.model.AppInstallMethod
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ApkUpdateVerificationTest {

    @Test
    fun `許可された初期APK URLとリダイレクト先CDNのみ受け入れる`() {
        assertTrue(
            ApkUpdateDownloader.isAllowedInitialApkUrl(
                "https://github.com/stm7128/HycoHyco/releases/download/v1.3.4/HycoHyco-v1.3.4.apk"
            )
        )
        assertFalse(
            ApkUpdateDownloader.isAllowedInitialApkUrl(
                "https://github.com/stm7128/HycoHyco/releases/tag/v1.3.4"
            )
        )
        assertTrue(
            ApkUpdateDownloader.isAllowedDownloadHopUrl(
                "https://release-assets.githubusercontent.com/github-production-release-asset/foo.apk",
                isInitial = false
            )
        )
        assertFalse(
            ApkUpdateDownloader.isAllowedDownloadHopUrl(
                "http://release-assets.githubusercontent.com/foo.apk",
                isInitial = false
            )
        )
        assertFalse(
            ApkUpdateDownloader.isAllowedDownloadHopUrl(
                "https://evil.example.com/HycoHyco.apk",
                isInitial = false
            )
        )
    }

    @Test
    fun `APKのパッケージ名と署名SHA256とバージョンを厳密に検証する`() {
        val pkg = "com.github.stm7128.hycohyco"
        val sig = setOf("aabbccdd")

        assertEquals(
            ApkVerificationResult.Valid,
            ApkPackageVerifier.verifyMetadata(pkg, 12L, sig, pkg, 13L, sig)
        )
        assertTrue(
            ApkPackageVerifier.verifyMetadata(pkg, 12L, sig, "com.evil.app", 13L, sig)
                is ApkVerificationResult.Invalid
        )
        assertTrue(
            ApkPackageVerifier.verifyMetadata(pkg, 12L, sig, pkg, 11L, sig)
                is ApkVerificationResult.Invalid
        )
        assertTrue(
            ApkPackageVerifier.verifyMetadata(pkg, 12L, sig, pkg, 13L, setOf("11223344"))
                is ApkVerificationResult.Invalid
        )
        assertTrue(
            ApkPackageVerifier.verifyMetadata(pkg, 12L, emptySet(), pkg, 13L, sig)
                is ApkVerificationResult.Invalid
        )
    }

    @Test
    fun `インストール方式名の解析とサニタイズされたファイル名生成が機能する`() {
        assertEquals(AppInstallMethod.SHIZUKU, AppInstallMethod.fromName("shizuku"))
        assertEquals(AppInstallMethod.SHEVERY, AppInstallMethod.fromName("SHEVERY"))
        assertEquals(AppInstallMethod.INSTALLER_X_REVIVED, AppInstallMethod.fromName("INSTALLER_X_REVIVED"))
        assertEquals(AppInstallMethod.NATIVE, AppInstallMethod.fromName("unknown"))
        assertEquals("HycoHyco-v1.3.4.apk", ApkUpdateDownloader.buildApkFileName("v1.3.4"))
        assertEquals("HycoHyco-.._.._bad.apk", ApkUpdateDownloader.buildApkFileName("../../bad"))
    }
}
