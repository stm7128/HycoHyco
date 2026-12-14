package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.data.api.NicoApiException
import com.github.stm7128.hycohyco.domain.model.CloudHistoryPage
import com.github.stm7128.hycohyco.domain.model.CloudMylist
import com.github.stm7128.hycohyco.domain.model.CloudWatchHistoryItem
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
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M68-F7c 追加指摘 3 件の回帰テスト:
 * 1. 排他操作中の別画面クラウド追加通知を破棄せず dirty 記録して完了/復帰後に再取得する
 * 2. 一括削除後の再取得が別タブ移動でキャンセルされても dirty 維持し復帰時に再取得する
 * 3. 公式マイリスト内の単体削除成功で親一覧 itemsCount 更新＋dirtyCloudMylists 設定・閉鎖時再取得する
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryCloudReloadFollowUpTest {

    @Test
    fun `排他操作中に受信した別画面追加通知が消失せず完了後の復帰時に1回再取得される`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val deleteGate = CompletableDeferred<Result<Unit>>()
        val repo = FakeFollowUpRepo().apply {
            watchLaterResults += Result.success(listOf(summary("sm1")))
            watchLaterResults += Result.success(listOf(summary("sm1"), summary("sm2")))
            watchResults += Result.success(CloudHistoryPage(listOf(watchItem("sm10"))))
            watchDeleteGates["sm10"] = deleteGate
        }
        val vm = createViewModel(scope, repo)

        vm.selectSubTab(LibrarySubTab.MYLIST)
        vm.selectMylistSubTab(MylistSubTab.WATCH_LATER)
        assertEquals(1, repo.watchLaterFetchCalls)

        vm.selectSubTab(LibrarySubTab.HISTORY)
        vm.selectHistorySubTab(HistorySubTab.CLOUD_WATCH)
        vm.enterSelectionMode(LibrarySelectionScope.CLOUD_WATCH_HISTORY, setOf("sm10"), initialKey = "sm10")
        vm.deleteSelectedCloudWatchHistory(vm.issueCloudBatchConfirmToken(), listOf("sm10"))
        assertTrue(vm.uiState.value.selectionState.isBusy)

        // 排他操作中に別画面から同一セッションの「あとで見る」追加通知が届く
        repo.mutations.emit(
            CloudLibraryMutationEvent(
                target = CloudLibraryMutationTarget.WATCH_LATER,
                sessionGeneration = vm.uiState.value.sessionGeneration,
            )
        )
        assertEquals(1, repo.watchLaterFetchCalls) // 操作中は即時通信しない
        assertTrue(LibrarySelectionScope.WATCH_LATER in vm.uiState.value.dirtyCloudScopes)

        deleteGate.complete(Result.success(Unit))
        assertTrue(LibrarySelectionScope.WATCH_LATER in vm.uiState.value.dirtyCloudScopes)

        vm.selectSubTab(LibrarySubTab.MYLIST)
        assertEquals(2, repo.watchLaterFetchCalls)
        assertFalse(LibrarySelectionScope.WATCH_LATER in vm.uiState.value.dirtyCloudScopes)
        assertEquals(listOf("sm1", "sm2"), vm.uiState.value.watchLaterVideos.map { it.contentId })
    }

    @Test
    fun `一括削除後の再取得開始後に別タブへ移動しキャンセルしてもdirtyが残り元タブ復帰時に再取得される`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val reloadGate = CompletableDeferred<Result<CloudHistoryPage<CloudWatchHistoryItem>>>()
        val repo = FakeFollowUpRepo().apply {
            watchResults += Result.success(CloudHistoryPage(listOf(watchItem("sm1"), watchItem("sm2"))))
            watchDeleteResults["sm1"] = Result.success(Unit)
            watchDeleteResults["sm2"] = Result.failure(NicoApiException(500, "err")) // shouldReload = true
        }
        val vm = createViewModel(scope, repo)

        vm.selectSubTab(LibrarySubTab.HISTORY)
        vm.selectHistorySubTab(HistorySubTab.CLOUD_WATCH)
        assertEquals(1, repo.watchFetchCalls)

        repo.watchGate = reloadGate
        vm.enterSelectionMode(LibrarySelectionScope.CLOUD_WATCH_HISTORY, setOf("sm1", "sm2"), initialKey = "sm1")
        vm.deleteSelectedCloudWatchHistory(vm.issueCloudBatchConfirmToken(), listOf("sm1", "sm2"))
        advanceTimeBy(500L)
        runCurrent()

        // reloadAfterCompletion により 2 回目の取得が走った状態で別タブへ移動してキャンセル
        assertEquals(
            "busy=${vm.uiState.value.selectionState.isBusy}, dirty=${vm.uiState.value.dirtyCloudScopes}, msg=${vm.uiState.value.actionMessage}, items=${vm.uiState.value.cloudWatchItems.map { it.video.contentId }}",
            2,
            repo.watchFetchCalls,
        )
        vm.selectHistorySubTab(HistorySubTab.LOCAL)
        assertTrue(LibrarySelectionScope.CLOUD_WATCH_HISTORY in vm.uiState.value.dirtyCloudScopes)

        // 元タブへ戻ると 3 回目の再取得が行われ、完了時にのみ dirty が解除される
        repo.watchGate = null
        repo.watchResults += Result.success(CloudHistoryPage(listOf(watchItem("sm2"))))
        vm.selectHistorySubTab(HistorySubTab.CLOUD_WATCH)
        assertEquals(3, repo.watchFetchCalls)
        assertFalse(LibrarySelectionScope.CLOUD_WATCH_HISTORY in vm.uiState.value.dirtyCloudScopes)
    }

    @Test
    fun `公式マイリスト内単体削除成功で親一覧itemsCount減算とdirtyCloudMylists設定が行われ閉鎖時に再取得される`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val mylist = CloudMylist(10L, "お気に入り", itemsCount = 2)
        val repo = FakeFollowUpRepo().apply {
            mylistsResults += Result.success(listOf(mylist))
            mylistsResults += Result.success(listOf(mylist.copy(itemsCount = 1)))
            mylistDetailResults += Result.success(listOf(summary("sm1", 101L), summary("sm2", 102L)))
        }
        val vm = createViewModel(scope, repo)
        val generation = requireNotNull(vm.uiState.value.sessionGeneration)

        vm.selectSubTab(LibrarySubTab.MYLIST)
        vm.selectMylistSubTab(MylistSubTab.CLOUD_MYLIST)
        vm.openCloudMylist(mylist)
        assertEquals(1, repo.mylistsFetchCalls)

        vm.deleteCloudMylistItem(mylistId = 10L, itemId = "101", expectedSessionGeneration = generation)
        assertEquals(listOf("sm2"), vm.uiState.value.activeCloudMylistVideos.map { it.contentId })
        assertEquals(1, vm.uiState.value.cloudMylists.first().itemsCount)
        assertTrue(vm.uiState.value.dirtyCloudMylists)

        vm.closeCloudMylist()
        assertEquals(2, repo.mylistsFetchCalls)
        assertFalse(vm.uiState.value.dirtyCloudMylists)
    }

    private fun createViewModel(scope: CoroutineScope, cloudRepo: CloudLibraryRepository): LibraryViewModel {
        val auth = object : AuthRepository by followUpUnusedProxy() {
            override val userSession: Flow<UserSession> = MutableStateFlow(UserSession(userId = 1L, nickname = "A", userSessionCookie = "user_session=A"))
        }
        val local = object : LibraryRepository by followUpUnusedProxy() {
            override fun getWatchHistory(): Flow<List<WatchHistoryItem>> = emptyFlow()
            override fun getPlaylists(): Flow<List<LocalPlaylist>> = emptyFlow()
        }
        return LibraryViewModel(local, authRepository = auth, cloudLibraryRepository = cloudRepo, accountSessionTracker = AccountSessionTracker(auth, scope), requestScope = scope)
    }

    private class FakeFollowUpRepo : CloudLibraryRepository by followUpUnusedProxy() {
        val mutations = MutableSharedFlow<CloudLibraryMutationEvent>(extraBufferCapacity = 16)
        override val cloudMutations: Flow<CloudLibraryMutationEvent> = mutations
        var watchLaterFetchCalls = 0
        var watchFetchCalls = 0
        var mylistsFetchCalls = 0
        val watchLaterResults = ArrayDeque<Result<List<VideoSummary>>>()
        val mylistsResults = ArrayDeque<Result<List<CloudMylist>>>()
        val mylistDetailResults = ArrayDeque<Result<List<VideoSummary>>>()
        val watchResults = ArrayDeque<Result<CloudHistoryPage<CloudWatchHistoryItem>>>()
        var watchGate: CompletableDeferred<Result<CloudHistoryPage<CloudWatchHistoryItem>>>? = null
        val watchDeleteGates = mutableMapOf<String, CompletableDeferred<Result<Unit>>>()
        val watchDeleteResults = mutableMapOf<String, Result<Unit>>()

        override suspend fun getVideoCollection(target: VideoCollectionTarget, sortOrder: VideoSortOrder?, expectedSession: SessionRequestGuard?) = when (target) {
            VideoCollectionTarget.WatchLater -> run { watchLaterFetchCalls++; (watchLaterResults.removeFirstOrNull() ?: Result.success(emptyList())).map { testWatchLaterCollection(it) } }
            is VideoCollectionTarget.Mylist -> (mylistDetailResults.removeFirstOrNull() ?: Result.success(emptyList())).map { testMylistCollection(target.mylistId, it) }
            is VideoCollectionTarget.Series -> Result.success(testSeriesCollection(target.seriesId))
        }
        override suspend fun getMylists(expectedSession: SessionRequestGuard?) =
            run { mylistsFetchCalls++; mylistsResults.removeFirstOrNull() ?: Result.success(emptyList()) }
        override suspend fun deleteMylistItem(mylistId: Long, itemId: String, expectedSession: SessionRequestGuard?) = Result.success(Unit)
        override suspend fun getCloudWatchHistory(cursor: String?, expectedSession: SessionRequestGuard?): Result<CloudHistoryPage<CloudWatchHistoryItem>> {
            watchFetchCalls++
            return watchGate?.await() ?: watchResults.removeFirstOrNull() ?: Result.success(CloudHistoryPage(emptyList()))
        }
        override suspend fun deleteCloudWatchHistoryVideo(videoId: String, expectedSession: SessionRequestGuard?) =
            watchDeleteGates[videoId]?.await() ?: watchDeleteResults[videoId] ?: Result.success(Unit)
    }

    private fun summary(id: String, cloudItemId: Long = 0L) = VideoSummary(id, id, 0, 0, 0, 0, 60, "", "", cloudItemId = cloudItemId.takeIf { it > 0L })
    private fun watchItem(id: String) = CloudWatchHistoryItem(id, "2026-01-01T00:00:00Z", 0, summary(id))
}

private inline fun <reified T> followUpUnusedProxy(): T = T::class.java.let { t ->
    t.cast(Proxy.newProxyInstance(t.classLoader, arrayOf(t)) { _, m, _ -> error("想定外: ${m.name}") })!!
}
