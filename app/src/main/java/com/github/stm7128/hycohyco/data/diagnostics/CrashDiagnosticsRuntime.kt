package com.github.stm7128.hycohyco.data.diagnostics

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.github.stm7128.hycohyco.domain.session.AccountSessionState
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.io.File

/**
 * プロセス全体で共有するクラッシュ診断ランタイム。
 *
 * Koin 起動前に軽量初期化し、アプリ起動障害を起こさないよう全例外を安全に吸収する。
 */
object CrashDiagnosticsRuntime {

    @Volatile
    private var sharedStore: CrashDiagnosticsStore? = null

    @Volatile
    private var sessionObserverJob: Job? = null

    /**
     * `Application.onCreate()` の早期（Koin 起動前）に呼び出す初期化処理。
     * 初期化失敗時もアプリ起動を妨げない。
     */
    fun install(context: Context) {
        try {
            val store = getOrCreateStore(context.applicationContext ?: context)
            CrashDiagnosticsUncaughtHandler.install(store)
        } catch (_: Throwable) {
            // 診断基盤自体の初期化障害で起動不能にしない
        }
    }

    /** プロセス共有の [CrashDiagnosticsStore] を取得（未生成時は生成）する。 */
    fun getOrCreateStore(context: Context): CrashDiagnosticsStore {
        sharedStore?.let { return it }
        return synchronized(this) {
            sharedStore ?: createDefaultStore(context.applicationContext ?: context).also {
                sharedStore = it
            }
        }
    }

    /**
     * アカウント切替・ログアウト・明示的再ログインをプロセス寿命で監視し、
     * 設定画面を開いていない間でも古い診断記録を破棄する。
     *
     * 初回の DataStore 読込（起動時ハイドレーション）では記録を消さない。
     */
    fun startSessionObserver(
        tracker: AccountSessionTracker,
        store: CrashDiagnosticsStore,
        scope: CoroutineScope,
    ) {
        synchronized(this) {
            if (sessionObserverJob?.isActive == true) return
            sessionObserverJob = scope.launch {
                var initialized = false
                var lastSession: AccountSessionState? = null
                var lastExplicitCount = 0L

                combine(tracker.state, tracker.explicitTransitionCount) { sessionState, explicitCount ->
                    sessionState to explicitCount
                }.collect { (sessionState, explicitCount) ->
                    if (!initialized) {
                        initialized = true
                        lastSession = sessionState
                        lastExplicitCount = explicitCount
                        return@collect
                    }

                    val previous = lastSession
                    val shouldClear = isRealAccountTransition(
                        previous = previous,
                        next = sessionState,
                        previousExplicitCount = lastExplicitCount,
                        nextExplicitCount = explicitCount,
                    )
                    lastSession = sessionState
                    lastExplicitCount = explicitCount

                    if (shouldClear) {
                        try {
                            store.clearOnSessionChange()
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: Throwable) {
                            // 削除失敗をセッション処理へ波及させない
                        }
                    }
                }
            }
        }
    }

    private fun createDefaultStore(context: Context): CrashDiagnosticsStore {
        val dir = File(context.noBackupFilesDir, FileCrashDiagnosticsStore.DIRECTORY_NAME)
        val versionName = resolveAppVersionSafe(context)
        return FileCrashDiagnosticsStore(
            directory = dir,
            appVersion = versionName,
            apiLevel = Build.VERSION.SDK_INT,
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
