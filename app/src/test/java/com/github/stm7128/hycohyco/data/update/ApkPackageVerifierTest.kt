package com.github.stm7128.hycohyco.data.update

import android.content.pm.PackageManager
import android.os.Build
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ApkPackageVerifierTest {

    private val pkg = "com.github.stm7128.hycohyco"

    @Test
    fun `同一の単独署名および同一の複数署名セットは許可する`() {
        val single = ApkSigningProfile(hasMultipleSigners = false, signerDigests = listOf("k1"))
        assertTrue(ApkPackageVerifier.verifyMetadata(pkg, 10L, single, pkg, 11L, single) is ApkVerificationResult.Valid)

        val multiA = ApkSigningProfile(hasMultipleSigners = true, signerDigests = listOf("k1", "k2"))
        val multiB = ApkSigningProfile(hasMultipleSigners = true, signerDigests = listOf("k2", "k1"))
        assertTrue(ApkPackageVerifier.verifyMetadata(pkg, 10L, multiA, pkg, 11L, multiB) is ApkVerificationResult.Valid)
    }

    @Test
    fun `署名不一致は拒否する`() {
        val installed = ApkSigningProfile(hasMultipleSigners = false, signerDigests = listOf("k1"))
        val archive = ApkSigningProfile(hasMultipleSigners = false, signerDigests = listOf("k2"))
        assertTrue(ApkPackageVerifier.verifyMetadata(pkg, 10L, installed, pkg, 11L, archive) is ApkVerificationResult.Invalid)
    }

    @Test
    fun `複数署名の一部一致のみは拒否し単数と複数の混在も拒否する`() {
        val installedMulti = ApkSigningProfile(hasMultipleSigners = true, signerDigests = listOf("k1", "k2"))
        val partialArchive = ApkSigningProfile(hasMultipleSigners = true, signerDigests = listOf("k1", "k3"))
        val singleArchive = ApkSigningProfile(hasMultipleSigners = false, signerDigests = listOf("k1"))

        assertTrue(ApkPackageVerifier.verifyMetadata(pkg, 10L, installedMulti, pkg, 11L, partialArchive) is ApkVerificationResult.Invalid)
        assertTrue(ApkPackageVerifier.verifyMetadata(pkg, 10L, installedMulti, pkg, 11L, singleArchive) is ApkVerificationResult.Invalid)
    }

    @Test
    fun `単独署名の順方向鍵更新は許可する`() {
        val installedOld = ApkSigningProfile(hasMultipleSigners = false, signerDigests = listOf("k1"))
        val rotatedNew = ApkSigningProfile(hasMultipleSigners = false, signerDigests = listOf("k1", "k2"))
        assertTrue(ApkPackageVerifier.verifyMetadata(pkg, 10L, installedOld, pkg, 11L, rotatedNew) is ApkVerificationResult.Valid)

        val installedMid = ApkSigningProfile(hasMultipleSigners = false, signerDigests = listOf("k1", "k2"))
        val rotatedThree = ApkSigningProfile(hasMultipleSigners = false, signerDigests = listOf("k1", "k2", "k3"))
        assertTrue(ApkPackageVerifier.verifyMetadata(pkg, 11L, installedMid, pkg, 12L, rotatedThree) is ApkVerificationResult.Valid)
    }

    @Test
    fun `単独署名の逆方向鍵更新や未継承履歴は拒否する`() {
        val installedRotated = ApkSigningProfile(hasMultipleSigners = false, signerDigests = listOf("k1", "k2"))
        val oldOnlyArchive = ApkSigningProfile(hasMultipleSigners = false, signerDigests = listOf("k1"))
        val reversedLineage = ApkSigningProfile(hasMultipleSigners = false, signerDigests = listOf("k2", "k1"))

        assertTrue(ApkPackageVerifier.verifyMetadata(pkg, 11L, installedRotated, pkg, 12L, oldOnlyArchive) is ApkVerificationResult.Invalid)
        assertTrue(ApkPackageVerifier.verifyMetadata(pkg, 11L, installedRotated, pkg, 12L, reversedLineage) is ApkVerificationResult.Invalid)
    }

    @Test
    fun `通常更新では同一versionCodeを拒否しallowSameVersion指定時のみ許可する`() {
        val signer = ApkSigningProfile(hasMultipleSigners = false, signerDigests = listOf("k1"))
        assertTrue(
            ApkPackageVerifier.verifyMetadata(pkg, 10L, signer, pkg, 10L, signer)
                is ApkVerificationResult.Invalid
        )
        assertTrue(
            ApkPackageVerifier.verifyMetadata(pkg, 10L, signer, pkg, 10L, signer, allowSameVersion = true)
                is ApkVerificationResult.Valid
        )
        assertTrue(
            ApkPackageVerifier.verifyMetadata(pkg, 10L, signer, pkg, 9L, signer, allowSameVersion = true)
                is ApkVerificationResult.Invalid
        )
    }

    @Suppress("DEPRECATION")
    @Test
    fun `Android9と10ではGET_SIGNING_CERTIFICATESとGET_SIGNATURESを併用する`() {
        val expectedApi28And29 = PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES
        assertEquals(PackageManager.GET_SIGNATURES, ApkPackageVerifier.resolveArchivePackageInfoFlags(Build.VERSION_CODES.O_MR1))
        assertEquals(expectedApi28And29, ApkPackageVerifier.resolveArchivePackageInfoFlags(Build.VERSION_CODES.P))
        assertEquals(expectedApi28And29, ApkPackageVerifier.resolveArchivePackageInfoFlags(Build.VERSION_CODES.Q))
        assertEquals(PackageManager.GET_SIGNING_CERTIFICATES, ApkPackageVerifier.resolveArchivePackageInfoFlags(Build.VERSION_CODES.R))
    }

    @Test
    fun `SigningInfoが欠落または空のときは旧signaturesへフォールバックする`() {
        val fromSigningInfo = ApkPackageVerifier.resolveSigningProfile(
            signingInfoDigests = listOf("k1", "k2"),
            hasMultipleSignersFromSigningInfo = false,
            legacyDigests = listOf("legacy"),
        )
        assertEquals(ApkSigningProfile(hasMultipleSigners = false, signerDigests = listOf("k1", "k2")), fromSigningInfo)

        val fallbackFromNull = ApkPackageVerifier.resolveSigningProfile(
            signingInfoDigests = null,
            hasMultipleSignersFromSigningInfo = false,
            legacyDigests = listOf("legacy1"),
        )
        assertEquals(ApkSigningProfile(hasMultipleSigners = false, signerDigests = listOf("legacy1")), fallbackFromNull)

        val fallbackFromEmpty = ApkPackageVerifier.resolveSigningProfile(
            signingInfoDigests = emptyList(),
            hasMultipleSignersFromSigningInfo = false,
            legacyDigests = listOf("legacy1", "legacy2"),
        )
        assertEquals(ApkSigningProfile(hasMultipleSigners = true, signerDigests = listOf("legacy1", "legacy2")), fallbackFromEmpty)
    }
}
