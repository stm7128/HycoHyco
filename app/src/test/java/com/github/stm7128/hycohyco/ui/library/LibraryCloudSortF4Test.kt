package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.data.api.NicoApiException
import com.github.stm7128.hycohyco.domain.model.CloudMylist
import com.github.stm7128.hycohyco.domain.model.CloudMylistAccessScope
import com.github.stm7128.hycohyco.domain.model.CollectionMetadata
import com.github.stm7128.hycohyco.domain.model.LoadedVideoCollection
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.VideoCollectionTarget
import com.github.stm7128.hycohyco.domain.model.VideoSortOrder
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryMutationEvent
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryRepository
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import java.lang.reflect.Proxy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryCloudSortF4Test {

    @Test
    fun `所有マイリスト詳細でA表示中にBが失敗したら再試行はBで通常更新はAを使い待機中も記録を失わない`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val requests = mutableListOf<VideoSortOrder?>()
        val results = ArrayDeque<Result<LoadedVideoCollection>>()
        val vm = createVm(scope, requests, results)
        var nowMs = 1_000L
        vm.cloudBatchCoordinator.clockMs = { nowMs }

        val mylist = CloudMylist(10L, "M10", isPublic = true)
        vm.selectSubTab(LibrarySubTab.MYLIST)
        vm.selectMylistSubTab(MylistSubTab.CLOUD_MYLIST)
        // 初回 null 失敗 -> 再試行は null を維持
        results += Result.failure(RuntimeException("初回失敗"))
        vm.openCloudMylist(mylist, sortOrder = null)
        assertEquals(listOf<VideoSortOrder?>(null), requests)
        assertEquals(null, vm.uiState.value.failedCloudMylistRequest?.sortOrder)

        // 再試行で A (ADDED_AT_DESC) 成功
        results += Result.success(collection(mylist, VideoSortOrder.ADDED_AT_DESC, "smA"))
        vm.retryCloudMylistDetail()
        assertEquals(listOf<VideoSortOrder?>(null, null), requests)
        assertNull(vm.uiState.value.failedCloudMylistRequest)

        // B (VIEW_COUNT_DESC) へ並び替え失敗 (429, 10s) -> 表示は A のまま、失敗記録は B
        results += Result.failure(NicoApiException(429, "rate", retryAfterSeconds = 10L))
        vm.changeCloudMylistSort(VideoSortOrder.VIEW_COUNT_DESC)
        assertEquals(VideoSortOrder.ADDED_AT_DESC, vm.uiState.value.cloudMylistDetailSort)
        assertEquals(listOf("smA"), vm.uiState.value.activeCloudMylistVideos.map { it.contentId })
        assertEquals(VideoSortOrder.VIEW_COUNT_DESC, vm.uiState.value.failedCloudMylistRequest?.sortOrder)

        // 429 待機中に再試行しても送信せず、失敗記録 B を失わない
        nowMs = 5_000L
        vm.retryCloudMylistDetail()
        assertEquals(3, requests.size)
        assertEquals(VideoSortOrder.VIEW_COUNT_DESC, vm.uiState.value.failedCloudMylistRequest?.sortOrder)

        // 期限後に再試行すると B で要求し成功する
        nowMs = 12_000L
        results += Result.success(collection(mylist, VideoSortOrder.VIEW_COUNT_DESC, "smB"))
        vm.retryCloudMylistDetail()
        assertEquals(VideoSortOrder.VIEW_COUNT_DESC, requests.last())
        assertEquals(listOf("smB"), vm.uiState.value.activeCloudMylistVideos.map { it.contentId })
        assertNull(vm.uiState.value.failedCloudMylistRequest)

        // 再び別の順 TITLE_ASC が失敗した状態で「通常更新」すると現在の順 VIEW_COUNT_DESC を使う
        results += Result.failure(RuntimeException("TITLE失敗"))
        vm.changeCloudMylistSort(VideoSortOrder.TITLE_ASC)
        assertEquals(VideoSortOrder.TITLE_ASC, vm.uiState.value.failedCloudMylistRequest?.sortOrder)

        results += Result.success(collection(mylist, VideoSortOrder.VIEW_COUNT_DESC, "smB2"))
        vm.refreshCloudData()
        assertEquals(VideoSortOrder.VIEW_COUNT_DESC, requests.last())
        assertNull(vm.uiState.value.failedCloudMylistRequest)
    }

    @Test
    fun `親一覧の429と401でも自動更新を抑止する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        var mylistCalls = 0
        val mylistReplies = ArrayDeque(
            listOf(
                Result.failure<List<CloudMylist>>(NicoApiException(429, "rate", retryAfterSeconds = 20L)),
                Result.failure<List<CloudMylist>>(NicoApiException(401, "unauth")),
            )
        )
        val repo = object : CloudLibraryRepository by f4UnusedProxy() {
            override val cloudMutations = MutableSharedFlow<CloudLibraryMutationEvent>()
            override suspend fun getMylists(expectedSession: SessionRequestGuard?): Result<List<CloudMylist>> {
                mylistCalls++
                return mylistReplies.removeFirst()
            }
        }
        val vm = createVmWithRepo(scope, repo)
        var nowMs = 1_000L
        vm.cloudBatchCoordinator.clockMs = { nowMs }

        vm.selectSubTab(LibrarySubTab.MYLIST)
        vm.selectMylistSubTab(MylistSubTab.CLOUD_MYLIST)
        assertEquals(1, mylistCalls)

        // 429 待機中は手動更新でも送信しない
        nowMs = 10_000L
        vm.refreshCloudData()
        assertEquals(1, mylistCalls)

        // 期限後に 401 失敗 -> suppressedAutoReloadScopes に入りタブ復帰でも自動更新しない
        nowMs = 25_000L
        vm.refreshCloudData()
        assertEquals(2, mylistCalls)
        assertTrue(LibrarySelectionScope.CLOUD_MYLIST_LIST in vm.uiState.value.suppressedAutoReloadScopes)
        vm.selectMylistSubTab(MylistSubTab.LOCAL)
        vm.selectMylistSubTab(MylistSubTab.CLOUD_MYLIST)
        assertEquals(2, mylistCalls)
    }

    @Test
    fun `一括保存完了前にセッション交代したら新世代へ旧処理の結果を通知しない`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val sessionFlow = MutableStateFlow(UserSession(userId = 1L, userSessionCookie = "user_session=A"))
        val syncEntered = kotlinx.coroutines.CompletableDeferred<Unit>()
        val syncGate = kotlinx.coroutines.CompletableDeferred<Result<Set<com.github.stm7128.hycohyco.data.download.DownloadReservationKey>>>()
        val downloadRepo = object : com.github.stm7128.hycohyco.domain.repository.DownloadRepository by f4UnusedProxy() {
            override fun getAllDownloads() = emptyFlow<List<com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem>>()
            override fun reserveDownload(item: com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem) =
                com.github.stm7128.hycohyco.domain.model.DownloadEnqueueResult.Enqueued
        }
        val tracker = AccountSessionTracker(
            object : AuthRepository by f4UnusedProxy() { override val userSession = sessionFlow },
            scope,
        )
        val manager = com.github.stm7128.hycohyco.data.download.OfflineDownloadManager(
            downloadRepository = downloadRepo,
            offlineDownloader = null,
            startService = { _, _, _ -> },
            syncQueuedAndAwait = {
                syncEntered.complete(Unit)
                syncGate.await()
            },
            accountSessionTracker = tracker,
        )
        val cloudRepo = object : CloudLibraryRepository by f4UnusedProxy() {
            override val cloudMutations = MutableSharedFlow<CloudLibraryMutationEvent>()
            override suspend fun getVideoCollection(target: VideoCollectionTarget, sortOrder: VideoSortOrder?, expectedSession: SessionRequestGuard?) =
                Result.success(
                    LoadedVideoCollection(
                        target = target,
                        metadata = CollectionMetadata.WatchLater,
                        videos = listOf(VideoSummary("sm1", "V1", 1, 0, 0, 0, 60, "", "", cloudItemId = 1L)),
                        requestedSortOrder = VideoSortOrder.ADDED_AT_DESC,
                        appliedSortOrder = VideoSortOrder.ADDED_AT_DESC,
                        availableSortOrders = VideoSortOrder.MYLIST_SORT_ORDERS,
                    )
                )
        }
        val libRepo = object : LibraryRepository by f4UnusedProxy() {
            override fun getWatchHistory() = emptyFlow<List<com.github.stm7128.hycohyco.domain.model.WatchHistoryItem>>()
            override fun getPlaylists() = emptyFlow<List<com.github.stm7128.hycohyco.domain.model.LocalPlaylist>>()
        }
        val authRepo = object : AuthRepository by f4UnusedProxy() { override val userSession = sessionFlow }
        val vm = LibraryViewModel(libRepo, manager, authRepo, cloudRepo, null, tracker, scope)

        vm.selectSubTab(LibrarySubTab.MYLIST)
        vm.selectMylistSubTab(MylistSubTab.WATCH_LATER)
        val snapshot = BatchDownloadSnapshot(
            origin = BatchDownloadOrigin.WATCH_LATER,
            detailId = null,
            sessionGeneration = vm.uiState.value.sessionGeneration,
            videos = vm.uiState.value.watchLaterVideos,
        )
        val job = vm.enqueueBatchDownloads(snapshot, com.github.stm7128.hycohyco.domain.model.DownloadType.VIDEO_AND_DANMAKU)

        // sync 到達を確認してから B へ交代し、完了後も新世代へ通知されないことを検証
        syncEntered.await()
        sessionFlow.value = UserSession(userId = 2L, userSessionCookie = "user_session=B")
        syncGate.complete(Result.success(emptySet()))
        job?.join()
        assertNull(vm.uiState.value.actionMessage)
    }

    @Test
    fun `429待機中に別マイリストBを初回表示してもsortOrder_nullを保持し期限後に1回だけ取得する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val requests = mutableListOf<Pair<Long, VideoSortOrder?>>()
        val results = ArrayDeque<Result<LoadedVideoCollection>>()
        val repo = object : CloudLibraryRepository by f4UnusedProxy() {
            override val cloudMutations = MutableSharedFlow<CloudLibraryMutationEvent>()
            override suspend fun getMylists(expectedSession: SessionRequestGuard?) = Result.success(emptyList<CloudMylist>())
            override suspend fun getVideoCollection(target: VideoCollectionTarget, sortOrder: VideoSortOrder?, expectedSession: SessionRequestGuard?): Result<LoadedVideoCollection> {
                val id = (target as VideoCollectionTarget.Mylist).mylistId
                requests += id to sortOrder
                return results.removeFirst()
            }
        }
        val vm = createVmWithRepo(scope, repo)
        var nowMs = 1_000L
        vm.cloudBatchCoordinator.clockMs = { nowMs }
        val mylistA = CloudMylist(10L, "A", isPublic = true)
        val mylistB = CloudMylist(20L, "B", isPublic = false)

        vm.selectSubTab(LibrarySubTab.MYLIST)
        vm.selectMylistSubTab(MylistSubTab.CLOUD_MYLIST)
        results += Result.failure(NicoApiException(429, "rate", retryAfterSeconds = 10L))
        vm.openCloudMylist(mylistA, sortOrder = null)
        assertEquals(listOf(10L to null), requests)

        // 待機中に B を初回表示 -> HTTP 0 件、sortOrder = null を保持し A は混入しない
        nowMs = 5_000L
        vm.openCloudMylist(mylistB, sortOrder = null)
        assertEquals(1, requests.size)
        assertEquals(20L, vm.uiState.value.failedCloudMylistRequest?.detailId)
        assertNull(vm.uiState.value.failedCloudMylistRequest?.sortOrder)
        assertTrue(vm.uiState.value.activeCloudMylistVideos.isEmpty())

        // 待機中の再取得でも既存の null 要求を上書きしない
        vm.refreshCloudData()
        assertEquals(1, requests.size)
        assertNull(vm.uiState.value.failedCloudMylistRequest?.sortOrder)

        // 期限後に再試行 -> B が sortOrder = null で 1 回だけ取得される
        nowMs = 12_000L
        results += Result.success(collection(mylistB, VideoSortOrder.ADDED_AT_DESC, "smB1"))
        vm.retryCloudMylistDetail()
        assertEquals(listOf(10L to null, 20L to null), requests)
        assertEquals(listOf("smB1"), vm.uiState.value.activeCloudMylistVideos.map { it.contentId })
        assertNull(vm.uiState.value.failedCloudMylistRequest)
    }

    private fun createVm(
        scope: CoroutineScope,
        requests: MutableList<VideoSortOrder?>,
        results: ArrayDeque<Result<LoadedVideoCollection>>,
    ): LibraryViewModel {
        val repo = object : CloudLibraryRepository by f4UnusedProxy() {
            override val cloudMutations = MutableSharedFlow<CloudLibraryMutationEvent>()
            override suspend fun getMylists(expectedSession: SessionRequestGuard?): Result<List<CloudMylist>> = Result.success(emptyList())
            override suspend fun getVideoCollection(target: VideoCollectionTarget, sortOrder: VideoSortOrder?, expectedSession: SessionRequestGuard?): Result<LoadedVideoCollection> {
                requests += sortOrder
                return results.removeFirst()
            }
        }
        return createVmWithRepo(scope, repo)
    }

    private fun createVmWithRepo(scope: CoroutineScope, repo: CloudLibraryRepository): LibraryViewModel {
        val libRepo = object : LibraryRepository by f4UnusedProxy() {
            override fun getWatchHistory() = emptyFlow<List<com.github.stm7128.hycohyco.domain.model.WatchHistoryItem>>()
            override fun getPlaylists() = emptyFlow<List<com.github.stm7128.hycohyco.domain.model.LocalPlaylist>>()
        }
        val sessionFlow = MutableStateFlow(UserSession(userId = 1L, userSessionCookie = "user_session=A"))
        val authRepo = object : AuthRepository by f4UnusedProxy() {
            override val userSession = sessionFlow
        }
        return LibraryViewModel(
            libraryRepository = libRepo,
            offlineDownloadManager = null,
            authRepository = authRepo,
            cloudLibraryRepository = repo,
            accountSessionTracker = AccountSessionTracker(authRepo, scope),
            requestScope = scope,
        )
    }

    private fun collection(mylist: CloudMylist, sort: VideoSortOrder, id: String) = LoadedVideoCollection(
        target = VideoCollectionTarget.Mylist(mylist.id, CloudMylistAccessScope.OWNED),
        metadata = CollectionMetadata.Mylist(mylist, isOwned = true, isPublicKnown = true),
        videos = listOf(VideoSummary(id, id, 1, 0, 0, 0, 60, "", "", cloudItemId = 1L)),
        requestedSortOrder = sort,
        appliedSortOrder = sort,
        availableSortOrders = VideoSortOrder.MYLIST_SORT_ORDERS,
        totalCount = 1,
    )
}

private inline fun <reified T> f4UnusedProxy(): T = T::class.java.let { t ->
    t.cast(Proxy.newProxyInstance(t.classLoader, arrayOf(t)) { _, m, _ -> error("想定外: ${m.name}") })!!
}
