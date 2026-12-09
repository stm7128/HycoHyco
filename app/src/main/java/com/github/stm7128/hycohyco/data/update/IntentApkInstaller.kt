package com.github.stm7128.hycohyco.data.update

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.github.stm7128.hycohyco.domain.model.AppInstallMethod
import java.io.File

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
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (!targetPackage.isNullOrBlank()) {
                setPackage(targetPackage)
            }
        }

        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.resolveActivity(
                intent,
                android.content.pm.PackageManager.ResolveInfoFlags.of(android.content.pm.PackageManager.MATCH_DEFAULT_ONLY.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.resolveActivity(intent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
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

    companion object {
        fun buildUnknownAppSourcesSettingsIntent(context: Context): Intent =
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                data = "package:${context.packageName}".toUri()
            }
    }
}
