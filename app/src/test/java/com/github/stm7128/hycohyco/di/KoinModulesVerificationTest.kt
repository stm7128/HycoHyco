package com.github.stm7128.hycohyco.di

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.github.stm7128.hycohyco.data.api.*
import com.github.stm7128.hycohyco.data.diagnostics.CrashDiagnosticsStore
import com.github.stm7128.hycohyco.data.local.*
import com.github.stm7128.hycohyco.data.local.db.*
import com.github.stm7128.hycohyco.data.repository.LibraryLocalDataSource
import com.github.stm7128.hycohyco.data.repository.LibraryRepositoryImpl
import com.github.stm7128.hycohyco.data.sync.WatchHistoryAutoSyncCoordinator
import com.github.stm7128.hycohyco.data.update.*
import com.github.stm7128.hycohyco.domain.model.*
import com.github.stm7128.hycohyco.domain.repository.*
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import com.github.stm7128.hycohyco.domain.usecase.*
import com.github.stm7128.hycohyco.player.*
import com.github.stm7128.hycohyco.ui.MainViewModel
import com.github.stm7128.hycohyco.ui.common.AppUpdateController
import com.github.stm7128.hycohyco.ui.home.HomeViewModel
import com.github.stm7128.hycohyco.ui.library.LibraryViewModel
import com.github.stm7128.hycohyco.ui.player.CommentDraftStore
import com.github.stm7128.hycohyco.ui.player.PlayerViewModel
import com.github.stm7128.hycohyco.ui.search.SearchViewModel
import com.github.stm7128.hycohyco.ui.settings.HomeTabEditorViewModel
import com.github.stm7128.hycohyco.ui.settings.SettingsCrashDiagnosticsViewModel
import com.github.stm7128.hycohyco.ui.settings.SettingsWatchHistorySyncViewModel
import com.github.stm7128.hycohyco.ui.shorts.ShortsViewModel
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import java.lang.reflect.Proxy
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.*
import okhttp3.OkHttpClient
import org.junit.*
import org.junit.Assert.*
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.core.annotation.KoinInternalApi
import org.koin.core.definition.BeanDefinition
import org.koin.core.definition.Kind
import org.koin.core.error.InstanceCreationException
import org.koin.core.error.NoDefinitionFoundException
import org.koin.core.qualifier.named
import org.koin.dsl.binds
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import org.koin.test.verify.verify

/**
 * HycoHyco 本番 Koin モジュール構成の静的メタデータ検査・JVM 独立コンテナ解決検証・負のテスト。
 *
 * 注意: 本番モジュールはラムダ DSL (`single { ... }` / `viewModel { ... }`) のため、
 * Koin の `verify()` はラムダ内部の `get()` 呼び出しを完全には検出できない。
 * そのためメタデータ検査・独立コンテナ実解決・AndroidTest (`KoinGraphAndroidTest`) を併用する。
 */
@OptIn(ExperimentalCoroutinesApi::class, KoinInternalApi::class, KoinExperimentalAPI::class)
class KoinModulesVerificationTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() { Dispatchers.setMain(testDispatcher) }

    @After
    fun tearDown() { Dispatchers.resetMain() }

    @Test
    fun `playbackModuleはKoin標準verifyに合格し全本番モジュールが必須定義と寿命と副バインドを保持する`() {
        playbackModule.verify()

        val allModules = listOf(appModule, playbackModule, viewModelModule, watchHistorySyncModule)
        val defs = allModules.flatMap { it.mappings.values }.map { it.beanDefinition }.distinct()

        fun requireDef(type: kotlin.reflect.KClass<*>, kind: Kind, qualifierName: String? = null): BeanDefinition<*> {
            val match = defs.filter { it.primaryType == type && it.qualifier?.value == qualifierName }
            assertEquals("定義がちょうど1件必要: $type (qualifier=$qualifierName)", 1, match.size)
            assertEquals("寿命(Kind)不一致: $type", kind, match.single().kind)
            return match.single()
        }

        listOf(
            AccountSessionTracker::class, PlaybackQueueBridge::class, PlaybackSnapshotStore::class,
            CommentDraftStore::class, NicoPlaybackManager::class, PlaybackCommandDispatcher::class,
            SleepTimerManager::class, HycoDatabaseHelper::class, DownloadDao::class,
            WatchHistorySyncStateDao::class, OfflinePlaybackResolver::class, SyncWatchHistoryUseCase::class,
            ThemeRepository::class, AuthRepository::class, CloudLibraryRepository::class,
            DownloadRepository::class, InteractionRepository::class, VideoRepository::class,
            AppUpdateRepository::class, WatchHistorySyncRepository::class, WatchHistorySyncScheduler::class,
            SessionCipher::class, CrashDiagnosticsStore::class,
        ).forEach { requireDef(it, Kind.Singleton) }

        requireDef(CoroutineScope::class, Kind.Singleton, qualifierName = "applicationIoScope")

        val libraryDef = requireDef(LibraryRepositoryImpl::class, Kind.Singleton)
        assertTrue(LibraryRepository::class in libraryDef.secondaryTypes)
        assertTrue(WatchHistoryLocalProgressStore::class in libraryDef.secondaryTypes)

        val autoSyncDef = requireDef(WatchHistoryAutoSyncCoordinator::class, Kind.Singleton)
        assertTrue(WatchHistorySyncSettingsController::class in autoSyncDef.secondaryTypes)

        listOf(
            MainViewModel::class, PlayerViewModel::class, SearchViewModel::class, HomeViewModel::class,
            LibraryViewModel::class, SettingsWatchHistorySyncViewModel::class,
            HomeTabEditorViewModel::class, SettingsCrashDiagnosticsViewModel::class, ShortsViewModel::class,
        ).forEach { requireDef(it, Kind.Factory) }
    }

    @Test
    fun `独立コンテナで本番ラムダ定義の純Kotlin依存グラフと共有同一性と分離が成立する`() {
        val httpClients = mutableListOf<HttpClient>()
        val ioScopes = mutableListOf<CoroutineScope>()
        val fakeStore = InMemoryPrefsStore()

        fun createIsolatedContainer() = koinApplication {
            allowOverride(true)
            modules(
                appModule, playbackModule, viewModelModule, watchHistorySyncModule,
                module {
                    val fakeHttp = HttpClient(MockEngine { respond("{}", HttpStatusCode.OK) }).also(httpClients::add)
                    val fakeScope = CoroutineScope(SupervisorJob() + testDispatcher).also(ioScopes::add)
                    single<DataStore<Preferences>> { fakeStore }
                    single<SessionCipher> { unusedProxy() }
                    single { AuthPreferencesDataSource(dataStore = fakeStore, cipher = get()) }
                    single<OkHttpClient> { OkHttpClient() }
                    single<HttpClient> { fakeHttp }
                    single<DownloadRepository> { unusedProxy() }
                    single { LibraryRepositoryImpl.createForTesting(EmptyLibraryLocalDataSource(), get()) } binds
                        arrayOf(LibraryRepository::class, WatchHistoryLocalProgressStore::class)
                    single<WatchHistorySyncRepository> { FakeSyncRepo() }
                    single<WatchHistorySyncScheduler> { unusedProxy() }
                    single<WatchHistorySyncSettingsController> { unusedProxy() }
                    single<CrashDiagnosticsStore> { fakeCrashStore() }
                    single(named("applicationIoScope")) { fakeScope }
                },
            )
        }

        val app1 = createIsolatedContainer()
        val bridge1: PlaybackQueueBridge
        val tracker1: AccountSessionTracker
        val snapshot1: PlaybackSnapshotStore
        try {
            val k1 = app1.koin

            listOf(
                ThemePreferencesDataSource::class, NgPreferencesDataSource::class,
                PlayerPreferencesDataSource::class, AppUpdatePreferencesDataSource::class,
                CloudRateLimitTracker::class, NicoWatchApiClient::class, NicoCommentApiClient::class,
                NicoSearchApiClient::class, NicoAuthApiClient::class, NicoCloudApiClient::class,
                NicoCollectionPageApi::class, NicoMylistMutationApiClient::class,
                NicoCloudHistoryApiClient::class, NicoUserApiClient::class,
                NicoInteractionApiClient::class, NicoRecommendApiClient::class,
                NicoShortsApiClient::class, NicoTagApiClient::class, NicoDicApiClient::class,
                NicoVideoApiClient::class, NicoCommonsApiClient::class, GitHubReleaseApiClient::class,
                ApkUpdateDownloader::class, ApkInstallCoordinator::class, AppUpdateRepository::class,
                AppUpdateController::class, OfflinePlaybackResolver::class,
                ThemeRepository::class, AuthRepository::class, InteractionRepository::class,
                CloudLibraryRepository::class, VideoRepository::class, SyncWatchHistoryUseCase::class,
            ).forEach { k1.get<Any>(clazz = it) }

            bridge1 = k1.get()
            tracker1 = k1.get()
            snapshot1 = k1.get()
            assertSame(tracker1, k1.get<AccountSessionTracker>())
            assertSame(bridge1, k1.get<PlaybackQueueBridge>())
            assertSame(snapshot1, k1.get<PlaybackSnapshotStore>())
            assertSame(k1.get<CommentDraftStore>(), k1.get<CommentDraftStore>())
            assertSame(k1.get<LibraryRepository>(), k1.get<WatchHistoryLocalProgressStore>())

            // Factory 定義は都度別インスタンスを返す（画面上の共有寿命は Android ViewModelStore が管理）
            val vmStore = ViewModelStore()
            try {
                val vmTypes = listOf(
                    MainViewModel::class, SearchViewModel::class, HomeViewModel::class,
                    HomeTabEditorViewModel::class, SettingsCrashDiagnosticsViewModel::class,
                    SettingsWatchHistorySyncViewModel::class,
                )
                val firstFactory = object : ViewModelProvider.Factory {
                    override fun <T : ViewModel> create(modelClass: Class<T>): T = k1.get(clazz = modelClass.kotlin)
                }
                val provider = ViewModelProvider(vmStore, firstFactory)
                vmTypes.forEach { vmClass ->
                    val vmInStore = provider[vmClass.java]
                    val freshVm = k1.get<ViewModel>(clazz = vmClass)
                    try {
                        assertNotSame("Factory 定義は都度別インスタンス: $vmClass", vmInStore, freshVm)
                    } finally {
                        ViewModelStore().apply {
                            val clearFactory = object : ViewModelProvider.Factory {
                                @Suppress("UNCHECKED_CAST")
                                override fun <T : ViewModel> create(modelClass: Class<T>): T = freshVm as T
                            }
                            ViewModelProvider(this, clearFactory)[vmClass.java]
                            clear()
                        }
                    }
                }
            } finally {
                vmStore.clear()
            }
        } finally {
            app1.close()
        }

        // 前コンテナを閉じた後に再起動すると、全共有シングルトンが新規インスタンスへ分離される
        val app2 = createIsolatedContainer()
        try {
            val k2 = app2.koin
            assertNotSame(bridge1, k2.get<PlaybackQueueBridge>())
            assertNotSame(tracker1, k2.get<AccountSessionTracker>())
            assertNotSame(snapshot1, k2.get<PlaybackSnapshotStore>())
        } finally {
            app2.close()
            ioScopes.forEach { it.cancel() }
            httpClients.forEach { it.close() }
        }
    }

    @Test
    fun `負のテスト_依存定義やqualifierが欠落すると解決時にNoDefinitionFoundExceptionを送出する`() {
        val brokenModule = module {
            single { SyncWatchHistoryUseCase(syncRepository = get()) }
            single { get<CoroutineScope>(named("missingScope")) }
        }
        val app = koinApplication { modules(brokenModule) }
        try {
            try {
                app.koin.get<SyncWatchHistoryUseCase>()
                fail("依存欠落で失敗する必要があります")
            } catch (e: InstanceCreationException) {
                assertTrue("原因は NoDefinitionFoundException のはず: ${e.cause}", e.cause is NoDefinitionFoundException)
            }
            try {
                app.koin.get<CoroutineScope>()
                fail("qualifier 欠落で失敗する必要があります")
            } catch (e: InstanceCreationException) {
                assertTrue("原因は NoDefinitionFoundException のはず: ${e.cause}", e.cause is NoDefinitionFoundException)
            } catch (_: NoDefinitionFoundException) { }
        } finally {
            app.close()
        }
    }

    private class EmptyLibraryLocalDataSource : LibraryLocalDataSource {
        override fun getAllWatchHistory(): List<WatchHistoryItem> = emptyList()
        override fun getLastPosition(videoId: String) = 0L
        override fun insertOrUpdateWatchProgress(item: WatchHistoryItem) = Unit
        override fun deleteWatchHistory(videoId: String) = Unit
        override fun deleteWatchHistories(videoIds: Collection<String>) = 0
        override fun clearWatchHistory() = Unit
        override fun getAllPlaylists(): List<LocalPlaylist> = emptyList()
        override fun insertPlaylist(playlist: LocalPlaylist) = Unit; override fun deletePlaylist(playlistId: String) = Unit
        override fun deletePlaylists(playlistIds: Collection<String>) = 0; override fun renamePlaylist(playlistId: String, title: String) = Unit
        override fun reorderPlaylistItems(playlistId: String, orderedVideoIds: List<String>) = Unit
        override fun getPlaylistVideos(playlistId: String): List<PlaylistVideoItem> = emptyList()
        override fun appendOrUpdatePlaylistItem(playlistId: String, videoId: String, title: String, thumbnailUrl: String, durationMs: Long, ownerName: String, viewCounter: Int, commentCounter: Int, likeCounter: Int, mylistCounter: Int) = PlaylistVideoItem(playlistId, videoId, title, thumbnailUrl, durationMs, 0, 0L)
        override fun deletePlaylistItem(playlistId: String, videoId: String) = Unit; override fun deletePlaylistItemsAndNormalize(playlistId: String, videoIds: Collection<String>) = 0
        override fun getAllSearchHistory(): List<SearchHistoryItem> = emptyList(); override fun insertOrUpdateSearch(keyword: String) = Unit
        override fun togglePinSearch(keyword: String) = Unit; override fun deleteSearch(keyword: String) = Unit; override fun clearSearchHistory() = Unit
    }

    private class InMemoryPrefsStore : DataStore<Preferences> {
        private val flow = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = flow
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
            transform(flow.value).also { flow.value = it }
    }

    private class FakeSyncRepo : WatchHistorySyncRepository {
        override val syncProgress = MutableStateFlow(WatchHistorySyncProgress())
        override fun observeSyncState(accountId: Long): Flow<WatchHistorySyncState> = emptyFlow()
        override suspend fun getSyncState(accountId: Long) = WatchHistorySyncState(accountId)
        override suspend fun sync(trigger: WatchHistorySyncTrigger, fullReimport: Boolean, expectedSession: SessionRequestGuard?) =
            WatchHistorySyncSummary(WatchHistorySyncStatus.SUCCESS)
        override suspend fun cancelActiveSync() = Unit
        override suspend fun updateSyncSettings(accountId: Long, interval: WatchHistorySyncInterval, wifiOnly: Boolean) = Unit
    }
}

private inline fun <reified T> unusedProxy(): T = T::class.java.let { type ->
    type.cast(Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, _, _ ->
        error("JVM DI 検証中に境界メソッドは呼ばれない想定")
    })!!
}

private fun fakeCrashStore(): CrashDiagnosticsStore {
    val type = CrashDiagnosticsStore::class.java
    return type.cast(Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, m, _ ->
            val m1 = "currentGeneration"; val m2 = "isEnabled"; val m3 = "readRecord"
            when (m.name) { m1 -> 0L; m2 -> false; m3 -> com.github.stm7128.hycohyco.data.diagnostics.CrashRecordReadResult.Empty; "getAppVersion" -> "1.12.0"; "getApiLevel" -> 34; else -> Result.success(Unit) }
    })!!
}
