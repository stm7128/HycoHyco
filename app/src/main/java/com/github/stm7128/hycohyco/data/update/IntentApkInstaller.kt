package com.github.stm7128.hycohyco.data.update

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.github.stm7128.hycohyco.domain.model.AppInstallMethod
import java.io.File

/**
 * APK ビューア Intent の解決候補（単体テスト用の純粋データ）
 */
internal data class ApkInstallerCandidate(
    val packageName: String,
    val isSystemApp: Boolean,
)

/**
 * 標準 NATIVE 方式で優先するシステムパッケージインストーラー候補を選択する。
 * 自アプリ以外のシステムアプリ（`FLAG_SYSTEM` / `FLAG_UPDATED_SYSTEM_APP`）を優先し、
 * 見つからない場合は `null` を返して OS の既定解決へフォールバックする。
 */
internal fun selectPreferredNativeInstallerPackage(
    candidates: List<ApkInstallerCandidate>,
    selfPackageName: String,
): String? = candidates.firstOrNull { candidate ->
    candidate.isSystemApp &&
        candidate.packageName.isNotBlank() &&
        candidate.packageName != selfPackageName
}?.packageName

/**
 * 標準システムインストーラーおよび InstallerX Revived 向けの Intent ベース APK インストーラー
 */
class IntentApkInstaller {

    fun installWithNative(context: Context, apkFile: File): ApkInstallOutcome {
        if (!context.packageManager.canRequestPackageInstalls()) {
            return ApkInstallOutcome.NeedsUnknownAppSourcesPermission(
                "「不明なアプリのインストール」を許可すると更新画面へ進みます"
            )
        }
        return launchApkViewerIntent(
            context = context,
            apkFile = apkFile,
            method = AppInstallMethod.NATIVE,
            targetPackage = null,
        )
    }

    fun installWithInstallerX(context: Context, apkFile: File): ApkInstallOutcome =
        launchApkViewerIntent(
            context = context,
            apkFile = apkFile,
            method = AppInstallMethod.INSTALLER_X_REVIVED,
            targetPackage = ApkInstallerPackages.INSTALLER_X_REVIVED_PACKAGE,
        )

    private fun launchApkViewerIntent(
        context: Context,
        apkFile: File,
        method: AppInstallMethod,
        targetPackage: String?,
    ): ApkInstallOutcome {
        val uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        }.getOrElse { error ->
            return ApkInstallOutcome.Failed("APK URI の生成に失敗しました: ${error.localizedMessage.orEmpty()}")
        }

        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, ApkInstallerPackages.APK_MIME_TYPE)
            clipData = ClipData.newRawUri(null, uri)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (!targetPackage.isNullOrBlank()) {
                setPackage(targetPackage)
            }
        }

        val pm = context.packageManager
        val preferredNativePackage = if (targetPackage.isNullOrBlank()) {
            val candidates = queryApkViewerActivities(pm, intent).mapNotNull { info ->
                val appInfo = info.activityInfo?.applicationInfo ?: return@mapNotNull null
                val pkg = info.activityInfo?.packageName.orEmpty()
                val isSystem = (appInfo.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
                ApkInstallerCandidate(packageName = pkg, isSystemApp = isSystem)
            }
            selectPreferredNativeInstallerPackage(candidates, context.packageName)
        } else {
            null
        }
        if (preferredNativePackage != null) {
            intent.setPackage(preferredNativePackage)
        }

        val resolved = resolveApkViewerActivity(pm, intent)
            ?: if (preferredNativePackage != null) {
                intent.setPackage(null)
                resolveApkViewerActivity(pm, intent)
            } else {
                null
            }

        if (resolved == null) {
            return if (targetPackage != null) {
                ApkInstallOutcome.Unavailable(
                    method = method,
                    reason = "${method.displayName} が端末に見つかりません",
                )
            } else {
                ApkInstallOutcome.Failed("APK を開けるインストーラーが見つかりませんでした", allowNativeFallback = false)
            }
        }

        return runCatching {
            context.startActivity(intent)
            ApkInstallOutcome.Launched(method)
        }.getOrElse { error ->
            ApkInstallOutcome.Failed(
                message = "${method.displayName} の起動に失敗しました: ${error.localizedMessage.orEmpty()}",
                allowNativeFallback = method != AppInstallMethod.NATIVE,
            )
        }
    }

    private fun queryApkViewerActivities(pm: PackageManager, intent: Intent): List<ResolveInfo> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(
                intent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
        }

    private fun resolveApkViewerActivity(pm: PackageManager, intent: Intent): ResolveInfo? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.resolveActivity(
                intent,
                PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        }

    companion object {
        fun buildUnknownAppSourcesSettingsIntent(context: Context): Intent =
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = "package:${context.packageName}".toUri()
            }
    }
}
