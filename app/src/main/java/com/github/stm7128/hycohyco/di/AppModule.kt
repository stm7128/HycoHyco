package com.github.stm7128.hycohyco.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import com.github.stm7128.hycohyco.data.api.GitHubReleaseApiClient
import com.github.stm7128.hycohyco.data.api.HycoHttpClientProvider
import com.github.stm7128.hycohyco.data.api.CloudRateLimitTracker
import com.github.stm7128.hycohyco.data.api.NicoAuthApiClient
import com.github.stm7128.hycohyco.data.backup.AutoBackupExecutor
import com.github.stm7128.hycohyco.data.backup.BackupManager
import com.github.stm7128.hycohyco.data.backup.WorkManagerAutoBackupScheduler
import com.github.stm7128.hycohyco.data.api.NicoCloudApiClient
import com.github.stm7128.hycohyco.data.api.NicoCloudHistoryApiClient
import com.github.stm7128.hycohyco.data.api.NicoCollectionPageApi
import com.github.stm7128.hycohyco.data.api.NicoCommentApiClient
import com.github.stm7128.hycohyco.data.api.NicoCommonsApiClient
import com.github.stm7128.hycohyco.data.api.NicoDicApiClient
import com.github.stm7128.hycohyco.data.api.NicoInteractionApiClient
import com.github.stm7128.hycohyco.data.api.NicoMylistMutationApiClient
import com.github.stm7128.hycohyco.data.api.NicoSearchApiClient
import com.github.stm7128.hycohyco.data.api.NicoRecommendApiClient
import com.github.stm7128.hycohyco.data.api.NicoShortsApiClient
import com.github.stm7128.hycohyco.data.api.NicoTagApiClient
import com.github.stm7128.hycohyco.data.api.NicoUserApiClient
import com.github.stm7128.hycohyco.data.api.NicoVideoApiClient
import com.github.stm7128.hycohyco.data.api.NicoWatchApiClient
import com.github.stm7128.hycohyco.data.download.OfflineDownloadManager
import com.github.stm7128.hycohyco.data.download.OfflineDownloader
import io.ktor.client.HttpClient
import okhttp3.OkHttpClient
import com.github.stm7128.hycohyco.data.local.AndroidKeystoreSessionCipher
import com.github.stm7128.hycohyco.data.local.AppUpdatePreferencesDataSource
import com.github.stm7128.hycohyco.data.local.AuthPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.AuthStoreMigration
import com.github.stm7128.hycohyco.data.local.AutoBackupPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.DanmakuFontDownloader
import com.github.stm7128.hycohyco.data.local.DanmakuFontPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.DanmakuFontStorage
import com.github.stm7128.hycohyco.data.local.NgPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.PlayerPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.SessionCipher
import com.github.stm7128.hycohyco.data.local.StorageCacheManager
import com.github.stm7128.hycohyco.data.local.ThemePreferencesDataSource
import com.github.stm7128.hycohyco.data.local.WatchedTagPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.db.DownloadDao
import com.github.stm7128.hycohyco.data.local.db.HycoDatabaseHelper
import com.github.stm7128.hycohyco.data.local.db.PlaybackStatsDao
import com.github.stm7128.hycohyco.data.repository.AppUpdateRepositoryImpl
import com.github.stm7128.hycohyco.data.repository.AuthRepositoryImpl
import com.github.stm7128.hycohyco.data.repository.CloudLibraryRepositoryImpl
import com.github.stm7128.hycohyco.data.repository.DownloadRepositoryImpl
import com.github.stm7128.hycohyco.data.repository.InteractionRepositoryImpl
import com.github.stm7128.hycohyco.data.repository.LibraryRepositoryImpl
import com.github.stm7128.hycohyco.data.repository.PlaybackStatsRecorder
import com.github.stm7128.hycohyco.data.repository.PlaybackStatsStoreImpl
import com.github.stm7128.hycohyco.data.repository.ThemeRepositoryImpl
import com.github.stm7128.hycohyco.data.repository.VideoRepositoryImpl
import com.github.stm7128.hycohyco.data.update.ApkInstallCoordinator
import com.github.stm7128.hycohyco.data.update.ApkUpdateDownloader
import com.github.stm7128.hycohyco.domain.repository.AppUpdateRepository
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryRepository
import com.github.stm7128.hycohyco.domain.repository.DownloadRepository
import com.github.stm7128.hycohyco.domain.repository.InteractionRepository
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import com.github.stm7128.hycohyco.domain.repository.PlaybackStatsStore
import com.github.stm7128.hycohyco.domain.repository.WatchHistoryLocalProgressStore
import com.github.stm7128.hycohyco.domain.repository.ThemeRepository
import com.github.stm7128.hycohyco.domain.repository.VideoRepository
import com.github.stm7128.hycohyco.domain.usecase.OfflinePlaybackResolver
import com.github.stm7128.hycohyco.player.NicoPlaybackManager
import com.github.stm7128.hycohyco.ui.common.AppUpdateController
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.binds
import org.koin.dsl.module

private const val PREFERENCES_NAME = "hycohyco_preferences"
private const val AUTH_PREFERENCES_NAME = "hycohyco_auth"

private val authSessionCipher: SessionCipher by lazy { AndroidKeystoreSessionCipher() }

/**
 * Context に紐づく一般設定用 DataStore デリゲート
 */
private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = PREFERENCES_NAME)

/**
 * Context に紐づく暗号化認証セッション専用 DataStore デリゲート（バックアップ除外対象）
 */
private val Context.authDataStore: DataStore<Preferences> by preferencesDataStore(
    name = AUTH_PREFERENCES_NAME,
    produceMigrations = { context ->
        listOf(AuthStoreMigration(context.dataStore, authSessionCipher))
    }
)

/**
 * アプリ全体の基本 DI モジュール
 */
val appModule = module {
    // DataStore
    single<DataStore<Preferences>> { androidContext().dataStore }

    // データソース
    single { ThemePreferencesDataSource(dataStore = get()) }
    single { NgPreferencesDataSource(dataStore = get()) }
    single { PlayerPreferencesDataSource(dataStore = get()) }
    single { AppUpdatePreferencesDataSource(dataStore = get()) }; single { WatchedTagPreferencesDataSource(dataStore = get()) }
    single { DanmakuFontPreferencesDataSource(dataStore = get()) }
    single { DanmakuFontStorage.createDefault(androidContext()) }
    single { DanmakuFontDownloader(httpClient = get(), storage = get(), preferences = get()) }
    single { com.github.stm7128.hycohyco.player.danmaku.DanmakuFontRegistry }
    single<SessionCipher> { authSessionCipher }
    single { AuthPreferencesDataSource(dataStore = androidContext().authDataStore, cipher = get()) }

    // ローカル SQLite DB
    single { HycoDatabaseHelper(context = androidContext()) }
    single { PlaybackStatsDao(dbHelper = get()) }
    single<PlaybackStatsStore> { PlaybackStatsStoreImpl(dao = get()) }
    single { PlaybackStatsRecorder(store = get(), scope = get(org.koin.core.qualifier.named("applicationIoScope"))) }

    // バックアップマネージャー・自動バックアップ
    single { BackupManager(dbHelper = get(), themePreferences = get(), playerPreferences = get(), ngPreferences = get(), libraryRepository = get(), watchedTagPreferences = getOrNull()) }
    single { AutoBackupPreferencesDataSource(dataStore = get()) }
    single { AutoBackupExecutor(context = androidContext(), preferences = get(), backupManager = get()) }
    single { WorkManagerAutoBackupScheduler(context = androidContext()) }

    // オフラインダウンロード DAO & リポジトリ
    single { DownloadDao(dbHelper = get()) }
    single<DownloadRepository> { DownloadRepositoryImpl(downloadDao = get()) }
    single { StorageCacheManager(context = androidContext(), downloadRepository = get()) }

    // 共通通信エンジン (OkHttpClient & Ktor HttpClient シングルトン)
    single<OkHttpClient> { HycoHttpClientProvider.sharedOkHttpClient }
    single<HttpClient> { HycoHttpClientProvider.sharedKtorClient }

    // オフラインダウンロードコア & マネージャー
    single {
        OfflineDownloader(
            context = androidContext(),
            watchApiClient = get(),
            commentApiClient = get(),
            authPreferencesDataSource = get(),
            okHttpClient = get()
        )
    }

    single {
        OfflineDownloadManager(
            context = androidContext(),
            downloadRepository = get(),
            offlineDownloader = get(),
            authPreferencesDataSource = get(),
            accountSessionTracker = get(),
        )
    }

    single { OfflinePlaybackResolver(downloadRepository = get()) }

    // ライブラリリポジトリ
    single {
        LibraryRepositoryImpl(dbHelper = get(), accountSessionTracker = get(), playbackStatsRecorder = get())
    } binds arrayOf(LibraryRepository::class, WatchHistoryLocalProgressStore::class)

    // リポジトリ
    single<ThemeRepository> { ThemeRepositoryImpl(preferencesDataSource = get()) }

    // API クライアント (共通 HttpClient を注入)
    single { NicoWatchApiClient(httpClient = get()) }
    single { NicoCommentApiClient(httpClient = get()) }
    single { NicoSearchApiClient(httpClient = get()) }
    single { NicoAuthApiClient(httpClient = get()) }
    single { CloudRateLimitTracker() }
    single { NicoCloudApiClient(httpClient = get(), rateLimitTracker = get()) }
    single { NicoCollectionPageApi(httpClient = get(), rateLimitTracker = get()) }
    single { NicoMylistMutationApiClient(httpClient = get()) }
    single { NicoCloudHistoryApiClient(httpClient = get()) }
    single { NicoUserApiClient(httpClient = get()) }
    single { NicoInteractionApiClient(httpClient = get()) }
    single { NicoRecommendApiClient(httpClient = get()) }
    single { NicoShortsApiClient(httpClient = get()) }
    single { NicoTagApiClient(httpClient = get()) }
    single { NicoDicApiClient(httpClient = get()) }
    single { NicoVideoApiClient(httpClient = get()) }
    single { NicoCommonsApiClient(httpClient = get()) }
    single { GitHubReleaseApiClient(httpClient = get()) }

    single { ApkUpdateDownloader(baseOkHttpClient = get()) }
    single { ApkInstallCoordinator() }
    single<AppUpdateRepository> { AppUpdateRepositoryImpl(apiClient = get()) }
    single {
        AppUpdateController(
            appUpdateRepository = get(),
            appUpdatePreferences = get(),
            apkUpdateDownloader = get(),
            apkInstallCoordinator = get(),
        )
    }

    single { com.github.stm7128.hycohyco.domain.session.AccountSessionTracker() }
    single { com.github.stm7128.hycohyco.ui.player.CommentDraftStore() }
    single<com.github.stm7128.hycohyco.data.diagnostics.CrashDiagnosticsStore> {
        com.github.stm7128.hycohyco.data.diagnostics.CrashDiagnosticsRuntime.getOrCreateStore(androidContext())
    }
    single {
        com.github.stm7128.hycohyco.data.diagnostics.CrashDiagnosticsController(
            store = get(),
            scope = get(org.koin.core.qualifier.named("applicationIoScope")),
        )
    }

    single<InteractionRepository> {
        InteractionRepositoryImpl(
            interactionApiClient = get(),
            authPreferencesDataSource = get(),
            sessionTracker = get(),
        )
    }

    single<AuthRepository> {
        AuthRepositoryImpl(
            authApiClient = get(),
            authPreferencesDataSource = get(),
            sessionTracker = get(),
        )
    }

    single<CloudLibraryRepository> {
        CloudLibraryRepositoryImpl(
            cloudApiClient = get(),
            userApiClient = get(),
            authPreferencesDataSource = get(),
            cloudHistoryApiClient = get(),
            mylistMutationApiClient = get(),
            sessionTracker = get(),
            collectionPageApi = get(),
        )
    }

    // 動画リポジトリ
    single<VideoRepository> {
        VideoRepositoryImpl(
            apiClient = get(),
            commentApiClient = get(),
            searchApiClient = get(),
            authPreferencesDataSource = get(),
            recommendApiClient = get(),
            shortsApiClient = get(),
            tagApiClient = get(),
            dicApiClient = get(),
            videoApiClient = get(),
            commonsApiClient = get(),
            sessionTracker = get(),
        )
    }

    // 再生状態スナップショット・再生マネージャー・コマンドディスパッチャ
    single { com.github.stm7128.hycohyco.player.PlaybackSnapshotStore() }

    single {
        NicoPlaybackManager(
            context = androidContext(),
            snapshotStore = get(),
            playbackStatsRecorder = get(),
        )
    }

    single {
        com.github.stm7128.hycohyco.player.PlaybackCommandDispatcher(
            context = androidContext(),
            playbackManager = get(),
            snapshotStore = get(),
        )
    }

    // 終了時など ViewModel スコープ破棄後のベストエフォート永続化に使うアプリ寿命 IO スコープ
    single(org.koin.core.qualifier.named("applicationIoScope")) {
        kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO
        )
    }

    // スリープタイマー（プロセス寿命 single。循環依存回避のため生成後に playbackManager へ双方向接続）
    single {
        val manager: NicoPlaybackManager = get()
        val timer = com.github.stm7128.hycohyco.player.SleepTimerManager(playbackManager = manager)
        manager.sleepTimerManager = timer
        timer
    }
}
