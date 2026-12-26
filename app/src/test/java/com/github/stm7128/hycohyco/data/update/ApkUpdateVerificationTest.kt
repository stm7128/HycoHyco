package com.github.stm7128.hycohyco.data.update

import com.github.stm7128.hycohyco.domain.model.AppInstallMethod
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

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
        assertFalse(
            ApkUpdateDownloader.isAllowedInitialApkUrl(
                "https://github.com/stm7128/HycoHyco/releases/../../other/repo/releases/download/v1/x.apk"
            )
        )
        assertFalse(
            ApkUpdateDownloader.isAllowedInitialApkUrl(
                "https://github.com/stm7128/HycoHyco/releases/%2e%2e/%2e%2e/other/repo/releases/download/v1/x.apk"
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

    @Test
    fun `非443ポートの明示指定を初期URLとリダイレクト先の両方で拒否する`() {
        assertTrue(
            ApkUpdateDownloader.isAllowedInitialApkUrl(
                "https://github.com:443/stm7128/HycoHyco/releases/download/v1.3.4/HycoHyco-v1.3.4.apk"
            )
        )
        assertFalse(
            ApkUpdateDownloader.isAllowedInitialApkUrl(
                "https://github.com:8443/stm7128/HycoHyco/releases/download/v1.3.4/HycoHyco-v1.3.4.apk"
            )
        )
        assertTrue(
            ApkUpdateDownloader.isAllowedDownloadHopUrl(
                "https://release-assets.githubusercontent.com:443/foo.apk",
                isInitial = false
            )
        )
        assertFalse(
            ApkUpdateDownloader.isAllowedDownloadHopUrl(
                "https://release-assets.githubusercontent.com:8443/foo.apk",
                isInitial = false
            )
        )
    }

    @Test
    fun `SHA256ダイジェスト照合とキャッシュ再利用判定が一貫して機能する`() {
        val tempFile = File.createTempFile("hyco-apk-test-", ".apk")
        try {
            tempFile.writeText("sample-apk-bytes")
            val actualSha = ApkUpdateDownloader.computeSha256Hex(tempFile)
            val wrongSha = "0".repeat(64)

            assertTrue(ApkUpdateDownloader.matchesExpectedSha256(tempFile, actualSha))
            assertTrue(ApkUpdateDownloader.matchesExpectedSha256(tempFile, actualSha.uppercase()))
            assertTrue(ApkUpdateDownloader.matchesExpectedSha256(tempFile, null))
            assertFalse(ApkUpdateDownloader.matchesExpectedSha256(tempFile, wrongSha))
            assertFalse(ApkUpdateDownloader.matchesExpectedSha256(tempFile, "invalid-sha"))

            assertTrue(ApkUpdateDownloader.isValidCachedApk(tempFile, actualSha, isPackageValid = true))
            assertTrue(ApkUpdateDownloader.isValidCachedApk(tempFile, null, isPackageValid = true))
            assertFalse(ApkUpdateDownloader.isValidCachedApk(tempFile, wrongSha, isPackageValid = true))
            assertFalse(ApkUpdateDownloader.isValidCachedApk(tempFile, actualSha, isPackageValid = false))

            val contentBytes = tempFile.readBytes()
            assertEquals(sha256Hex(contentBytes), actualSha)
            assertArrayEquals(
                computeFileSha256Digest(tempFile),
                computeAndVerifyPrivilegedApkDigest(tempFile, contentBytes.size.toLong(), actualSha.uppercase()),
            )
            assertNull(computeAndVerifyPrivilegedApkDigest(tempFile, contentBytes.size.toLong() + 1L, null))
            assertNull(computeAndVerifyPrivilegedApkDigest(tempFile, contentBytes.size.toLong(), wrongSha))
        } finally {
            tempFile.delete()
        }
    }
}
