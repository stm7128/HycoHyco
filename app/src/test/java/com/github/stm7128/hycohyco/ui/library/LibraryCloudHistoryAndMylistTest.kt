package com.github.stm7128.hycohyco.ui.library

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
import com.github.stm7128.hycohyco.ui.common.shouldAutoLoadMore
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryCloudHistoryAndMylistTest {

    @Test
    fun `4種履歴すべての初回読込中の高速タブ切替で待機固着せず旧完了を破棄する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val repo = FakeCloudLibraryRepo()
        val vm = createViewModel(scope, repo)

        // 1. CLOUD_WATCH 初回読込中に他タブへ切替し、戻って再取得、遅延していた1回目を後着させる
        val watchFirst = CompletableDeferred<Result<CloudHistoryPage<CloudWatchHistoryItem>>>()
        val watchSecond = CompletableDeferred<Result<CloudHistoryPage<CloudWatchHistoryItem>>>()
        repo.watchQueue += listOf(watchFirst, watchSecond)
        vm.selectHistorySubTab(HistorySubTab.CLOUD_WATCH)
        assertTrue(vm.uiState.value.isCloudWatchLoading)

        vm.selectHistorySubTab(HistorySubTab.LOCAL)
        assertFalse(vm.uiState.value.isCloudWatchLoading)

        vm.selectHistorySubTab(HistorySubTab.CLOUD_WATCH)
        assertTrue(vm.uiState.value.isCloudWatchLoading)
        assertEquals(2, repo.watchCalls.size)

        watchFirst.complete(Result.success(CloudHistoryPage(listOf(watchItem("smOld")))))
        assertTrue(vm.uiState.value.cloudWatchItems.isEmpty())
        assertTrue(vm.uiState.value.isCloudWatchLoading)

        watchSecond.complete(Result.success(CloudHistoryPage(listOf(watchItem("smNew")))))
        assertEquals(listOf("smNew"), vm.uiState.value.cloudWatchItems.map { it.itemId })
        assertFalse(vm.uiState.value.isCloudWatchLoading)

        // 2. LIKE / NICORU_PASSIVE / NICORU_ACTIVE も切替時に待機フラグが同期解除され戻り時に再取得できる
        val likeFirst = CompletableDeferred<Result<CloudHistoryPage<CloudLikeHistoryItem>>>()
        val likeSecond = CompletableDeferred<Result<CloudHistoryPage<CloudLikeHistoryItem>>>()
        repo.likeQueue += listOf(likeFirst, likeSecond)
        vm.selectHistorySubTab(HistorySubTab.CLOUD_LIKE)
        assertTrue(vm.uiState.value.isCloudLikeLoading)
        vm.selectHistorySubTab(HistorySubTab.LOCAL)
        assertFalse(vm.uiState.value.isCloudLikeLoading)
        vm.selectHistorySubTab(HistorySubTab.CLOUD_LIKE)
        assertEquals(listOf(1, 1), repo.likePages)
        likeFirst.complete(Result.success(CloudHistoryPage(listOf(likeItem("smLikeOld")))))
        assertTrue(vm.uiState.value.cloudLikeItems.isEmpty())
        likeSecond.complete(Result.success(CloudHistoryPage(listOf(likeItem("smLikeNew")))))
        assertEquals(listOf("smLikeNew"), vm.uiState.value.cloudLikeItems.map { it.video.contentId })

        val passiveFirst = CompletableDeferred<Result<CloudHistoryPage<NicoruHistoryItem>>>()
        val passiveSecond = CompletableDeferred<Result<CloudHistoryPage<NicoruHistoryItem>>>()
        repo.passiveQueue += listOf(passiveFirst, passiveSecond)
        vm.selectHistorySubTab(HistorySubTab.CLOUD_NICORU_PASSIVE)
        assertTrue(vm.uiState.value.isNicoruPassiveLoading)
        vm.selectHistorySubTab(HistorySubTab.LOCAL)
        assertFalse(vm.uiState.value.isNicoruPassiveLoading)
        vm.selectHistorySubTab(HistorySubTab.CLOUD_NICORU_PASSIVE)
        assertEquals(2, repo.passiveCalls.size)
        passiveSecond.complete(Result.success(CloudHistoryPage(listOf(nicoruItem("pNew")))))
        assertEquals(listOf("pNew"), vm.uiState.value.nicoruPassiveItems.map { it.id })

        val activeFirst = CompletableDeferred<Result<CloudHistoryPage<NicoruHistoryItem>>>()
        val activeSecond = CompletableDeferred<Result<CloudHistoryPage<NicoruHistoryItem>>>()
        repo.activeQueue += listOf(activeFirst, activeSecond)
        vm.selectHistorySubTab(HistorySubTab.CLOUD_NICORU_ACTIVE)
        assertTrue(vm.uiState.value.isNicoruActiveLoading)
        vm.selectSubTab(LibrarySubTab.DOWNLOADS)
        assertFalse(vm.uiState.value.isNicoruActiveLoading)
        vm.selectSubTab(LibrarySubTab.HISTORY)
        assertTrue(vm.uiState.value.isNicoruActiveLoading)
        assertEquals(2, repo.activeCalls.size)
        activeSecond.complete(Result.success(CloudHistoryPage(listOf(nicoruItem("aNew")))))
        assertEquals(listOf("aNew"), vm.uiState.value.nicoruActiveItems.map { it.id })
    }

    @Test
    fun `追加読込中切替の復帰とニコられフィルタ高速逆転と追加失敗1回停止を検証する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val repo = FakeCloudLibraryRepo()
        val vm = createViewModel(scope, repo)

        // 追加読込中 A -> B -> A で isCloudWatchLoadingMore が固着せず同一カーソルで再開できる
        repo.watchQueue += CompletableDeferred(Result.success(CloudHistoryPage(listOf(watchItem("sm1")), nextCursor = "c1")))
        val page2Stale = CompletableDeferred<Result<CloudHistoryPage<CloudWatchHistoryItem>>>()
        val page2Fail = CompletableDeferred<Result<CloudHistoryPage<CloudWatchHistoryItem>>>()
        val page2Retry = CompletableDeferred<Result<CloudHistoryPage<CloudWatchHistoryItem>>>()
        repo.watchQueue += listOf(page2Stale, page2Fail, page2Retry)

        vm.selectHistorySubTab(HistorySubTab.CLOUD_WATCH)
        vm.loadCloudWatchHistory(reset = false)
        assertTrue(vm.uiState.value.isCloudWatchLoadingMore)
        vm.selectHistorySubTab(HistorySubTab.LOCAL)
        assertFalse(vm.uiState.value.isCloudWatchLoadingMore)
        vm.selectHistorySubTab(HistorySubTab.CLOUD_WATCH)

        // R-024: 追加失敗で自動再要求が止まり、手動再試行で同一カーソル c1 から再開
        vm.loadCloudWatchHistory(reset = false)
        page2Fail.complete(Result.failure(IllegalStateException("一時通信エラー")))
        val failedState = vm.uiState.value
        assertFalse(failedState.isCloudWatchLoadingMore)
        assertNotNull(failedState.cloudWatchLoadMoreError)
        assertNull(failedState.cloudWatchError)
        assertEquals("c1", failedState.cloudWatchNextCursor)
        assertFalse(
            shouldAutoLoadMore(true, failedState.cloudWatchNextCursor != null, failedState.isCloudWatchLoadingMore, failedState.cloudWatchLoadMoreError)
        )

        vm.loadCloudWatchHistory(reset = false)
        assertNull(vm.uiState.value.cloudWatchLoadMoreError)
        assertEquals("c1", repo.watchCalls.last())
        page2Retry.complete(Result.success(CloudHistoryPage(listOf(watchItem("sm2")), nextCursor = null)))
        assertEquals(listOf("sm1", "sm2"), vm.uiState.value.cloudWatchItems.map { it.itemId })

        // ニコられ「投稿者のみ」フィルタの高速逆転 (false -> true -> false)
        val initialFalse = CompletableDeferred<Result<CloudHistoryPage<NicoruHistoryItem>>>()
        val toggleTrue = CompletableDeferred<Result<CloudHistoryPage<NicoruHistoryItem>>>()
        val toggleBackFalse = CompletableDeferred<Result<CloudHistoryPage<NicoruHistoryItem>>>()
        repo.passiveQueue += listOf(initialFalse, toggleTrue, toggleBackFalse)
        vm.selectHistorySubTab(HistorySubTab.CLOUD_NICORU_PASSIVE)
        vm.toggleNicoruByVideoOwner(true)
        vm.toggleNicoruByVideoOwner(false)
        assertEquals(listOf(null to false, null to true, null to false), repo.passiveCalls)

        toggleTrue.complete(Result.success(CloudHistoryPage(listOf(nicoruItem("onlyOwnerStale")))))
        assertTrue(vm.uiState.value.nicoruPassiveItems.isEmpty())
        toggleBackFalse.complete(Result.success(CloudHistoryPage(listOf(nicoruItem("allRecovered")))))
        assertEquals(listOf("allRecovered"), vm.uiState.value.nicoruPassiveItems.map { it.id })
        assertFalse(vm.uiState.value.isNicoruPassiveLoading)
    }

    @Test
    fun `公式一覧と詳細は初回失敗でエラー保持し更新失敗は既存維持し詳細切替で旧結果を消去する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val repo = FakeCloudLibraryRepo()
        val vm = createViewModel(scope, repo)

        // あとで見る: 初回失敗 -> エラー設定 / 再試行成功 -> 更新失敗で既存維持
        repo.watchLaterQueue += CompletableDeferred(Result.failure(IllegalStateException("あとで見る失敗")))
        vm.selectSubTab(LibrarySubTab.MYLIST)
        vm.selectMylistSubTab(MylistSubTab.WATCH_LATER)
        assertEquals("あとで見る失敗", vm.uiState.value.watchLaterError)
        assertTrue(vm.uiState.value.watchLaterVideos.isEmpty())

        repo.watchLaterQueue += CompletableDeferred(Result.success(listOf(videoSummary("smW1"))))
        vm.refreshCloudData()
        assertNull(vm.uiState.value.watchLaterError)
        assertEquals(listOf("smW1"), vm.uiState.value.watchLaterVideos.map { it.contentId })

        repo.watchLaterQueue += CompletableDeferred(Result.failure(IllegalStateException("更新時エラー")))
        vm.refreshCloudData()
        assertEquals("更新時エラー", vm.uiState.value.watchLaterError)
        assertEquals(listOf("smW1"), vm.uiState.value.watchLaterVideos.map { it.contentId })

        // マイリスト一覧: 初回失敗 -> 再試行成功 -> 更新失敗維持
        repo.mylistsQueue += CompletableDeferred(Result.failure(IllegalStateException("一覧失敗")))
        vm.selectMylistSubTab(MylistSubTab.CLOUD_MYLIST)
        assertEquals("一覧失敗", vm.uiState.value.cloudMylistsError)
        val mylistA = CloudMylist(1L, "A")
        val mylistB = CloudMylist(2L, "B")
        repo.mylistsQueue += CompletableDeferred(Result.success(listOf(mylistA, mylistB)))
        vm.refreshCloudData()
        assertEquals(listOf(1L, 2L), vm.uiState.value.cloudMylists.map { it.id })
        repo.mylistsQueue += CompletableDeferred(Result.failure(IllegalStateException("一覧更新失敗")))
        vm.refreshCloudData()
        assertEquals(listOf(1L, 2L), vm.uiState.value.cloudMylists.map { it.id })
        assertEquals("一覧更新失敗", vm.uiState.value.cloudMylistsError)

        // 詳細 A -> B 切替で旧結果消去 & 遅延 A 無視 & closeCloudMylist でキャンセル解除
        val detailA = CompletableDeferred<Result<List<VideoSummary>>>()
        val detailB = CompletableDeferred<Result<List<VideoSummary>>>()
        val detailBRefreshFail = CompletableDeferred<Result<List<VideoSummary>>>(Result.failure(IllegalStateException("詳細更新失敗")))
        val detailBClosePending = CompletableDeferred<Result<List<VideoSummary>>>()
        repo.mylistVideosQueue += listOf(detailA, detailB, detailBRefreshFail, detailBClosePending)

        vm.openCloudMylist(mylistA)
        vm.openCloudMylist(mylistB)
        assertTrue(vm.uiState.value.activeCloudMylistVideos.isEmpty())
        detailA.complete(Result.success(listOf(videoSummary("smFromA"))))
        assertTrue(vm.uiState.value.activeCloudMylistVideos.isEmpty())

        detailB.complete(Result.success(listOf(videoSummary("smFromB"))))
        assertEquals(listOf("smFromB"), vm.uiState.value.activeCloudMylistVideos.map { it.contentId })
        vm.openCloudMylist(mylistB)
        assertEquals(listOf("smFromB"), vm.uiState.value.activeCloudMylistVideos.map { it.contentId })
        assertEquals("詳細更新失敗", vm.uiState.value.cloudMylistDetailError)

        vm.openCloudMylist(mylistB)
        assertTrue(vm.uiState.value.isCloudLoading)
        vm.closeCloudMylist()
        assertFalse(vm.uiState.value.isCloudLoading)
        assertNull(vm.uiState.value.activeCloudMylist)
        assertNull(vm.uiState.value.cloudMylistDetailError)
    }

    private fun createViewModel(scope: CoroutineScope, cloudRepo: FakeCloudLibraryRepo): LibraryViewModel {
        val authRepo = object : AuthRepository {
            private val state = MutableStateFlow(UserSession(userId = 10L, nickname = "Tester", userSessionCookie = "user_session=ok"))
            override val userSession: Flow<UserSession> = state
            override suspend fun importSessionCookie(cookieValue: String) = Result.success(state.value)
            override suspend fun refreshProfile() = Result.success(state.value)
            override suspend fun logout() { state.value = UserSession() }
        }
        val tracker = AccountSessionTracker(authRepo, scope)
        val localRepo = object : LibraryRepository by unusedProxy() {
            override fun getWatchHistory(): Flow<List<WatchHistoryItem>> = emptyFlow()
            override fun getPlaylists(): Flow<List<LocalPlaylist>> = emptyFlow()
        }
        return LibraryViewModel(localRepo, authRepository = authRepo, cloudLibraryRepository = cloudRepo, accountSessionTracker = tracker, requestScope = scope)
    }

    private class FakeCloudLibraryRepo : CloudLibraryRepository by unusedProxy() {
        override val cloudMutations: Flow<CloudLibraryMutationEvent> = emptyFlow()
        val watchCalls = mutableListOf<String?>()
        val likePages = mutableListOf<Int>()
        val passiveCalls = mutableListOf<Pair<String?, Boolean>>()
        val activeCalls = mutableListOf<String?>()
        val watchQueue = ArrayDeque<CompletableDeferred<Result<CloudHistoryPage<CloudWatchHistoryItem>>>>()
        val likeQueue = ArrayDeque<CompletableDeferred<Result<CloudHistoryPage<CloudLikeHistoryItem>>>>()
        val passiveQueue = ArrayDeque<CompletableDeferred<Result<CloudHistoryPage<NicoruHistoryItem>>>>()
        val activeQueue = ArrayDeque<CompletableDeferred<Result<CloudHistoryPage<NicoruHistoryItem>>>>()
        val watchLaterQueue = ArrayDeque<CompletableDeferred<Result<List<VideoSummary>>>>()
        val mylistsQueue = ArrayDeque<CompletableDeferred<Result<List<CloudMylist>>>>()
        val mylistVideosQueue = ArrayDeque<CompletableDeferred<Result<List<VideoSummary>>>>()

        override suspend fun getVideoCollection(target: VideoCollectionTarget, sortOrder: VideoSortOrder?, expectedSession: SessionRequestGuard?) = when (target) {
            VideoCollectionTarget.WatchLater -> (watchLaterQueue.removeFirstOrNull()?.await() ?: Result.success(emptyList())).map { testWatchLaterCollection(it) }
            is VideoCollectionTarget.Mylist -> (mylistVideosQueue.removeFirstOrNull()?.await() ?: Result.success(emptyList())).map { testMylistCollection(target.mylistId, it) }
            is VideoCollectionTarget.Series -> Result.success(testSeriesCollection(target.seriesId))
        }
        override suspend fun getMylists(expectedSession: SessionRequestGuard?) =
            mylistsQueue.removeFirstOrNull()?.await() ?: Result.success(emptyList())
        override suspend fun getCloudWatchHistory(cursor: String?, expectedSession: SessionRequestGuard?): Result<CloudHistoryPage<CloudWatchHistoryItem>> {
            watchCalls += cursor
            return watchQueue.removeFirstOrNull()?.await() ?: Result.success(CloudHistoryPage(emptyList()))
        }
        override suspend fun getCloudLikeHistory(page: Int, expectedSession: SessionRequestGuard?): Result<CloudHistoryPage<CloudLikeHistoryItem>> {
            likePages += page
            return likeQueue.removeFirstOrNull()?.await() ?: Result.success(CloudHistoryPage(emptyList()))
        }
        override suspend fun getNicoruReceiveHistory(cursor: String?, byVideoOwner: Boolean, expectedSession: SessionRequestGuard?): Result<CloudHistoryPage<NicoruHistoryItem>> {
            passiveCalls += cursor to byVideoOwner
            return passiveQueue.removeFirstOrNull()?.await() ?: Result.success(CloudHistoryPage(emptyList()))
        }
        override suspend fun getNicoruReceiveCount(expectedSession: SessionRequestGuard?) = Result.success(0)
        override suspend fun getNicoruSendHistory(cursor: String?, expectedSession: SessionRequestGuard?): Result<CloudHistoryPage<NicoruHistoryItem>> {
            activeCalls += cursor
            return activeQueue.removeFirstOrNull()?.await() ?: Result.success(CloudHistoryPage(emptyList()))
        }
    }

    private companion object {
        fun videoSummary(id: String) = VideoSummary(id, id, 10, 0, 0, 0, 60, "", "")
        fun watchItem(id: String) = CloudWatchHistoryItem(id, "2026-01-01T00:00:00Z", 10, videoSummary(id))
        fun likeItem(id: String) = CloudLikeHistoryItem("2026-01-01T00:00:00Z", null, videoSummary(id))
        fun nicoruItem(id: String) = NicoruHistoryItem(id, "comment", 1000L, 1, "", "", false, false, videoSummary("sm_$id"))
        inline fun <reified T> unusedProxy(): T {
            val type = T::class.java
            return type.cast(Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, _ ->
                error("想定外呼び出し: ${method.name}")
            })!!
        }
    }
}
