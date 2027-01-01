package com.github.stm7128.hycohyco.data.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import java.io.File

/**
 * ダウンロード済み APK の正当性検証結果
 */
sealed interface ApkVerificationResult {
    data object Valid : ApkVerificationResult
    data class Invalid(val reason: String) : ApkVerificationResult
}

internal data class ApkSigningProfile(
    val hasMultipleSigners: Boolean,
    val signerDigests: List<String>,
)

/**
 * ダウンロード済み APK が現在インストール中の HycoHyco と同一アプリ・同一署名であり、
 * 不正パッケージや別署名・ダウングレードでないことを検証する。
 */
object ApkPackageVerifier {

    fun verifyApkFile(
        context: Context,
        apkFile: File,
        allowSameVersion: Boolean = false,
    ): ApkVerificationResult {
        if (!apkFile.exists() || !apkFile.isFile || apkFile.length() <= 0L) {
            return ApkVerificationResult.Invalid("APK ファイルが見つからないか破損しています")
        }
        val pm = context.packageManager
        val installedInfo = getInstalledPackageInfo(pm, context.packageName)
            ?: return ApkVerificationResult.Invalid("インストール済みアプリ情報を取得できませんでした")
        val archiveInfo = getArchivePackageInfo(pm, apkFile.absolutePath)
            ?: return ApkVerificationResult.Invalid("APK パッケージを解析できませんでした（破損または未対応形式）")

        return verifyMetadata(
            expectedPackageName = context.packageName,
            installedVersionCode = PackageInfoCompat.getLongVersionCode(installedInfo),
            installedSigning = extractSigningProfile(installedInfo),
            archivePackageName = archiveInfo.packageName.orEmpty(),
            archiveVersionCode = PackageInfoCompat.getLongVersionCode(archiveInfo),
            archiveSigning = extractSigningProfile(archiveInfo),
            allowSameVersion = allowSameVersion,
        )
    }

    /** Android 依存なしで単体テスト可能な純粋メタデータ・署名一致検証 */
    internal fun verifyMetadata(
        expectedPackageName: String,
        installedVersionCode: Long,
        installedSignerDigests: Set<String>,
        archivePackageName: String,
        archiveVersionCode: Long,
        archiveSignerDigests: Set<String>,
        allowSameVersion: Boolean = false,
    ): ApkVerificationResult {
        return verifyMetadata(
            expectedPackageName = expectedPackageName,
            installedVersionCode = installedVersionCode,
            installedSigning = ApkSigningProfile(
                hasMultipleSigners = installedSignerDigests.size > 1,
                signerDigests = installedSignerDigests.toList(),
            ),
            archivePackageName = archivePackageName,
            archiveVersionCode = archiveVersionCode,
            archiveSigning = ApkSigningProfile(
                hasMultipleSigners = archiveSignerDigests.size > 1,
                signerDigests = archiveSignerDigests.toList(),
            ),
            allowSameVersion = allowSameVersion,
        )
    }

    /** `SigningInfo` 準拠で複数署名全一致・単独署名順方向鍵更新を検証する */
    internal fun verifyMetadata(
        expectedPackageName: String,
        installedVersionCode: Long,
        installedSigning: ApkSigningProfile,
        archivePackageName: String,
        archiveVersionCode: Long,
        archiveSigning: ApkSigningProfile,
        allowSameVersion: Boolean = false,
    ): ApkVerificationResult {
        if (archivePackageName != expectedPackageName) {
            return ApkVerificationResult.Invalid("別パッケージの APK のため中止しました ($archivePackageName)")
        }
        if (archiveVersionCode < installedVersionCode) {
            return ApkVerificationResult.Invalid("現在の版より古い APK へはダウングレードできません")
        }
        if (!allowSameVersion && archiveVersionCode == installedVersionCode) {
            return ApkVerificationResult.Invalid("現在と同じバージョンの APK は通常更新できません")
        }
        if (installedSigning.signerDigests.isEmpty() || archiveSigning.signerDigests.isEmpty()) {
            return ApkVerificationResult.Invalid("APK の署名証明書を確認できませんでした")
        }
        if (!areSignersCompatible(installedSigning, archiveSigning)) {
            return ApkVerificationResult.Invalid(
                "APK の署名が現在のアプリと一致しません（デバッグ版とリリース版間は上書き更新できません）"
            )
        }
        return ApkVerificationResult.Valid
    }

    private fun areSignersCompatible(
        installed: ApkSigningProfile,
        archive: ApkSigningProfile,
    ): Boolean {
        if (installed.hasMultipleSigners || archive.hasMultipleSigners) {
            return installed.hasMultipleSigners == archive.hasMultipleSigners &&
                installed.signerDigests.toSet() == archive.signerDigests.toSet()
        }
        val installedCurrent = installed.signerDigests.last()
        val archiveCurrent = archive.signerDigests.last()
        if (installedCurrent == archiveCurrent) return true
        // 単独署名の鍵更新は、インストール済み最新鍵が更新先履歴に含まれ、かつ更新先最新鍵が過去鍵への逆戻りでない場合のみ許可する。
        return installedCurrent in archive.signerDigests &&
            archiveCurrent !in installed.signerDigests
    }

    /**
     * APK アーカイブ解析用の `PackageManager` フラグを解決する。
     * AOSP の Android 9〜10（API 28〜29）では `getPackageArchiveInfo` が `GET_SIGNATURES` 未指定時に
     * 証明書収集をスキップし `signingInfo == null` となるため、`GET_SIGNING_CERTIFICATES` と併用する。
     */
    @Suppress("DEPRECATION")
    internal fun resolveArchivePackageInfoFlags(sdkInt: Int): Int = when {
        sdkInt >= Build.VERSION_CODES.R -> PackageManager.GET_SIGNING_CERTIFICATES
        sdkInt >= Build.VERSION_CODES.P -> PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES
        else -> PackageManager.GET_SIGNATURES
    }

    /** `SigningInfo` 優先・空または `null` 時は旧 `signatures` へフォールバックする純粋解決ヘルパー */
    internal fun resolveSigningProfile(
        signingInfoDigests: List<String>?,
        hasMultipleSignersFromSigningInfo: Boolean,
        legacyDigests: List<String>,
    ): ApkSigningProfile {
        if (!signingInfoDigests.isNullOrEmpty()) {
            return ApkSigningProfile(
                hasMultipleSigners = hasMultipleSignersFromSigningInfo,
                signerDigests = signingInfoDigests,
            )
        }
        return ApkSigningProfile(
            hasMultipleSigners = legacyDigests.size > 1,
            signerDigests = legacyDigests,
        )
    }

    @Suppress("DEPRECATION")
    private fun getInstalledPackageInfo(pm: PackageManager, packageName: String): PackageInfo? {
        val flag = resolveArchivePackageInfoFlags(Build.VERSION.SDK_INT)
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flag.toLong()))
            } else {
                pm.getPackageInfo(packageName, flag)
            }
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun getArchivePackageInfo(pm: PackageManager, apkPath: String): PackageInfo? {
        val flag = resolveArchivePackageInfoFlags(Build.VERSION.SDK_INT)
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(apkPath, PackageManager.PackageInfoFlags.of(flag.toLong()))
            } else {
                pm.getPackageArchiveInfo(apkPath, flag)
            }
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun extractSigningProfile(info: PackageInfo): ApkSigningProfile {
        val legacyDigests = (info.signatures ?: emptyArray()).map { sha256Hex(it.toByteArray()) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo
            val multi = signingInfo?.hasMultipleSigners() == true
            val signingInfoDigests = signingInfo?.let { si ->
                val signatures: Array<Signature> = if (multi) {
                    si.apkContentsSigners ?: emptyArray()
                } else {
                    si.signingCertificateHistory ?: emptyArray()
                }
                signatures.map { sha256Hex(it.toByteArray()) }
            }
            return resolveSigningProfile(
                signingInfoDigests = signingInfoDigests,
                hasMultipleSignersFromSigningInfo = multi,
                legacyDigests = legacyDigests,
            )
        }
        return ApkSigningProfile(
            hasMultipleSigners = legacyDigests.size > 1,
            signerDigests = legacyDigests,
        )
    }
}
