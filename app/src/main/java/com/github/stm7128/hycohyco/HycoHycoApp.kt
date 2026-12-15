package com.github.stm7128.hycohyco

import android.app.Application
import android.content.pm.ApplicationInfo
import com.github.stm7128.hycohyco.data.download.OfflineDownloadManager
import com.github.stm7128.hycohyco.di.appModule
import com.github.stm7128.hycohyco.di.playbackModule
import com.github.stm7128.hycohyco.di.viewModelModule
import com.github.stm7128.hycohyco.di.watchHistorySyncModule
import com.github.stm7128.hycohyco.player.PlaybackSnapshotStore
import com.github.stm7128.hycohyco.ui.widget.HycoWidgetUpdater
import com.github.stm7128.hycohyco.util.SafeLogConfig
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.logger.Level

/**
 * HycoHyco アプリケーションクラス
 * アプリ全体のライフサイクル管理および DI (Koin) の初期化を行う。
 */
class HycoHycoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        SafeLogConfig.isDebugBuild = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

        startKoin {
            androidLogger(Level.ERROR)
            androidContext(this@HycoHycoApp)
            modules(appModule, playbackModule, viewModelModule, watchHistorySyncModule)
        }

        val snapshotStore = GlobalContext.get().get<PlaybackSnapshotStore>()
        HycoWidgetUpdater.startObserving(this, snapshotStore)
        GlobalContext.get().get<OfflineDownloadManager>().recoverInterruptedDownloadsAsync()
    }
}
