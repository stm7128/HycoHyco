package com.github.stm7128.hycohyco

import android.app.Application
import android.content.pm.ApplicationInfo
import com.github.stm7128.hycohyco.data.diagnostics.CrashDiagnosticsRuntime
import com.github.stm7128.hycohyco.data.diagnostics.CrashDiagnosticsStore
import com.github.stm7128.hycohyco.data.download.OfflineDownloadManager
import com.github.stm7128.hycohyco.di.appModule
import com.github.stm7128.hycohyco.di.playbackModule
import com.github.stm7128.hycohyco.di.viewModelModule
import com.github.stm7128.hycohyco.di.watchHistorySyncModule
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.player.PlaybackSnapshotStore
import com.github.stm7128.hycohyco.ui.widget.HycoWidgetUpdater
import com.github.stm7128.hycohyco.util.SafeLogConfig
import kotlinx.coroutines.CoroutineScope
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.logger.Level
import org.koin.core.qualifier.named

/**
 * HycoHyco アプリケーションクラス
 * アプリ全体のライフサイクル管理および DI (Koin) の初期化を行う。
 */
class HycoHycoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        SafeLogConfig.isDebugBuild = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        CrashDiagnosticsRuntime.install(this)

        startKoin {
            androidLogger(Level.ERROR)
            androidContext(this@HycoHycoApp)
            modules(appModule, playbackModule, viewModelModule, watchHistorySyncModule)
        }

        val koin = GlobalContext.get()
        CrashDiagnosticsRuntime.startSessionObserver(
            tracker = koin.get<AccountSessionTracker>(),
            store = koin.get<CrashDiagnosticsStore>(),
            scope = koin.get<CoroutineScope>(named("applicationIoScope")),
        )
        val snapshotStore = koin.get<PlaybackSnapshotStore>()
        HycoWidgetUpdater.startObserving(this, snapshotStore)
        koin.get<OfflineDownloadManager>().recoverInterruptedDownloadsAsync()
    }
}
