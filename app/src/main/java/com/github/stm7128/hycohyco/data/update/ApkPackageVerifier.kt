package com.github.stm7128.hycohyco.data.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import java.security.MessageDigest

/**
 * ダウンロード済み APK の正当性検証結果
 */
sealed interface ApkVerificationResult {
    data object Valid : ApkVerificationResult
    data class Invalid(val reason: String) : ApkVerificationResult
}

/**
 * ダウンロード済み APK が現在インストール中の HycoHyco と同一アプリ・同一署名であり、
 * 不正パッケージや別署名・ダウングレードでないことを検証する。
 */
object ApkPackageVerifier {

    fun verifyApkFile(context: Context, apkFile: File): ApkVerificationResult {
        if (!apkFile.exists() || !apkFile.isFile || apkFile.length() <= 0L) {
            return ApkVerificationResult.Invalid("APK ファイルが見つからないか破損しています")
        }
        val pm = context.packageManager
        val installedInfo = getInstalledPackageInfo(pm, context.packageName)
            ?: return ApkVerificationResult.Invalid("インストール済みアプリ情報を取得できませんでした")
        val archiveInfo = getArchivePackageInfo(pm, apkFile.absolutePath)
            ?: return ApkVerificationResult.Invalid("APK パッケージを解析できませんでした（破損または未対応形式）")

        val installedSigners = extractSignerSha256(installedInfo)
        val archiveSigners = extractSignerSha256(archiveInfo)

        return verifyMetadata(
            expectedPackageName = context.packageName,
            installedVersionCode = PackageInfoCompat.getLongVersionCode(installedInfo),
            installedSignerDigests = installedSigners,
            archivePackageName = archiveInfo.packageName.orEmpty(),
            archiveVersionCode = PackageInfoCompat.getLongVersionCode(archiveInfo),
            archiveSignerDigests = archiveSigners,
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
    ): ApkVerificationResult {
        if (archivePackageName != expectedPackageName) {
            return ApkVerificationResult.Invalid("別パッケージの APK のため中止しました ($archivePackageName)")
        }
        if (archiveVersionCode < installedVersionCode) {
            return ApkVerificationResult.Invalid("現在の版より古い APK へはダウングレードできません")
        }
        if (installedSignerDigests.isEmpty() || archiveSignerDigests.isEmpty()) {
            return ApkVerificationResult.Invalid("APK の署名証明書を確認できませんでした")
        }
        if (installedSignerDigests.intersect(archiveSignerDigests).isEmpty()) {
            return ApkVerificationResult.Invalid(
                "APK の署名が現在のアプリと一致しません（デバッグ版とリリース版間は上書き更新できません）"
            )
        }
        return ApkVerificationResult.Valid
    }

    @Suppress("DEPRECATION")
    private fun getInstalledPackageInfo(pm: PackageManager, packageName: String): PackageInfo? {
        val flag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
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
        val flag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(apkPath, PackageManager.PackageInfoFlags.of(flag.toLong()))
            } else {
                pm.getPackageArchiveInfo(apkPath, flag)
            }
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun extractSignerSha256(info: PackageInfo): Set<String> {
        val signatures: Array<Signature> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo ?: return emptySet()
            if (signingInfo.hasMultipleSigners()) {
                signingInfo.apkContentsSigners
            } else {
                signingInfo.signingCertificateHistory
            }
        } else {
            info.signatures ?: emptyArray()
        }
        return signatures.mapTo(linkedSetOf()) { sha256Hex(it.toByteArray()) }
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString(separator = "") { "%02x".format(it) }
    }
}
