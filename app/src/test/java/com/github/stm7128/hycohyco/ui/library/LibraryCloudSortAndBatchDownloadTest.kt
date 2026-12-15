package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.data.api.NicoApiException
import com.github.stm7128.hycohyco.data.download.OfflineDownloadManager
import com.github.stm7128.hycohyco.domain.model.CloudMylist
import com.github.stm7128.hycohyco.domain.model.DownloadEnqueueResult
import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.DownloadType
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem
import com.github.stm7128.hycohyco.domain.model.LoadedVideoCollection
import com.github.stm7128.hycohyco.domain.model.LocalPlaylist
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.VideoCollectionTarget
import com.github.stm7128.hycohyco.domain.model.VideoSortOrder
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryMutationEvent
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryMutationTarget
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryRepository
import com.github.stm7128.hycohyco.domain.repository.DownloadRepository
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryCloudSortAndBatchDownloadTest {

    @Test
    fun `あとで見るとマイリスト詳細のサーバー並び替え失敗時に直前一覧と並び名を維持し429待機中は迂回させない`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val repo = SortTestCloudRepo()
        val vm = createHarness(scope, repo).vm
        var nowMs = 10_000L
        vm.cloudBatchCoordinator.clockMs = { nowMs }

        repo.collectionQueue += CompletableDeferred(Result.success(testWatchLaterCollection(listOf(summary("sm1")), VideoSortOrder.ADDED_AT_DESC, excludedCount = 2)))
        vm.selectSubTab(LibrarySubTab.MYLIST)
        vm.selectMylistSubTab(MylistSubTab.WATCH_LATER)
        assertEquals(VideoSortOrder.ADDED_AT_DESC, vm.uiState.value.watchLaterSort)
        assertEquals(2, vm.uiState.value.cloudWatchLaterExcludedCount)

        // 429 失敗: 直前確定一覧と直前並び順を維持
        repo.collectionQueue += CompletableDeferred(Result.failure(NicoApiException(429, "rate limit", retryAfterSeconds = 20L)))
        vm.changeWatchLaterSort(VideoSortOrder.VIEW_COUNT_DESC)
        assertEquals(VideoSortOrder.ADDED_AT_DESC, vm.uiState.value.watchLaterSort)
        assertEquals(listOf("sm1"), vm.uiState.value.watchLaterVideos.map { it.contentId })

        // 待機期間中は並び替えも手動再取得も抑止
        nowMs = 15_000L
        vm.changeWatchLaterSort(VideoSortOrder.TITLE_ASC)
        vm.refreshCloudData()
        assertEquals(2, repo.collectionRequests.size)
        assertTrue(vm.uiState.value.actionMessage?.contains("15 秒") == true)

        // 経過後は新しい順で再取得成功
        nowMs = 30_000L
        repo.collectionQueue += CompletableDeferred(Result.success(testWatchLaterCollection(listOf(summary("sm2")), VideoSortOrder.TITLE_ASC)))
        vm.changeWatchLaterSort(VideoSortOrder.TITLE_ASC)
        assertEquals(VideoSortOrder.TITLE_ASC, vm.uiState.value.watchLaterSort)
        assertEquals(listOf("sm2"), vm.uiState.value.watchLaterVideos.map { it.contentId })

        // 選択モード中は並び替えを受け付けない
        vm.enterSelectionMode(LibrarySelectionScope.WATCH_LATER, setOf("1"), initialKey = "1")
        vm.changeWatchLaterSort(VideoSortOrder.DURATION_DESC)
        assertEquals(3, repo.collectionRequests.size)
    }

    @Test
    fun `長い取得中に届いた変更通知や一括削除でdirty世代が保護される`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val repo = SortTestCloudRepo()
        val vm = createHarness(scope, repo).vm

        // 自動再取得抑止中の手動更新中に別画面から WATCH_LATER 追加通知が届いても、古い完了で dirty を消さない
        val watchLaterGate = CompletableDeferred<Result<LoadedVideoCollection>>()
        repo.collectionQueue += watchLaterGate
        vm.selectSubTab(LibrarySubTab.MYLIST)
        vm.updateUiState { it.copy(suppressedAutoReloadScopes = setOf(LibrarySelectionScope.WATCH_LATER)) }
        vm.selectMylistSubTab(MylistSubTab.WATCH_LATER)
        vm.refreshCloudData()

        repo.mutations.emit(CloudLibraryMutationEvent(CloudLibraryMutationTarget.WATCH_LATER, sessionGeneration = vm.uiState.value.sessionGeneration))
        watchLaterGate.complete(Result.success(testWatchLaterCollection(listOf(summary("smOld")))))
        assertTrue(LibrarySelectionScope.WATCH_LATER in vm.uiState.value.dirtyCloudScopes)

        // マイリスト一覧取得中に親リスト変更がマークされても、古い完了で dirtyCloudMylists を消さない
        val mylistListGate = CompletableDeferred<Result<List<CloudMylist>>>()
        repo.mylistsQueue += mylistListGate
        vm.selectMylistSubTab(MylistSubTab.CLOUD_MYLIST)
        vm.updateUiState { it.markMylistsDirty() }
        mylistListGate.complete(Result.success(listOf(CloudMylist(42L, "M42", isPublic = true, itemsCount = 2))))
        assertTrue(vm.uiState.value.dirtyCloudMylists)

        // 一括項目削除成功時も dirtyCloudMylists が true になり閉鎖時に親一覧再取得が走る
        repo.collectionQueue += CompletableDeferred(Result.success(testMylistCollection(42L, listOf(summary("smA", 10L), summary("smB", 11L)))))
        repo.collectionQueue += CompletableDeferred(Result.success(testMylistCollection(42L, listOf(summary("smB", 11L)))))
        vm.openCloudMylist(CloudMylist(42L, "M42", isPublic = true, itemsCount = 2))
        vm.updateUiState { it.copy(dirtyCloudMylists = false) }
        vm.enterSelectionMode(LibrarySelectionScope.CLOUD_MYLIST_DETAIL, setOf("10", "11"), detailId = "42", initialKey = "10")
        vm.deleteSelectedCloudMylistItems(vm.issueCloudBatchConfirmToken(), 42L, listOf(10L))
        assertTrue(vm.uiState.value.dirtyCloudMylists)
    }

    @Test
    fun `一括保存スナップショットは現在対象と世代の一致時のみ予約し不一致なら中止する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val repo = SortTestCloudRepo()
        val (vm, sessionFlow, reservedIds, enqueuedSignal) = createHarness(scope, repo)

        val sortedVideos = listOf(summary("smHigh"), summary("smLow"))
        repo.collectionQueue += CompletableDeferred(Result.success(testWatchLaterCollection(sortedVideos, VideoSortOrder.VIEW_COUNT_DESC)))
        vm.selectSubTab(LibrarySubTab.MYLIST)
        vm.selectMylistSubTab(MylistSubTab.WATCH_LATER)

        val snapshot = BatchDownloadSnapshot(
            origin = BatchDownloadOrigin.WATCH_LATER,
            detailId = null,
            sessionGeneration = vm.uiState.value.sessionGeneration,
            videos = sortedVideos,
        )

        // 別タブ移動後は拒否される
        vm.selectMylistSubTab(MylistSubTab.CLOUD_MYLIST)
        vm.enqueueBatchDownloads(snapshot, DownloadType.VIDEO_AND_DANMAKU)
        assertTrue(reservedIds.isEmpty())
        assertTrue(vm.uiState.value.actionMessage?.contains("中止") == true)

        // 対象一致＆同世代なら表示順のまま予約される
        repo.collectionQueue += CompletableDeferred(Result.success(testWatchLaterCollection(sortedVideos, VideoSortOrder.VIEW_COUNT_DESC)))
        vm.selectMylistSubTab(MylistSubTab.WATCH_LATER)
        val validSnapshot = snapshot.copy(sessionGeneration = vm.uiState.value.sessionGeneration)
        vm.enqueueBatchDownloads(validSnapshot, DownloadType.VIDEO_AND_DANMAKU)
        runBlocking { withTimeout(2_000L) { enqueuedSignal.await() } }
        assertEquals(listOf("smHigh", "smLow"), reservedIds)

        // セッション交代後は拒否される
        reservedIds.clear()
        sessionFlow.value = UserSession(userId = 2L, userSessionCookie = "user_session=B")
        vm.enqueueBatchDownloads(validSnapshot, DownloadType.VIDEO_AND_DANMAKU)
        assertTrue(reservedIds.isEmpty())
    }

    private data class Harness(
        val vm: LibraryViewModel,
        val sessionFlow: MutableStateFlow<UserSession>,
        val reservedIds: MutableList<String>,
        val enqueuedSignal: CompletableDeferred<Unit>,
    )

    private fun createHarness(
        scope: CoroutineScope,
        cloudRepo: SortTestCloudRepo,
    ): Harness {
        val sessionFlow = MutableStateFlow(UserSession(userId = 1L, nickname = "A", userSessionCookie = "user_session=A"))
        val auth = object : AuthRepository by sortUnusedProxy() {
            override val userSession: Flow<UserSession> = sessionFlow
        }
        val local = object : LibraryRepository by sortUnusedProxy() {
            override fun getWatchHistory(): Flow<List<WatchHistoryItem>> = emptyFlow()
            override fun getPlaylists(): Flow<List<LocalPlaylist>> = emptyFlow()
        }
        val reservedIds = mutableListOf<String>()
        val reservedItems = mutableMapOf<String, DownloadedVideoItem>()
        val enqueuedSignal = CompletableDeferred<Unit>()
        val downloadRepo = object : DownloadRepository by sortUnusedProxy() {
            override fun getAllDownloads() = flowOf(emptyList<DownloadedVideoItem>())
            override fun getDownload(videoId: String) = reservedItems[videoId]
            override fun reserveDownload(item: DownloadedVideoItem): DownloadEnqueueResult {
                reservedIds += item.videoId
                reservedItems[item.videoId] = item.copy(status = DownloadStatus.QUEUED)
                return DownloadEnqueueResult.Enqueued
            }
            override fun updateStatus(videoId: String, status: DownloadStatus, progressPercent: Int, errorMessage: String?) = Unit
            override fun updateStatusIfCurrent(videoId: String, expectedStatus: DownloadStatus, newStatus: DownloadStatus, progressPercent: Int, errorMessage: String?, expectedReservationId: String?) = true
        }
        val tracker = AccountSessionTracker(auth, scope)
        val manager = OfflineDownloadManager(
            downloadRepository = downloadRepo,
            offlineDownloader = null,
            startService = { _, _, _ -> },
            syncQueuedAndAwait = {
                enqueuedSignal.complete(Unit)
                Result.success(it.toSet())
            },
            accountSessionTracker = tracker,
        )
        val vm = LibraryViewModel(local, offlineDownloadManager = manager, authRepository = auth, cloudLibraryRepository = cloudRepo, accountSessionTracker = tracker, requestScope = scope)
        return Harness(vm, sessionFlow, reservedIds, enqueuedSignal)
    }

    private class SortTestCloudRepo : CloudLibraryRepository by sortUnusedProxy() {
        val mutations = MutableSharedFlow<CloudLibraryMutationEvent>(extraBufferCapacity = 16)
        override val cloudMutations: Flow<CloudLibraryMutationEvent> = mutations
        val collectionQueue = ArrayDeque<CompletableDeferred<Result<LoadedVideoCollection>>>()
        val mylistsQueue = ArrayDeque<CompletableDeferred<Result<List<CloudMylist>>>>()
        val collectionRequests = mutableListOf<Pair<VideoCollectionTarget, VideoSortOrder?>>()

        override suspend fun getVideoCollection(target: VideoCollectionTarget, sortOrder: VideoSortOrder?, expectedSession: SessionRequestGuard?): Result<LoadedVideoCollection> {
            collectionRequests += target to sortOrder
            return collectionQueue.removeFirstOrNull()?.await() ?: Result.success(testWatchLaterCollection())
        }

        override suspend fun getMylists(expectedSession: SessionRequestGuard?): Result<List<CloudMylist>> =
            mylistsQueue.removeFirstOrNull()?.await() ?: Result.success(emptyList())

        override suspend fun deleteMylistItem(mylistId: Long, itemId: String, expectedSession: SessionRequestGuard?): Result<Unit> =
            Result.success(Unit)
    }

    private fun summary(id: String, cloudItemId: Long = 1L) =
        VideoSummary(id, id, 0, 0, 0, 0, 120, "owner", "", cloudItemId = cloudItemId)
}

private inline fun <reified T> sortUnusedProxy(): T = T::class.java.let { t ->
    t.cast(Proxy.newProxyInstance(t.classLoader, arrayOf(t)) { _, m, _ -> error("想定外: ${m.name}") })!!
}
