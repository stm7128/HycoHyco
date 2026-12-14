package com.github.stm7128.hycohyco.ui.library

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.github.stm7128.hycohyco.data.api.NicoApiException
import com.github.stm7128.hycohyco.data.api.NicoCloudApiClient
import com.github.stm7128.hycohyco.data.api.NicoCloudHistoryApiClient
import com.github.stm7128.hycohyco.data.api.NicoMylistMutationApiClient
import com.github.stm7128.hycohyco.data.api.NicoUserApiClient
import com.github.stm7128.hycohyco.data.local.AuthPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.SessionCipher
import com.github.stm7128.hycohyco.data.repository.CloudLibraryRepositoryImpl
import com.github.stm7128.hycohyco.domain.model.CloudHistoryPage
import com.github.stm7128.hycohyco.domain.model.CloudLikeHistoryItem
import com.github.stm7128.hycohyco.domain.model.CloudMylist
import com.github.stm7128.hycohyco.domain.model.CloudWatchHistoryItem
import com.github.stm7128.hycohyco.domain.model.LocalPlaylist
import com.github.stm7128.hycohyco.domain.model.NicoruHistoryItem
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.VideoCollectionTarget
import com.github.stm7128.hycohyco.domain.model.VideoSortOrder
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryMutationEvent
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryMutationTarget
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryRepository
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.io.IOException
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M68-F7a（F7-21 / F7-22 / F7-23）回帰テスト:
 * - 別画面での「あとで見る」「マイリスト」追加イベントによるキャッシュ無効化と現在タブ即時再取得
 * - 履歴・マイリストの 401/403/IOException 抑止と 429 クールダウン分離・追加読込成功時の非解除
 * - dirtyCloudScopes / dirtyCloudMylists のキャンセル時保持（onSuccess のみ解除）
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryCloudReloadEdgeTest {

    @Test
    fun `F7-21a_別画面のあとで見る追加通知で別タブ滞在中もdirty化され復帰時に1回だけ再取得する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val repo = FakeEdgeRepo().apply {
            watchLaterResults += Result.success(listOf(summary("sm1")))
            watchLaterResults += Result.success(listOf(summary("sm1"), summary("sm2")))
        }
        val vm = createViewModel(scope, repo)

        vm.selectSubTab(LibrarySubTab.MYLIST)
        vm.selectMylistSubTab(MylistSubTab.WATCH_LATER)
        assertEquals(1, repo.watchLaterFetchCalls)
        assertEquals(listOf("sm1"), vm.uiState.value.watchLaterVideos.map { it.contentId })

        // 別タブ（履歴）へ移動中に、同一セッションから「あとで見る」追加完了通知を受信
        vm.selectSubTab(LibrarySubTab.HISTORY)
        repo.mutations.emit(CloudLibraryMutationEvent(CloudLibraryMutationTarget.WATCH_LATER, sessionGeneration = vm.uiState.value.sessionGeneration))
        assertTrue(LibrarySelectionScope.WATCH_LATER in vm.uiState.value.dirtyCloudScopes)
        assertEquals(1, repo.watchLaterFetchCalls) // 非表示中は即通信しない

        // マイリスト／あとで見るへ戻ると 1 回だけ再取得して sm2 が反映される
        vm.selectSubTab(LibrarySubTab.MYLIST)
        assertEquals(2, repo.watchLaterFetchCalls)
        assertFalse(LibrarySelectionScope.WATCH_LATER in vm.uiState.value.dirtyCloudScopes)
        assertEquals(listOf("sm1", "sm2"), vm.uiState.value.watchLaterVideos.map { it.contentId })

        // 旧世代イベントは即座に無視される（F7-21 セッション分離）
        repo.mutations.emit(CloudLibraryMutationEvent(CloudLibraryMutationTarget.WATCH_LATER, sessionGeneration = 999L))
        assertEquals(2, repo.watchLaterFetchCalls)
        assertFalse(LibrarySelectionScope.WATCH_LATER in vm.uiState.value.dirtyCloudScopes)
    }

    @Test
    fun `F7-21b_公式マイリスト詳細表示中の追加通知で即再取得され一覧表示中も再取得される`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val mylist = CloudMylist(10L, "仕事用", itemsCount = 1)
        val repo = FakeEdgeRepo().apply {
            mylistsResults += Result.success(listOf(mylist))
            mylistsResults += Result.success(listOf(mylist.copy(itemsCount = 2)))
            mylistDetailResults += Result.success(listOf(summary("sm1")))
            mylistDetailResults += Result.success(listOf(summary("sm1"), summary("sm2")))
        }
        val vm = createViewModel(scope, repo)

        vm.selectSubTab(LibrarySubTab.MYLIST)
        vm.selectMylistSubTab(MylistSubTab.CLOUD_MYLIST)
        assertEquals(1, repo.mylistsFetchCalls)

        vm.openCloudMylist(mylist)
        assertEquals(1, repo.mylistDetailFetchCalls)
        assertEquals(listOf("sm1"), vm.uiState.value.activeCloudMylistVideos.map { it.contentId })

        repo.mutations.emit(CloudLibraryMutationEvent(CloudLibraryMutationTarget.MYLIST, mylistId = 10L, sessionGeneration = vm.uiState.value.sessionGeneration))
        assertEquals(2, repo.mylistDetailFetchCalls)
        assertEquals(listOf("sm1", "sm2"), vm.uiState.value.activeCloudMylistVideos.map { it.contentId })
        assertTrue(vm.uiState.value.dirtyCloudMylists)

        vm.closeCloudMylist()
        assertEquals(2, repo.mylistsFetchCalls)
        assertFalse(vm.uiState.value.dirtyCloudMylists)
        assertEquals(2, vm.uiState.value.cloudMylists.first().itemsCount)
    }

    @Test
    fun `F7-21c_CloudLibraryRepositoryImplはあとで見る・マイリスト追加成功時のみ変更イベントを発行する`() = runBlocking {
        var nextStatus = 200
        val client = HttpClient(OkHttp) {
            engine {
                addInterceptor { chain ->
                    val json = """{"meta":{"status":$nextStatus}}"""
                    Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                        .code(nextStatus).message(if (nextStatus == 200) "OK" else "Error")
                        .body(json.toResponseBody("application/json".toMediaType())).build()
                }
            }
        }
        client.use { http ->
            val store = object : DataStore<Preferences> {
                private val flow = MutableStateFlow(emptyPreferences())
                override val data = flow
                override suspend fun updateData(transform: suspend (Preferences) -> Preferences) = transform(flow.value).also { flow.value = it }
            }
            val auth = AuthPreferencesDataSource(
                store,
                object : SessionCipher {
                    override fun encrypt(session: UserSession) = "${session.userId}|${session.userSessionCookie}"
                    override fun decrypt(encoded: String) = UserSession(userId = 1L, userSessionCookie = "user_session=ok")
                },
            ).apply { saveSession(UserSession(userId = 1L, userSessionCookie = "user_session=ok")) }
            val repo = CloudLibraryRepositoryImpl(
                NicoCloudApiClient(http), NicoUserApiClient(http), auth,
                NicoCloudHistoryApiClient(http), NicoMylistMutationApiClient(http),
            )
            val guard = SessionRequestGuard(userId = 1L, sessionCookie = "user_session=ok", generation = 7L)
            val events = mutableListOf<CloudLibraryMutationEvent>()
            val collector = launch(UnconfinedTestDispatcher()) { repo.cloudMutations.collect { events += it } }

            assertTrue(repo.addWatchLater("sm10", expectedSession = guard).isSuccess)
            assertTrue(repo.addMylistItem(42L, "sm10", expectedSession = guard).isSuccess)
            nextStatus = 500
            assertTrue(repo.addWatchLater("sm11", expectedSession = guard).isFailure)
            assertEquals(
                listOf(
                    CloudLibraryMutationEvent(CloudLibraryMutationTarget.WATCH_LATER, null, 7L),
                    CloudLibraryMutationEvent(CloudLibraryMutationTarget.MYLIST, 42L, 7L),
                ),
                events,
            )
            collector.cancel()
        }
    }

    @Test
    fun `F7-22_401とIOExceptionは自動ページングも抑止しappend成功で解除せず429はクールダウンのみ適用する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val repo = FakeEdgeRepo().apply {
            watchResults += Result.success(CloudHistoryPage(listOf(watchItem("sm1")), nextCursor = "c2"))
            watchResults += Result.failure(NicoApiException(401, "unauthorized"))
            watchResults += Result.success(CloudHistoryPage(listOf(watchItem("sm1"), watchItem("sm2")), nextCursor = "c2"))
            watchResults += Result.success(CloudHistoryPage(listOf(watchItem("sm3")), nextCursor = "c3"))
            watchResults += Result.failure(NicoApiException(429, "rate limit", retryAfterSeconds = 30L))
            likeResults += Result.success(CloudHistoryPage(listOf(likeItem("sm10")), hasNext = true))
            likeResults += Result.failure(IOException("timeout"))
        }
        val vm = createViewModel(scope, repo)

        vm.selectSubTab(LibrarySubTab.HISTORY)
        vm.selectHistorySubTab(HistorySubTab.CLOUD_WATCH)
        // 追加ページング (reset=false) で 401 -> suppressedAutoReloadScopes へ入り自動ページングも抑止
        vm.loadCloudWatchHistory(reset = false)
        assertTrue(LibrarySelectionScope.CLOUD_WATCH_HISTORY in vm.uiState.value.suppressedAutoReloadScopes)
        assertFalse(isCloudScopeAutoLoadAllowed(vm.uiState.value, LibrarySelectionScope.CLOUD_WATCH_HISTORY, Long.MAX_VALUE))

        // 手動再読込 (reset=true) 成功で抑止解除、次に append 成功時も suppression/rateLimit は保持確認
        vm.loadCloudWatchHistory(reset = true)
        assertFalse(LibrarySelectionScope.CLOUD_WATCH_HISTORY in vm.uiState.value.suppressedAutoReloadScopes)
        vm.updateUiState { it.copy(cloudRateLimitUntilMs = it.cloudRateLimitUntilMs + (LibrarySelectionScope.CLOUD_WATCH_HISTORY to 50_000L)) }
        vm.loadCloudWatchHistory(reset = false)
        assertEquals(50_000L, vm.uiState.value.cloudRateLimitUntilMs[LibrarySelectionScope.CLOUD_WATCH_HISTORY])

        // 429 失敗は suppressedAutoReloadScopes へ入らず、設定時刻到達で再許可される
        vm.loadCloudWatchHistory(reset = true)
        val untilMs = vm.uiState.value.cloudRateLimitUntilMs[LibrarySelectionScope.CLOUD_WATCH_HISTORY]!!
        assertFalse(LibrarySelectionScope.CLOUD_WATCH_HISTORY in vm.uiState.value.suppressedAutoReloadScopes)
        assertFalse(isCloudScopeAutoLoadAllowed(vm.uiState.value, LibrarySelectionScope.CLOUD_WATCH_HISTORY, untilMs - 1L))
        assertTrue(isCloudScopeAutoLoadAllowed(vm.uiState.value, LibrarySelectionScope.CLOUD_WATCH_HISTORY, untilMs))

        // いいね！履歴でも IOException 追加読込失敗が自動ページングを抑止する
        vm.selectHistorySubTab(HistorySubTab.CLOUD_LIKE)
        vm.loadCloudLikeHistory(reset = false)
        assertTrue(LibrarySelectionScope.CLOUD_LIKE_HISTORY in vm.uiState.value.suppressedAutoReloadScopes)
        assertFalse(isCloudScopeAutoLoadAllowed(vm.uiState.value, LibrarySelectionScope.CLOUD_LIKE_HISTORY, Long.MAX_VALUE))
    }

    @Test
    fun `F7-23_再取得キャンセル時はdirtyCloudScopesとdirtyCloudMylistsが維持され成功時のみ解除される`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val gate1 = CompletableDeferred<Result<CloudHistoryPage<CloudWatchHistoryItem>>>()
        val gate2 = CompletableDeferred<Result<List<CloudMylist>>>()
        val repo = FakeEdgeRepo().apply {
            watchGate = gate1
            mylistsGate = gate2
        }
        val vm = createViewModel(scope, repo)

        vm.updateUiState {
            it.copy(
                selectedSubTab = LibrarySubTab.HISTORY,
                selectedHistorySubTab = HistorySubTab.CLOUD_WATCH,
                dirtyCloudScopes = setOf(LibrarySelectionScope.CLOUD_WATCH_HISTORY),
                dirtyCloudMylists = true,
            )
        }
        vm.loadCloudWatchHistory(reset = true)
        assertTrue(LibrarySelectionScope.CLOUD_WATCH_HISTORY in vm.uiState.value.dirtyCloudScopes)
        vm.selectHistorySubTab(HistorySubTab.LOCAL) // キャンセル発動
        assertTrue(LibrarySelectionScope.CLOUD_WATCH_HISTORY in vm.uiState.value.dirtyCloudScopes)

        vm.selectSubTab(LibrarySubTab.MYLIST)
        vm.selectMylistSubTab(MylistSubTab.CLOUD_MYLIST)
        assertTrue(vm.uiState.value.dirtyCloudMylists) // 読込中も維持
        vm.selectMylistSubTab(MylistSubTab.LOCAL) // キャンセル発動
        assertTrue(vm.uiState.value.dirtyCloudMylists)

        // 成功時のみ解除される
        repo.mylistsGate = null
        repo.mylistsResults += Result.success(emptyList())
        vm.selectMylistSubTab(MylistSubTab.CLOUD_MYLIST)
        assertFalse(vm.uiState.value.dirtyCloudMylists)
    }

    private fun createViewModel(scope: CoroutineScope, cloudRepo: CloudLibraryRepository): LibraryViewModel {
        val auth = object : AuthRepository by edgeUnusedProxy() {
            override val userSession: Flow<UserSession> = MutableStateFlow(UserSession(userId = 1L, nickname = "A", userSessionCookie = "user_session=A"))
        }
        val local = object : LibraryRepository by edgeUnusedProxy() {
            override fun getWatchHistory(): Flow<List<WatchHistoryItem>> = emptyFlow()
            override fun getPlaylists(): Flow<List<LocalPlaylist>> = emptyFlow()
        }
        return LibraryViewModel(local, authRepository = auth, cloudLibraryRepository = cloudRepo, accountSessionTracker = AccountSessionTracker(auth, scope), requestScope = scope)
    }

    private class FakeEdgeRepo : CloudLibraryRepository by edgeUnusedProxy() {
        val mutations = MutableSharedFlow<CloudLibraryMutationEvent>(extraBufferCapacity = 16)
        override val cloudMutations: Flow<CloudLibraryMutationEvent> = mutations
        var watchLaterFetchCalls = 0
        var mylistsFetchCalls = 0
        var mylistDetailFetchCalls = 0
        val watchLaterResults = ArrayDeque<Result<List<VideoSummary>>>()
        val mylistsResults = ArrayDeque<Result<List<CloudMylist>>>()
        val mylistDetailResults = ArrayDeque<Result<List<VideoSummary>>>()
        val watchResults = ArrayDeque<Result<CloudHistoryPage<CloudWatchHistoryItem>>>()
        val likeResults = ArrayDeque<Result<CloudHistoryPage<CloudLikeHistoryItem>>>()
        var watchGate: CompletableDeferred<Result<CloudHistoryPage<CloudWatchHistoryItem>>>? = null
        var mylistsGate: CompletableDeferred<Result<List<CloudMylist>>>? = null

        override suspend fun getVideoCollection(target: VideoCollectionTarget, sortOrder: VideoSortOrder?, expectedSession: SessionRequestGuard?) = when (target) {
            VideoCollectionTarget.WatchLater -> run { watchLaterFetchCalls++; (watchLaterResults.removeFirstOrNull() ?: Result.success(emptyList())).map { testWatchLaterCollection(it) } }
            is VideoCollectionTarget.Mylist -> run { mylistDetailFetchCalls++; (mylistDetailResults.removeFirstOrNull() ?: Result.success(emptyList())).map { testMylistCollection(target.mylistId, it) } }
            is VideoCollectionTarget.Series -> Result.success(testSeriesCollection(target.seriesId))
        }
        override suspend fun getMylists(expectedSession: SessionRequestGuard?) = run { mylistsFetchCalls++; mylistsGate?.await() ?: mylistsResults.removeFirstOrNull() ?: Result.success(emptyList()) }
        override suspend fun getCloudWatchHistory(cursor: String?, expectedSession: SessionRequestGuard?) = watchGate?.await() ?: watchResults.removeFirstOrNull() ?: Result.success(CloudHistoryPage(emptyList()))
        override suspend fun getCloudLikeHistory(page: Int, expectedSession: SessionRequestGuard?) = likeResults.removeFirstOrNull() ?: Result.success(CloudHistoryPage(emptyList()))
    }

    private fun summary(id: String) = VideoSummary(id, id, 0, 0, 0, 0, 60, "", "")
    private fun watchItem(id: String) = CloudWatchHistoryItem(id, "2026-01-01T00:00:00Z", 0, summary(id))
    private fun likeItem(id: String) = CloudLikeHistoryItem("2026-01-01T00:00:00Z", null, summary(id))
}

private inline fun <reified T> edgeUnusedProxy(): T = T::class.java.let { t ->
    t.cast(Proxy.newProxyInstance(t.classLoader, arrayOf(t)) { _, m, _ -> error("想定外: ${m.name}") })!!
}
