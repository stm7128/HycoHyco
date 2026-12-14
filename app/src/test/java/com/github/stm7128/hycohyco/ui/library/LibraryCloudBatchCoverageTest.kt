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
import com.github.stm7128.hycohyco.data.model.CloudVideoItemDto
import com.github.stm7128.hycohyco.data.model.NicoruHistoryItemDto
import com.github.stm7128.hycohyco.data.model.toDomain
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
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryRepository
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.lang.reflect.Proxy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M68-F6（C01, C03, C04, C08, C11）：クラウド 5 系統一括削除統合・ニコる合成 ID 分離・視聴履歴空白/"all" 拒否・部分失敗保護・権限なし導線抑止。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryCloudBatchCoverageTest {

    @Test
    fun `C01_ViewModel経由で実5種エンドポイントの一括削除がそれぞれ検証付きで実行される`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val repo = RecordingCloudRepo()
        val vm = createViewModel(scope, repo)
        vm.updateUiState {
            it.copy(
                watchLaterVideos = listOf(summary("sm1", cloudItemId = 10L)),
                cloudMylists = listOf(CloudMylist(55L, "所有リスト")),
                activeCloudMylist = CloudMylist(55L, "所有リスト"),
                activeCloudMylistVideos = listOf(summary("sm2", cloudItemId = 20L)),
            )
        }

        // 1. あとで見る
        vm.enterSelectionMode(LibrarySelectionScope.WATCH_LATER, setOf("10"), initialKey = "10")
        vm.deleteSelectedWatchLaterItems(vm.issueCloudBatchConfirmToken(), listOf(10L))
        // 2. 所有マイリスト
        vm.enterSelectionMode(LibrarySelectionScope.CLOUD_MYLIST_DETAIL, setOf("20"), detailId = "55", initialKey = "20")
        vm.deleteSelectedCloudMylistItems(vm.issueCloudBatchConfirmToken(), 55L, listOf(20L))
        // 3. 視聴履歴
        vm.enterSelectionMode(LibrarySelectionScope.CLOUD_WATCH_HISTORY, setOf("sm3"), initialKey = "sm3")
        vm.deleteSelectedCloudWatchHistory(vm.issueCloudBatchConfirmToken(), listOf("sm3"))
        // 4. いいね履歴
        vm.enterSelectionMode(LibrarySelectionScope.CLOUD_LIKE_HISTORY, setOf("sm4"), initialKey = "sm4")
        vm.unlikeSelectedCloudHistory(vm.issueCloudBatchConfirmToken(), listOf("sm4"))
        // 5. ニコった履歴
        vm.enterSelectionMode(LibrarySelectionScope.CLOUD_NICORU_ACTIVE, setOf("nic-5"), initialKey = "nic-5")
        vm.deleteSelectedNicoruSendItems(vm.issueCloudBatchConfirmToken(), listOf("nic-5"))

        assertEquals(listOf("10"), repo.watchLaterDeleted)
        assertEquals(listOf(55L to "20"), repo.mylistItemDeleted)
        assertEquals(listOf("sm3"), repo.watchHistoryDeleted)
        assertEquals(listOf("sm4"), repo.unliked)
        assertEquals(listOf("nic-5"), repo.nicoruDeleted)
    }

    @Test
    fun `C03_C11_ニコる合成IDをdeletableNicoruIdから分離し非所有マイリストやニコられた履歴の選択を拒否する`() = runTest {
        val syntheticDto = NicoruHistoryItemDto(
            id = "",
            commentBody = "草",
            commentVpos = 100L,
            video = CloudVideoItemDto(id = "sm99", title = "テスト"),
        )
        val mapped = syntheticDto.toDomain()!!
        assertTrue(mapped.id.isNotBlank())
        assertNull(mapped.deletableNicoruId)

        val apiDto = syntheticDto.copy(id = "nic-real-1").toDomain()!!
        assertEquals("nic-real-1", apiDto.deletableNicoruId)

        assertFalse(canStartCloudSelection(LibrarySelectionScope.CLOUD_MYLIST_DETAIL, isOwnedCloudMylist = false))
        assertTrue(canStartCloudSelection(LibrarySelectionScope.CLOUD_MYLIST_DETAIL, isOwnedCloudMylist = true))
        assertFalse(canStartCloudSelection(LibrarySelectionScope.CLOUD_NICORU_ACTIVE, isPassiveNicoru = true))
        assertTrue(canStartCloudSelection(LibrarySelectionScope.CLOUD_NICORU_ACTIVE, isPassiveNicoru = false))

        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val repo = RecordingCloudRepo()
        val vm = createViewModel(scope, repo)
        vm.updateUiState {
            it.copy(
                cloudMylists = listOf(CloudMylist(1L, "他人のマイリストではなく所有だけ別ID")),
                activeCloudMylist = CloudMylist(999L, "公開マイリスト"),
            )
        }
        vm.deleteNicoruSendHistory("   ", vm.uiState.value.sessionGeneration)
        vm.deleteSelectedCloudMylistItems(vm.issueCloudBatchConfirmToken(), 999L, listOf(10L))
        assertTrue(repo.nicoruDeleted.isEmpty())
        assertTrue(repo.mylistItemDeleted.isEmpty())
        assertEquals("このマイリストの項目は削除できません", vm.uiState.value.actionMessage)
    }

    @Test
    fun `C04_CloudLibraryRepositoryImplは視聴履歴削除の空文字とallをHTTP送信前に拒否する`() = runBlocking {
        var httpCalls = 0
        val client = HttpClient(OkHttp) {
            engine {
                addInterceptor { chain ->
                    httpCalls++
                    val req: Request = chain.request()
                    Response.Builder().request(req).protocol(Protocol.HTTP_1_1).code(200).message("OK").body("{}".toResponseBody()).build()
                }
            }
        }
        client.use { http ->
            val store = object : DataStore<Preferences> {
                private val flow = MutableStateFlow(emptyPreferences())
                override val data = flow
                override suspend fun updateData(transform: suspend (Preferences) -> Preferences) =
                    transform(flow.value).also { flow.value = it }
            }
            val auth = AuthPreferencesDataSource(
                store,
                object : SessionCipher {
                    override fun encrypt(session: UserSession) = "${session.userId}|${session.userSessionCookie}"
                    override fun decrypt(encoded: String) = UserSession(userId = 1L, userSessionCookie = "user_session=ok")
                },
            )
            auth.saveSession(UserSession(userId = 1L, userSessionCookie = "user_session=ok"))
            val cloudRepo = CloudLibraryRepositoryImpl(
                cloudApiClient = NicoCloudApiClient(http),
                userApiClient = NicoUserApiClient(http),
                authPreferencesDataSource = auth,
                cloudHistoryApiClient = NicoCloudHistoryApiClient(http),
                mylistMutationApiClient = NicoMylistMutationApiClient(http),
            )
            assertTrue(cloudRepo.deleteCloudWatchHistoryVideo("").isFailure)
            assertTrue(cloudRepo.deleteCloudWatchHistoryVideo("   ").isFailure)
            assertTrue(cloudRepo.deleteCloudWatchHistoryVideo("all").isFailure)
            assertTrue(cloudRepo.deleteCloudWatchHistoryVideo("ALL").isFailure)
            assertEquals(0, httpCalls)
        }
    }

    @Test
    fun `C08_部分失敗と再取得失敗が重なってもsucceededのみ一覧から除去維持される`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val repo = RecordingCloudRepo().apply {
            failReloadWatchHistory = true
            historyDeleteResults["sm_500"] = Result.failure(NicoApiException(500, "err"))
            historyDeleteResults["sm_404"] = Result.failure(NicoApiException(404, "not found"))
        }
        val vm = createViewModel(scope, repo)
        vm.updateUiState {
            it.copy(
                selectedSubTab = LibrarySubTab.HISTORY,
                selectedHistorySubTab = HistorySubTab.CLOUD_WATCH,
                cloudWatchItems = listOf(watchItem("sm_ok"), watchItem("sm_500"), watchItem("sm_404")),
            )
        }

        vm.enterSelectionMode(LibrarySelectionScope.CLOUD_WATCH_HISTORY, setOf("sm_ok", "sm_500", "sm_404"), initialKey = "sm_ok")
        vm.deleteSelectedCloudWatchHistory(vm.issueCloudBatchConfirmToken(), listOf("sm_ok", "sm_500", "sm_404"))
        advanceTimeBy(500L)
        runCurrent()

        assertEquals(listOf("sm_ok", "sm_500", "sm_404"), repo.watchHistoryDeleted)
        // 再取得が失敗しても succeeded ("sm_ok") は戻らず、未確定/失敗の sm_500・sm_404 は残る
        assertEquals(listOf("sm_500", "sm_404"), vm.uiState.value.cloudWatchItems.map { it.video.contentId })
        assertFalse(vm.uiState.value.selectionState.isActive)
    }

    private fun createViewModel(scope: CoroutineScope, cloudRepo: RecordingCloudRepo): LibraryViewModel {
        val auth = object : AuthRepository by cloudCoverageUnusedProxy() {
            override val userSession: Flow<UserSession> = MutableStateFlow(UserSession(userId = 1L, userSessionCookie = "user_session=A"))
        }
        val local = object : LibraryRepository by cloudCoverageUnusedProxy() {
            override fun getWatchHistory(): Flow<List<WatchHistoryItem>> = emptyFlow()
            override fun getPlaylists(): Flow<List<LocalPlaylist>> = emptyFlow()
        }
        return LibraryViewModel(
            libraryRepository = local,
            authRepository = auth,
            cloudLibraryRepository = cloudRepo,
            accountSessionTracker = AccountSessionTracker(auth, scope),
            requestScope = scope,
        )
    }

    private class RecordingCloudRepo : CloudLibraryRepository by cloudCoverageUnusedProxy() {
        override val cloudMutations: Flow<CloudLibraryMutationEvent> = emptyFlow()
        val watchLaterDeleted = mutableListOf<String>()
        val mylistItemDeleted = mutableListOf<Pair<Long, String>>()
        val watchHistoryDeleted = mutableListOf<String>()
        val unliked = mutableListOf<String>()
        val nicoruDeleted = mutableListOf<String>()
        val historyDeleteResults = mutableMapOf<String, Result<Unit>>()
        var failReloadWatchHistory = false

        override suspend fun getVideoCollection(target: VideoCollectionTarget, sortOrder: VideoSortOrder?, expectedSession: SessionRequestGuard?) =
            Result.success(when (target) {
                VideoCollectionTarget.WatchLater -> testWatchLaterCollection()
                is VideoCollectionTarget.Mylist -> testMylistCollection(target.mylistId)
                is VideoCollectionTarget.Series -> testSeriesCollection(target.seriesId)
            })
        override suspend fun getMylists(expectedSession: SessionRequestGuard?) = Result.success(emptyList<CloudMylist>())
        override suspend fun getCloudWatchHistory(cursor: String?, expectedSession: SessionRequestGuard?) =
            if (failReloadWatchHistory) Result.failure(NicoApiException(503, "down"))
            else Result.success(CloudHistoryPage(emptyList<CloudWatchHistoryItem>()))
        override suspend fun getCloudLikeHistory(page: Int, expectedSession: SessionRequestGuard?) =
            Result.success(CloudHistoryPage(emptyList<CloudLikeHistoryItem>()))
        override suspend fun getNicoruSendHistory(cursor: String?, expectedSession: SessionRequestGuard?) =
            Result.success(CloudHistoryPage(emptyList<NicoruHistoryItem>()))
        override suspend fun deleteWatchLaterItem(itemId: String, expectedSession: SessionRequestGuard?): Result<Unit> {
            watchLaterDeleted += itemId
            return Result.success(Unit)
        }
        override suspend fun deleteMylistItem(mylistId: Long, itemId: String, expectedSession: SessionRequestGuard?): Result<Unit> {
            mylistItemDeleted += mylistId to itemId
            return Result.success(Unit)
        }
        override suspend fun deleteCloudWatchHistoryVideo(videoId: String, expectedSession: SessionRequestGuard?): Result<Unit> {
            watchHistoryDeleted += videoId
            return historyDeleteResults[videoId] ?: Result.success(Unit)
        }
        override suspend fun unlikeCloudVideo(videoId: String, expectedSession: SessionRequestGuard?): Result<Unit> {
            unliked += videoId
            return Result.success(Unit)
        }
        override suspend fun deleteNicoruSendItem(nicoruId: String, expectedSession: SessionRequestGuard?): Result<Unit> {
            nicoruDeleted += nicoruId
            return Result.success(Unit)
        }
    }

    private fun summary(id: String, cloudItemId: Long? = null) = VideoSummary(id, id, 0, 0, 0, 0, 10, "", "", cloudItemId = cloudItemId)
    private fun watchItem(id: String) = CloudWatchHistoryItem(id, "2026-01-01T00:00:00Z", 0, summary(id))
}

private inline fun <reified T> cloudCoverageUnusedProxy(): T = T::class.java.let { t ->
    t.cast(Proxy.newProxyInstance(t.classLoader, arrayOf(t)) { _, m, _ -> error("想定外: ${m.name}") })!!
}
