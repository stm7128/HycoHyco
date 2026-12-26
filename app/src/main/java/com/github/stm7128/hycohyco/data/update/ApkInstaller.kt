package com.github.stm7128.hycohyco.data.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.net.toUri
import com.github.stm7128.hycohyco.domain.model.AppInstallMethod
import com.github.stm7128.hycohyco.domain.model.InstallMethodAvailability
import com.hamondev.shevery.api.SheveryPrivilege
import rikka.shizuku.Shizuku
import java.io.File

/**
 * APK インストール実行結果
 */
sealed interface ApkInstallOutcome {
    /** システムまたは外部インストーラー画面を起動した */
    data class Launched(val method: AppInstallMethod) : ApkInstallOutcome

    /** Shizuku / Shevery 経由でインストールコマンドの投入が完了した */
    data class Completed(val method: AppInstallMethod) : ApkInstallOutcome

    /** 標準「不明なアプリのインストール」許可画面への遷移が必要 */
    data class NeedsUnknownAppSourcesPermission(val message: String) : ApkInstallOutcome

    /** 対象アプリが未インストールまたは権限未許可・未起動 */
    data class Unavailable(val method: AppInstallMethod, val reason: String) : ApkInstallOutcome

    /** インストール処理中の失敗 */
    data class Failed(val message: String, val allowNativeFallback: Boolean = true) : ApkInstallOutcome
}

internal object ApkInstallerPackages {
    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    const val SHEVERY_PACKAGE = "com.hamondev.shevery"
    const val INSTALLER_X_REVIVED_PACKAGE = "com.rosan.installer.x.revived"
    const val APK_MIME_TYPE = "application/vnd.android.package-archive"
}

/**
 * 選択された [AppInstallMethod] に応じて検証済み APK のインストールおよび状態判定を行うファサード
 */
class ApkInstallCoordinator(
    private val intentInstaller: IntentApkInstaller = IntentApkInstaller(),
    private val privilegedInstaller: PrivilegedApkInstaller = PrivilegedApkInstaller(),
) {
    fun inspectAvailability(context: Context): List<InstallMethodAvailability> {
        val pm = context.packageManager
        val canNative = pm.canRequestPackageInstalls()
        val nativeState = InstallMethodAvailability(
            method = AppInstallMethod.NATIVE,
            isAvailable = true,
            statusLabel = if (canNative) "利用可能" else "初回のみインストール許可が必要",
            needsPermissionGrant = !canNative,
        )

        val shizukuInstalled = isPackageInstalled(pm, ApkInstallerPackages.SHIZUKU_PACKAGE)
        val shizukuAlive = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        val shizukuGranted = shizukuAlive && runCatching {
            Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        val shizukuState = when {
            !shizukuInstalled -> InstallMethodAvailability(AppInstallMethod.SHIZUKU, false, "アプリ未導入")
            !shizukuAlive -> InstallMethodAvailability(AppInstallMethod.SHIZUKU, false, "サービス未起動")
            !shizukuGranted -> InstallMethodAvailability(AppInstallMethod.SHIZUKU, true, "権限の許可が必要", true)
            else -> InstallMethodAvailability(AppInstallMethod.SHIZUKU, true, "利用可能（許可済み）")
        }

        val sheveryInstalled = isPackageInstalled(pm, ApkInstallerPackages.SHEVERY_PACKAGE)
        val sheveryAlive = if (sheveryInstalled) {
            runCatching {
                SheveryPrivilege.connectFast(context.applicationContext)
                SheveryPrivilege.pingBinder()
            }.getOrDefault(false)
        } else {
            false
        }
        val sheveryGranted = sheveryAlive && runCatching { SheveryPrivilege.isGranted() }.getOrDefault(false)
        val sheveryState = when {
            !sheveryInstalled -> InstallMethodAvailability(AppInstallMethod.SHEVERY, false, "アプリ未導入")
            !sheveryAlive -> InstallMethodAvailability(AppInstallMethod.SHEVERY, false, "サービス未起動")
            !sheveryGranted -> InstallMethodAvailability(AppInstallMethod.SHEVERY, true, "権限の許可が必要", true)
            else -> InstallMethodAvailability(AppInstallMethod.SHEVERY, true, "利用可能（許可済み）")
        }

        val installerXInstalled = canResolveApkIntentForPackage(
            pm = pm,
            authority = "${context.packageName}.fileprovider",
            packageName = ApkInstallerPackages.INSTALLER_X_REVIVED_PACKAGE,
        )
        val installerXState = InstallMethodAvailability(
            method = AppInstallMethod.INSTALLER_X_REVIVED,
            isAvailable = installerXInstalled,
            statusLabel = if (installerXInstalled) "利用可能" else "アプリ未導入",
        )

        return listOf(nativeState, shizukuState, sheveryState, installerXState)
    }

    suspend fun install(
        context: Context,
        apkFile: File,
        method: AppInstallMethod,
        expectedSha256: String? = null,
        allowSameVersion: Boolean = false,
    ): ApkInstallOutcome = when (method) {
        AppInstallMethod.NATIVE -> intentInstaller.installWithNative(context, apkFile)
        AppInstallMethod.INSTALLER_X_REVIVED -> intentInstaller.installWithInstallerX(context, apkFile)
        AppInstallMethod.SHIZUKU -> privilegedInstaller.installWithShizuku(context, apkFile, expectedSha256, allowSameVersion)
        AppInstallMethod.SHEVERY -> privilegedInstaller.installWithShevery(context, apkFile, expectedSha256, allowSameVersion)
    }

    private fun isPackageInstalled(pm: PackageManager, packageName: String): Boolean =
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
        }.isSuccess

    private fun canResolveApkIntentForPackage(
        pm: PackageManager,
        authority: String,
        packageName: String,
    ): Boolean {
        val probe = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(
                "content://$authority/updates/probe.apk".toUri(),
                ApkInstallerPackages.APK_MIME_TYPE,
            )
            setPackage(packageName)
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.resolveActivity(probe, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())) != null
        } else {
            @Suppress("DEPRECATION")
            pm.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY) != null
        }
    }
}
