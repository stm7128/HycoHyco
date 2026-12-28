package com.github.stm7128.hycohyco

import android.app.Application
import android.content.pm.ApplicationInfo
import com.github.stm7128.hycohyco.data.backup.WorkManagerAutoBackupScheduler
import com.github.stm7128.hycohyco.data.diagnostics.CrashDiagnosticsController
import com.github.stm7128.hycohyco.data.diagnostics.CrashDiagnosticsRuntime
import com.github.stm7128.hycohyco.data.diagnostics.CrashDiagnosticsStore
import com.github.stm7128.hycohyco.data.download.OfflineDownloadManager
import com.github.stm7128.hycohyco.data.local.AutoBackupPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.DanmakuFontPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.DanmakuFontStorage
import com.github.stm7128.hycohyco.di.appModule
import com.github.stm7128.hycohyco.di.playbackModule
import com.github.stm7128.hycohyco.di.viewModelModule
import com.github.stm7128.hycohyco.di.watchHistorySyncModule
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.player.PlaybackSnapshotStore
import com.github.stm7128.hycohyco.player.danmaku.DanmakuFontRegistry
import com.github.stm7128.hycohyco.ui.widget.HycoWidgetUpdater
import com.github.stm7128.hycohyco.util.SafeLogConfig
import com.github.stm7128.hycohyco.util.safeLogW
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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
        // Koin 定義不備は握り潰さず即検出し、診断保存先の初期化失敗のみストア層で安全隔離する。
        val sessionTracker = koin.get<AccountSessionTracker>()
        val diagnosticsStore = koin.get<CrashDiagnosticsStore>()
        val diagnosticsController = koin.get<CrashDiagnosticsController>()
        CrashDiagnosticsRuntime.startSessionObserverSafely(
            controller = diagnosticsController,
            tracker = sessionTracker,
            store = diagnosticsStore,
        )
        val snapshotStore = koin.get<PlaybackSnapshotStore>()
        HycoWidgetUpdater.startObserving(this, snapshotStore)
        koin.get<OfflineDownloadManager>().recoverInterruptedDownloadsAsync()
        val appIoScope = koin.get<CoroutineScope>(named("applicationIoScope"))
        val danmakuFontStorage = koin.get<DanmakuFontStorage>()
        DanmakuFontRegistry.initializeAsync(
            storage = danmakuFontStorage,
            preferences = koin.get<DanmakuFontPreferencesDataSource>(),
            scope = appIoScope,
        )
        val autoBackupPrefs = koin.get<AutoBackupPreferencesDataSource>()
        val autoBackupScheduler = koin.get<WorkManagerAutoBackupScheduler>()
        appIoScope.launch {
            try {
                danmakuFontStorage.cleanupTempFiles()
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                safeLogW("HycoHycoApp", "互換フォント一時ファイルの起動時清掃に失敗しました", e)
            }
            try {
                autoBackupScheduler.syncSchedule(autoBackupPrefs.settingsStrict.first())
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                safeLogW("HycoHycoApp", "自動バックアップの起動時スケジュール整合に失敗しました", e)
            }
        }
    }
}
