package com.github.stm7128.hycohyco.di

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.github.stm7128.hycohyco.data.backup.BackupManager
import com.github.stm7128.hycohyco.data.diagnostics.CrashDiagnosticsController
import com.github.stm7128.hycohyco.data.diagnostics.CrashDiagnosticsStore
import com.github.stm7128.hycohyco.data.download.OfflineDownloadManager
import com.github.stm7128.hycohyco.data.download.OfflineDownloader
import com.github.stm7128.hycohyco.data.local.AuthPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.StorageCacheManager
import com.github.stm7128.hycohyco.data.local.db.DownloadDao
import com.github.stm7128.hycohyco.data.local.db.HycoDatabaseHelper
import com.github.stm7128.hycohyco.data.local.db.PlaybackStatsDao
import com.github.stm7128.hycohyco.data.local.db.WatchHistorySyncStateDao
import com.github.stm7128.hycohyco.data.repository.PlaybackStatsRecorder
import com.github.stm7128.hycohyco.domain.repository.*
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.player.NicoPlaybackManager
import com.github.stm7128.hycohyco.player.PlaybackCommandDispatcher
import com.github.stm7128.hycohyco.player.PlaybackQueueBridge
import com.github.stm7128.hycohyco.player.SleepTimerManager
import com.github.stm7128.hycohyco.ui.MainViewModel
import com.github.stm7128.hycohyco.ui.home.HomeViewModel
import com.github.stm7128.hycohyco.ui.library.LibraryViewModel
import com.github.stm7128.hycohyco.ui.player.PlayerViewModel
import com.github.stm7128.hycohyco.ui.search.SearchViewModel
import com.github.stm7128.hycohyco.ui.settings.HomeTabEditorViewModel
import com.github.stm7128.hycohyco.ui.settings.SettingsCrashDiagnosticsViewModel
import com.github.stm7128.hycohyco.ui.settings.SettingsWatchHistorySyncViewModel
import com.github.stm7128.hycohyco.ui.shorts.ShortsViewModel
import kotlinx.coroutines.CoroutineScope
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.koin.core.qualifier.named

/**
 * 実 Android ランタイム上で [com.github.stm7128.hycohyco.HycoHycoApp] の Koin グラフ全件
 * （Android Context 依存の DB・ExoPlayer・WorkManager・全 8 ViewModel）を解決検証する統合テスト。
 */
@RunWith(AndroidJUnit4::class)
class KoinGraphAndroidTest {

    @Test
    fun 実アプリのKoinグラフでAndroid依存シングルトンと共有配線が解決できる() {
        val koin = GlobalContext.get()

        // テストの実行順によらず ExoPlayer の初回生成をメインスレッドに揃える。
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val manager = koin.get<NicoPlaybackManager>()
            assertSame(koin.get<SleepTimerManager>(), manager.sleepTimerManager)
        }

        assertSame(koin.get<PlaybackQueueBridge>(), koin.get<PlaybackQueueBridge>())
        assertSame(koin.get<AccountSessionTracker>(), koin.get<AccountSessionTracker>())
        assertSame(koin.get<LibraryRepository>(), koin.get<WatchHistoryLocalProgressStore>())
        assertNotNull(koin.get<CoroutineScope>(named("applicationIoScope")))

        listOf(
            HycoDatabaseHelper::class, DownloadDao::class, WatchHistorySyncStateDao::class,
            PlaybackStatsDao::class, PlaybackStatsStore::class, PlaybackStatsRecorder::class,
            BackupManager::class, StorageCacheManager::class, AuthPreferencesDataSource::class,
            OfflineDownloader::class, OfflineDownloadManager::class,
            PlaybackCommandDispatcher::class, WatchHistorySyncRepository::class,
            WatchHistorySyncScheduler::class, WatchHistorySyncSettingsController::class,
            CrashDiagnosticsStore::class, CrashDiagnosticsController::class,
        ).forEach { clazz ->
            assertNotNull("解決失敗: $clazz", koin.get<Any>(clazz = clazz))
        }
    }

    @Test
    fun 実アプリのKoinグラフで全9ViewModelが生成され破棄できる() {
        val koin = GlobalContext.get()
        val store = ViewModelStore()
        val factory = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                koin.get(clazz = modelClass.kotlin)
        }
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            try {
                val provider = ViewModelProvider(store, factory)
                listOf(
                    MainViewModel::class.java,
                    HomeViewModel::class.java,
                    SearchViewModel::class.java,
                    LibraryViewModel::class.java,
                    SettingsWatchHistorySyncViewModel::class.java,
                    SettingsCrashDiagnosticsViewModel::class.java,
                    HomeTabEditorViewModel::class.java,
                    PlayerViewModel::class.java,
                    ShortsViewModel::class.java,
                ).forEach { vmClass ->
                    assertNotNull("ViewModel 生成失敗: $vmClass", provider[vmClass])
                }
            } finally {
                store.clear()
            }
        }
    }
}
