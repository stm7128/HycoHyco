package com.github.stm7128.hycohyco.di

import com.github.stm7128.hycohyco.data.local.db.WatchHistorySyncStateDao
import com.github.stm7128.hycohyco.data.repository.WatchHistorySyncRepositoryImpl
import com.github.stm7128.hycohyco.data.sync.WatchHistoryAutoSyncCoordinator
import com.github.stm7128.hycohyco.data.sync.WorkManagerWatchHistorySyncScheduler
import com.github.stm7128.hycohyco.domain.repository.WatchHistorySyncRepository
import com.github.stm7128.hycohyco.domain.repository.WatchHistorySyncScheduler
import com.github.stm7128.hycohyco.domain.repository.WatchHistorySyncSettingsController
import com.github.stm7128.hycohyco.domain.usecase.SyncWatchHistoryUseCase
import com.github.stm7128.hycohyco.util.NetworkHelper
import org.koin.android.ext.koin.androidContext
import org.koin.core.qualifier.named
import org.koin.dsl.bind
import org.koin.dsl.module

/**
 * 視聴履歴同期（DAO・Repository・UseCase・WorkManager スケジューラ）の DI モジュール。
 */
val watchHistorySyncModule = module {
    single { WatchHistorySyncStateDao(dbHelper = get()) }
    single<WatchHistorySyncRepository> {
        val ctx = androidContext()
        WatchHistorySyncRepositoryImpl(
            apiClient = get(),
            syncStateDao = get(),
            libraryRepository = get(),
            accountSessionTracker = get(),
            rateLimitTracker = get(),
            isWifiConnected = { NetworkHelper.isWifiConnected(ctx) },
        )
    }
    single { SyncWatchHistoryUseCase(syncRepository = get()) }
    single<WatchHistorySyncScheduler> { WorkManagerWatchHistorySyncScheduler(context = androidContext()) }
    single {
        val ctx = androidContext()
        WatchHistoryAutoSyncCoordinator(
            authRepository = get(),
            syncRepository = get(),
            syncUseCase = get(),
            scheduler = get(),
            sessionTracker = get(),
            scope = get(named("applicationIoScope")),
            isWifiConnected = { NetworkHelper.isWifiConnected(ctx) },
        )
    } bind WatchHistorySyncSettingsController::class
}
