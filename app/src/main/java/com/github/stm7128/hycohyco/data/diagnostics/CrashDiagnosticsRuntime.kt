package com.github.stm7128.hycohyco.data.diagnostics

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.github.stm7128.hycohyco.domain.session.AccountSessionState
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import kotlinx.coroutines.CancellationException
import java.io.File

/**
 * プロセス全体で共有するクラッシュ診断ランタイム。
 *
 * Koin 起動前に軽量初期化し、診断固有の初期化障害でアプリが起動不能にならないよう
 * [UnavailableCrashDiagnosticsStore] へ安全にフォールバックする。
 */
object CrashDiagnosticsRuntime {

    @Volatile
    private var sharedStore: CrashDiagnosticsStore? = null

    /**
     * `Application.onCreate()` の早期（Koin 起動前）に呼び出す初期化処理。
     * 初期化失敗時もアプリ起動を妨げず、以後のストア取得で同じ例外が再発しないようにする。
     */
    fun install(context: Context) {
        try {
            val store = getOrCreateStore(context.applicationContext ?: context)
            if (store.isAvailable) {
                CrashDiagnosticsUncaughtHandler.install(store)
            }
        } catch (_: Throwable) {
            // 診断基盤自体の初期化障害で起動不能にしない
        }
    }

    /**
     * プロセス共有の [CrashDiagnosticsStore] を取得（未生成時は生成）する。
     * 診断ストア自身の生成失敗時は [UnavailableCrashDiagnosticsStore] を固定保持して返す。
     */
    fun getOrCreateStore(context: Context): CrashDiagnosticsStore =
        getOrCreateStoreSafe { createDefaultStore(context.applicationContext ?: context) }

    /** テスト可能にしたストア生成フォールバック補助。 */
    internal fun getOrCreateStoreSafe(factory: () -> CrashDiagnosticsStore): CrashDiagnosticsStore {
        sharedStore?.let { return it }
        return synchronized(this) {
            sharedStore ?: try {
                factory()
            } catch (_: Throwable) {
                UnavailableCrashDiagnosticsStore(apiLevel = resolveSdkIntSafe())
            }.also { sharedStore = it }
        }
    }

    /** テスト間で共有ストア状態を分離するためのリセット（本番コードからは呼ばない）。 */
    internal fun resetForTesting() {
        synchronized(this) {
            sharedStore = null
        }
    }

    /**
     * プロセス寿命の [CrashDiagnosticsController] を用いてセッション監視を開始する。
     * 診断利用不可時や監視開始固有の失敗時はアプリ起動や認証処理へ波及させない。
     */
    fun startSessionObserverSafely(
        controller: CrashDiagnosticsController,
        tracker: AccountSessionTracker,
        store: CrashDiagnosticsStore,
    ) {
        if (!store.isAvailable) return
        try {
            controller.startSessionObserver(tracker)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            // 診断監視の開始失敗をアプリ起動や認証処理へ波及させない
        }
    }

    private fun createDefaultStore(context: Context): CrashDiagnosticsStore {
        val dir = File(context.noBackupFilesDir, FileCrashDiagnosticsStore.DIRECTORY_NAME)
        val versionName = resolveAppVersionSafe(context)
        return FileCrashDiagnosticsStore(
            directory = dir,
            appVersion = versionName,
            apiLevel = resolveSdkIntSafe(),
        )
    }

    private fun resolveAppVersionSafe(context: Context): String = try {
        val pkgName = context.packageName
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(pkgName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(pkgName, 0)
        }
        sanitizeAppVersion(info.versionName.orEmpty())
    } catch (_: Throwable) {
        UNKNOWN_APP_VERSION
    }

    private fun resolveSdkIntSafe(): Int = try {
        Build.VERSION.SDK_INT
    } catch (_: Throwable) {
        0
    }
}

/**
 * 起動時の初回セッション読込と、実際のログアウト・アカウント切替・再ログインを区別する判定。
 */
internal fun isRealAccountTransition(
    previous: AccountSessionState?,
    next: AccountSessionState,
    previousExplicitCount: Long,
    nextExplicitCount: Long,
): Boolean {
    if (previous == null) return false
    if (nextExplicitCount != previousExplicitCount) return true
    if (previous.session.isLoggedIn && !next.session.isLoggedIn) return true
    if (previous.session.isLoggedIn && next.session.isLoggedIn && previous.session.userId != next.session.userId) {
        return true
    }
    return false
}
