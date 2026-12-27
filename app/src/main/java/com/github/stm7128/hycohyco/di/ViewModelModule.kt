package com.github.stm7128.hycohyco.di

import com.github.stm7128.hycohyco.ui.MainViewModel
import com.github.stm7128.hycohyco.ui.home.HomeViewModel
import com.github.stm7128.hycohyco.ui.library.LibraryViewModel
import com.github.stm7128.hycohyco.ui.player.PlayerViewModel
import com.github.stm7128.hycohyco.ui.search.SearchViewModel
import com.github.stm7128.hycohyco.ui.settings.HomeTabEditorViewModel
import com.github.stm7128.hycohyco.ui.settings.SettingsCrashDiagnosticsViewModel
import com.github.stm7128.hycohyco.ui.settings.SettingsDanmakuFontViewModel
import com.github.stm7128.hycohyco.ui.settings.SettingsWatchHistorySyncViewModel
import com.github.stm7128.hycohyco.ui.shorts.ShortsViewModel
import com.github.stm7128.hycohyco.ui.stats.PlaybackStatsViewModel
import com.github.stm7128.hycohyco.util.NetworkHelper
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/**
 * ViewModel 用 Koin DI モジュール
 */
val viewModelModule = module {
    viewModel {
        MainViewModel(
            themeRepository = get(),
            playerPreferencesDataSource = get(),
        )
    }

    viewModel {
        val appContext = androidContext()
        PlayerViewModel(
            videoRepository = get(),
            playbackManager = get<com.github.stm7128.hycohyco.player.NicoPlaybackManager>(),
            ngPreferencesDataSource = get(),
            libraryRepository = get(),
            playerPreferencesDataSource = get(),
            offlinePlaybackResolver = get(),
            offlineDownloadManager = get(),
            interactionRepository = get(),
            authRepository = getOrNull(),
            cloudLibraryRepository = getOrNull(),
            sleepTimerManager = getOrNull(),
            accountSessionTracker = getOrNull(),
            commentDraftStore = getOrNull() ?: com.github.stm7128.hycohyco.ui.player.CommentDraftStore(),
            onClearedSaveScope = getOrNull(org.koin.core.qualifier.named("applicationIoScope")),
            isWifiConnected = { NetworkHelper.isWifiConnected(appContext) },
            playbackQueueBridge = getOrNull(),
            playbackStatsRecorder = getOrNull(),
        )
    }

    viewModel {
        SearchViewModel(
            videoRepository = get(),
            libraryRepository = get(),
            cloudLibraryRepository = get(),
        )
    }

    viewModel {
        HomeViewModel(
            videoRepository = get(),
            authRepository = get(),
            cloudLibraryRepository = get(),
            themeRepository = get(),
            accountSessionTracker = getOrNull(),
            watchedTagPreferences = getOrNull(),
        )
    }

    viewModel {
        LibraryViewModel(
            libraryRepository = get(),
            offlineDownloadManager = get(),
            authRepository = get(),
            cloudLibraryRepository = get(),
            videoRepository = get(),
            accountSessionTracker = getOrNull(),
            syncWatchHistoryUseCase = getOrNull(),
        )
    }

    viewModel {
        SettingsWatchHistorySyncViewModel(
            syncUseCase = get(),
            settingsController = get(),
            progressStore = get(),
            accountSessionTracker = get(),
        )
    }

    viewModel {
        HomeTabEditorViewModel(
            themeRepository = get(),
        )
    }

    viewModel {
        SettingsCrashDiagnosticsViewModel(
            controller = get(),
        )
    }

    viewModel {
        SettingsDanmakuFontViewModel(
            preferences = get(),
            storage = get(),
            downloader = get(),
        )
    }

    viewModel {
        ShortsViewModel(
            videoRepository = get(),
            playbackManager = get<com.github.stm7128.hycohyco.player.NicoPlaybackManager>(),
            ngPreferencesDataSource = get(),
            playerPreferencesDataSource = get(),
            libraryRepository = get(),
            interactionRepository = get(),
            cloudLibraryRepository = getOrNull(),
            offlineDownloadManager = getOrNull(),
            authRepository = getOrNull(),
            accountSessionTracker = getOrNull(),
            commentDraftStore = getOrNull() ?: com.github.stm7128.hycohyco.ui.player.CommentDraftStore(),
            playbackQueueBridge = getOrNull(),
            playbackStatsRecorder = getOrNull(),
        )
    }

    viewModel {
        PlaybackStatsViewModel(
            store = get(),
            libraryRepository = get(),
            videoRepository = get(),
        )
    }
}
