package com.github.stm7128.hycohyco.data.update

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.RemoteException
import android.os.IBinder
import android.os.ParcelFileDescriptor
import androidx.core.content.pm.PackageInfoCompat
import com.github.stm7128.hycohyco.domain.model.AppInstallMethod
import com.hamondev.shevery.api.SheveryPrivilege
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import java.io.File
import kotlin.coroutines.resume

/**
 * Shizuku / Shevery の UserService 経由で APK の非対話インストールを実行するインストーラー
 */
class PrivilegedApkInstaller {

    suspend fun installWithShizuku(
        context: Context,
        apkFile: File,
        expectedSha256: String? = null,
        allowSameVersion: Boolean = false,
    ): ApkInstallOutcome {
        val appContext = context.applicationContext
        if (!isPackageInstalled(appContext.packageManager, ApkInstallerPackages.SHIZUKU_PACKAGE)) {
            return ApkInstallOutcome.Unavailable(AppInstallMethod.SHIZUKU, "Shizuku が端末に見つかりません")
        }
        if (!runCatching { Shizuku.pingBinder() }.getOrDefault(false)) {
            return ApkInstallOutcome.Unavailable(
                AppInstallMethod.SHIZUKU,
                "Shizuku サービスが起動していません",
            )
        }
        val granted = ensureShizukuPermission()
        if (!granted) {
            return ApkInstallOutcome.Unavailable(
                AppInstallMethod.SHIZUKU,
                "Shizuku の権限が許可されませんでした",
            )
        }
        val args = Shizuku.UserServiceArgs(ComponentName(appContext, ShizukuInstallUserService::class.java))
            .daemon(false)
            .processNameSuffix("apk_installer_shizuku")
            .tag("hyco_apk_installer_shizuku")
            .version(resolveAppVersionCode(appContext))

        return executeViaUserService(
            context = appContext,
            method = AppInstallMethod.SHIZUKU,
            apkFile = apkFile,
            expectedSha256 = expectedSha256,
            allowSameVersion = allowSameVersion,
            bind = { conn -> Shizuku.bindUserService(args, conn) },
            unbind = { conn ->
                try {
                    Shizuku.unbindUserService(args, conn, true)
                } catch (_: Exception) {
                }
            },
        )
    }

    suspend fun installWithShevery(
        context: Context,
        apkFile: File,
        expectedSha256: String? = null,
        allowSameVersion: Boolean = false,
    ): ApkInstallOutcome {
        val appContext = context.applicationContext
        if (!isPackageInstalled(appContext.packageManager, ApkInstallerPackages.SHEVERY_PACKAGE)) {
            return ApkInstallOutcome.Unavailable(AppInstallMethod.SHEVERY, "Shevery が端末に見つかりません")
        }
        val alive = runCatching {
            SheveryPrivilege.connectFast(appContext)
            SheveryPrivilege.pingBinder()
        }.getOrDefault(false)
        if (!alive) {
            return ApkInstallOutcome.Unavailable(
                AppInstallMethod.SHEVERY,
                "Shevery サービスが起動していません",
            )
        }
        val granted = ensureSheveryPermission()
        if (!granted) {
            return ApkInstallOutcome.Unavailable(
                AppInstallMethod.SHEVERY,
                "Shevery の権限が許可されませんでした",
            )
        }
        val args = SheveryPrivilege.UserServiceArgs(
            ComponentName(appContext, ShizukuInstallUserService::class.java)
        )
            .daemon(false)
            .processNameSuffix("apk_installer_shevery")
            .tag("hyco_apk_installer_shevery")
            .version(resolveAppVersionCode(appContext))

        return executeViaUserService(
            context = appContext,
            method = AppInstallMethod.SHEVERY,
            apkFile = apkFile,
            expectedSha256 = expectedSha256,
            allowSameVersion = allowSameVersion,
            bind = { conn -> SheveryPrivilege.bindUserService(args, conn) },
            unbind = { conn ->
                try {
                    SheveryPrivilege.unbindUserService(args, conn, true)
                } catch (_: Exception) {
                }
            },
        )
    }

    private suspend fun ensureShizukuPermission(): Boolean {
        if (runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }.getOrDefault(false)) {
            return true
        }
        if (runCatching { Shizuku.shouldShowRequestPermissionRationale() }.getOrDefault(false)) {
            return false
        }
        return withTimeoutOrNull(PERMISSION_TIMEOUT_MS) {
            suspendCancellableCoroutine { cont ->
                val listener = object : Shizuku.OnRequestPermissionResultListener {
                    override fun onRequestPermissionResult(requestCode: Int, grantResult: Int) {
                        if (requestCode != REQUEST_CODE_SHIZUKU) return
                        Shizuku.removeRequestPermissionResultListener(this)
                        if (cont.isActive) cont.resume(grantResult == PackageManager.PERMISSION_GRANTED)
                    }
                }
                Shizuku.addRequestPermissionResultListener(listener)
                cont.invokeOnCancellation { Shizuku.removeRequestPermissionResultListener(listener) }
                runCatching { Shizuku.requestPermission(REQUEST_CODE_SHIZUKU) }.onFailure {
                    Shizuku.removeRequestPermissionResultListener(listener)
                    if (cont.isActive) cont.resume(false)
                }
            }
        } ?: false
    }

    private suspend fun ensureSheveryPermission(): Boolean {
        if (runCatching { SheveryPrivilege.isGranted() }.getOrDefault(false)) {
            return true
        }
        if (runCatching { SheveryPrivilege.shouldShowRequestPermissionRationale() }.getOrDefault(false)) {
            return false
        }
        return withTimeoutOrNull(PERMISSION_TIMEOUT_MS) {
            suspendCancellableCoroutine { cont ->
                val listener = object : SheveryPrivilege.OnPermissionResultListener {
                    override fun onPermissionResult(requestCode: Int, grantResult: Int) {
                        if (requestCode != REQUEST_CODE_SHEVERY) return
                        SheveryPrivilege.removePermissionResultListener(this)
                        if (cont.isActive) cont.resume(grantResult == PackageManager.PERMISSION_GRANTED)
                    }
                }
                SheveryPrivilege.addPermissionResultListener(listener)
                cont.invokeOnCancellation { SheveryPrivilege.removePermissionResultListener(listener) }
                runCatching { SheveryPrivilege.requestPermission(REQUEST_CODE_SHEVERY) }.onFailure {
                    SheveryPrivilege.removePermissionResultListener(listener)
                    if (cont.isActive) cont.resume(false)
                }
            }
        } ?: false
    }

    private suspend fun executeViaUserService(
        context: Context,
        method: AppInstallMethod,
        apkFile: File,
        expectedSha256: String? = null,
        allowSameVersion: Boolean = false,
        bind: (ServiceConnection) -> Unit,
        unbind: (ServiceConnection) -> Unit,
    ): ApkInstallOutcome {
        var connectionRef: ServiceConnection? = null
        try {
            val bound = withTimeoutOrNull(BIND_TIMEOUT_MS) {
                suspendCancellableCoroutine<Pair<IApkInstallUserService, ServiceConnection>?> { cont ->
                    val conn = object : ServiceConnection {
                        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                            val service = IApkInstallUserService.Stub.asInterface(binder)
                            if (cont.isActive) cont.resume(service?.let { it to this })
                        }

                        override fun onServiceDisconnected(name: ComponentName?) {
                            if (cont.isActive) cont.resume(null)
                        }
                    }
                    connectionRef = conn
                    runCatching { bind(conn) }.onFailure {
                        if (cont.isActive) cont.resume(null)
                    }
                }
            } ?: return ApkInstallOutcome.Failed("${method.displayName} へのサービス接続がタイムアウトしました")

            val (service, conn) = bound
            connectionRef = conn
            val rawResult = withContext(Dispatchers.IO) {
                // 権限待ち・接続待ちの間にキャッシュが差し替わる可能性があるため、パッケージ検証→SHA-256算出＆照合→投入の順で実行する。
                val size = apkFile.length()
                if (!isValidPrivilegedApkSize(size, size)) return@withContext "ERR: APK サイズが不正です"
                val verification = ApkPackageVerifier.verifyApkFile(context, apkFile, allowSameVersion)
                if (verification is ApkVerificationResult.Invalid) return@withContext "ERR: ${verification.reason}"
                val digest = computeAndVerifyPrivilegedApkDigest(apkFile, size, expectedSha256)
                    ?: return@withContext "ERR: APK の SHA-256 ダイジェストが一致しないかサイズが変化しました"
                ParcelFileDescriptor.open(apkFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    service.installApk(pfd, size, digest)
                }
            }
            return interpretUserServiceResult(method, rawResult)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: RemoteException) {
            // 自己アップデート確定時に OS がアプリと UserService を終了した場合を含む。
            // commit 後に応答だけ失われた可能性があるため、結果不明として扱う
            return interruptedInstallOutcome()
        } catch (e: Exception) {
            return ApkInstallOutcome.Failed(
                message = "${method.displayName} での更新中にエラーが発生しました: ${e.localizedMessage.orEmpty()}"
            )
        } finally {
            connectionRef?.let { unbind(it) }
        }
    }

    private fun resolveAppVersionCode(context: Context): Int {
        val info = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
        }.getOrNull() ?: return 1
        return PackageInfoCompat.getLongVersionCode(info).toInt()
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

    internal companion object {
        private const val REQUEST_CODE_SHIZUKU = 5801
        private const val REQUEST_CODE_SHEVERY = 5802
        private const val PERMISSION_TIMEOUT_MS = 60_000L
        private const val BIND_TIMEOUT_MS = 15_000L

        internal fun interruptedInstallOutcome() = ApkInstallOutcome.Failed(
            message = "接続が切れたため更新結果は不明です。再起動後にアプリ情報でバージョンを確認してください",
            allowNativeFallback = false,
        )

        internal fun interpretUserServiceResult(
            method: AppInstallMethod,
            rawResult: String?,
        ): ApkInstallOutcome {
            val trimmed = rawResult?.trim().orEmpty()
            return if (trimmed == ShizukuInstallUserService.RESULT_OK) {
                ApkInstallOutcome.Completed(method)
            } else {
                val msg = trimmed.removePrefix(ShizukuInstallUserService.ERROR_PREFIX).trim()
                    .ifBlank { "${method.displayName} でのインストールに失敗しました" }
                ApkInstallOutcome.Failed(message = msg)
            }
        }
    }
}
