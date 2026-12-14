package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.data.api.NicoApiException
import com.github.stm7128.hycohyco.domain.model.CloudHistoryPage
import com.github.stm7128.hycohyco.domain.model.CloudLikeHistoryItem
import com.github.stm7128.hycohyco.domain.model.CloudWatchHistoryItem
import com.github.stm7128.hycohyco.domain.model.LocalPlaylist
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
import java.io.IOException
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M68-F7 Step 2（F-R01 / F7-R01, F-R02, C10）のタブ移動後自動再読込一元化・失敗抑止・キャンセル部分反映・いいね履歴競合テスト。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryCloudReloadTest {

    @Test
    fun `F-R01_F7-R01_変更中に別未読込タブへ移動し完了すると1回だけ自動取得し二重通信しない`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val repo = FakeReloadRepo()
        val vm = createViewModel(scope, repo)

        // 1. CLOUD_WATCH 取得後、一括削除を開始し、完了前に未読込の CLOUD_LIKE へ移動
        repo.watchQueue += CompletableDeferred(Result.success(CloudHistoryPage(listOf(watchItem("sm1")))))
        vm.selectSubTab(LibrarySubTab.HISTORY)
        vm.selectHistorySubTab(HistorySubTab.CLOUD_WATCH)
        assertEquals(1, repo.watchFetchCalls)

        val deleteGate = CompletableDeferred<Result<Unit>>()
        repo.watchDeleteGates["sm1"] = deleteGate
        vm.enterSelectionMode(LibrarySelectionScope.CLOUD_WATCH_HISTORY, setOf("sm1"), initialKey = "sm1")
        vm.deleteSelectedCloudWatchHistory(vm.issueCloudBatchConfirmToken(), listOf("sm1"))

        vm.selectHistorySubTab(HistorySubTab.CLOUD_LIKE)
        assertEquals(0, repo.likePages.size) // 変更実行中はスキップ

        repo.likeQueue += CompletableDeferred(Result.success(CloudHistoryPage(listOf(likeItem("smLike1")))))
        deleteGate.complete(Result.success(Unit))

        // 完了後、移動先タブ CLOUD_LIKE が 1 回だけ自動取得され、CLOUD_WATCH は二重通信されず dirty に留まる
        assertEquals(listOf(1), repo.likePages)
        assertEquals(1, repo.watchFetchCalls)
        assertTrue(LibrarySelectionScope.CLOUD_WATCH_HISTORY in vm.uiState.value.dirtyCloudScopes)

        // 2. 同一タブ留まりで完了したときは reloadAfterCompletion の 1 回だけ実行し二重通信しない
        repo.likeQueue += CompletableDeferred(Result.success(CloudHistoryPage(emptyList())))
        vm.enterSelectionMode(LibrarySelectionScope.CLOUD_LIKE_HISTORY, setOf("smLike1"), initialKey = "smLike1")
        vm.unlikeSelectedCloudHistory(vm.issueCloudBatchConfirmToken(), listOf("smLike1"))
        assertEquals(listOf(1, 1), repo.likePages)
    }

    @Test
    fun `F-R01_F7-R01_単体失敗429_401_403_通信障害ではロールバックし自動再取得を抑止し手動更新で解除する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val repo = FakeReloadRepo()
        val vm = createViewModel(scope, repo)
        var nowMs = 1_000L
        vm.cloudBatchCoordinator.clockMs = { nowMs }

        repo.watchLaterQueue += CompletableDeferred(Result.success(listOf(summary("sm1", 10L))))
        vm.selectSubTab(LibrarySubTab.MYLIST)
        vm.selectMylistSubTab(MylistSubTab.WATCH_LATER)
        assertEquals(1, repo.watchLaterFetchCalls)

        // 429 失敗 -> 削除項目ロールバック＆再取得 0 回＆別タブ往復でも自動取得抑止
        repo.nextWatchLaterDeleteResult = Result.failure(NicoApiException(429, "limit", retryAfterSeconds = 30L))
        vm.deleteWatchLaterItem("10", vm.uiState.value.sessionGeneration)
        assertEquals(listOf("sm1"), vm.uiState.value.watchLaterVideos.map { it.contentId })
        assertEquals(1, repo.watchLaterFetchCalls)
        vm.selectSubTab(LibrarySubTab.HISTORY)
        vm.selectSubTab(LibrarySubTab.MYLIST)
        assertEquals(1, repo.watchLaterFetchCalls)

        // 429 待機期間中は手動更新でも迂回させず待機メッセージを案内し、経過後は手動更新で解除・再取得される
        vm.refreshCloudData()
        assertEquals(1, repo.watchLaterFetchCalls)
        assertTrue(vm.uiState.value.actionMessage?.contains("30 秒") == true)

        nowMs += 30_000L
        repo.watchLaterQueue += CompletableDeferred(Result.success(listOf(summary("sm1", 10L))))
        vm.refreshCloudData()
        assertEquals(2, repo.watchLaterFetchCalls)

        // 401・403・通信障害 (IOException) の単体失敗でも自動再取得は走らない
        for (err in listOf(NicoApiException(401, "unauth"), NicoApiException(403, "forbidden"), IOException("offline"))) {
            repo.nextWatchLaterDeleteResult = Result.failure(err)
            vm.deleteWatchLaterItem("10", vm.uiState.value.sessionGeneration)
            assertEquals(listOf("sm1"), vm.uiState.value.watchLaterVideos.map { it.contentId })
            assertEquals(2, repo.watchLaterFetchCalls)
            vm.selectSubTab(LibrarySubTab.HISTORY)
            vm.selectSubTab(LibrarySubTab.MYLIST)
            assertEquals(2, repo.watchLaterFetchCalls)
        }
    }

    @Test
    fun `F-R02_同一セッションキャンセル時は途中成功分だけ楽観反映しdirty記録し切替キャンセル時は反映しない`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(backgroundScope.coroutineContext + SupervisorJob() + dispatcher)
        val repo = FakeReloadRepo()
        val vm = createViewModel(scope, repo)
        runCurrent()

        vm.updateUiState {
            it.copy(
                selectedSubTab = LibrarySubTab.MYLIST,
                selectedMylistSubTab = MylistSubTab.WATCH_LATER,
                watchLaterVideos = listOf(summary("sm1", 101L), summary("sm2", 102L), summary("sm3", 103L)),
            )
        }
        val gate2 = CompletableDeferred<Result<Unit>>()
        repo.watchLaterDeleteGates["102"] = gate2
        vm.enterSelectionMode(LibrarySelectionScope.WATCH_LATER, setOf("101", "102", "103"), initialKey = "101")
        vm.deleteSelectedWatchLaterItems(vm.issueCloudBatchConfirmToken(), listOf(101L, 102L, 103L))
        advanceTimeBy(150L)
        runCurrent()

        // 101 は成功、102 送信中に同一セッションのままキャンセル -> 101 だけ除去され WATCH_LATER が dirty 記録
        vm.cloudMutationJob?.cancel()
        runCurrent()
        assertEquals(listOf("sm2", "sm3"), vm.uiState.value.watchLaterVideos.map { it.contentId })
        assertTrue(LibrarySelectionScope.WATCH_LATER in vm.uiState.value.dirtyCloudScopes)
    }

    @Test
    fun `C10_いいね履歴ページング中に一括削除を実行すると追加取得が中断し再取得後にページ番号が1へ整合する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val repo = FakeReloadRepo()
        val vm = createViewModel(scope, repo)

        repo.likeQueue += CompletableDeferred(Result.success(CloudHistoryPage(listOf(likeItem("sm1")), hasNext = true)))
        vm.selectSubTab(LibrarySubTab.HISTORY)
        vm.selectHistorySubTab(HistorySubTab.CLOUD_LIKE)
        assertEquals(1, vm.uiState.value.cloudLikePage)

        val page2Pending = CompletableDeferred<Result<CloudHistoryPage<CloudLikeHistoryItem>>>()
        repo.likeQueue += page2Pending
        vm.loadCloudLikeHistory(reset = false)
        assertTrue(vm.uiState.value.isCloudLikeLoadingMore)

        // 追加取得中に一括削除を実行 -> isCloudLikeLoadingMore 解除、削除後の reset=true で page 1 へ戻る
        repo.likeQueue += CompletableDeferred(Result.success(CloudHistoryPage(emptyList(), hasNext = false)))
        vm.enterSelectionMode(LibrarySelectionScope.CLOUD_LIKE_HISTORY, setOf("sm1"), initialKey = "sm1")
        vm.unlikeSelectedCloudHistory(vm.issueCloudBatchConfirmToken(), listOf("sm1"))
        assertFalse(vm.uiState.value.isCloudLikeLoadingMore)
        assertEquals(listOf(1, 2, 1), repo.likePages)
        assertEquals(1, vm.uiState.value.cloudLikePage)
    }

    private fun createViewModel(scope: CoroutineScope, cloudRepo: FakeReloadRepo): LibraryViewModel {
        val auth = object : AuthRepository by reloadUnusedProxy() {
            override val userSession: Flow<UserSession> = MutableStateFlow(UserSession(userId = 1L, nickname = "A", userSessionCookie = "user_session=A"))
        }
        val local = object : LibraryRepository by reloadUnusedProxy() {
            override fun getWatchHistory(): Flow<List<WatchHistoryItem>> = emptyFlow()
            override fun getPlaylists(): Flow<List<LocalPlaylist>> = emptyFlow()
        }
        return LibraryViewModel(local, authRepository = auth, cloudLibraryRepository = cloudRepo, accountSessionTracker = AccountSessionTracker(auth, scope), requestScope = scope)
    }

    private class FakeReloadRepo : CloudLibraryRepository by reloadUnusedProxy() {
        override val cloudMutations: Flow<CloudLibraryMutationEvent> = emptyFlow()
        var watchFetchCalls = 0
        var watchLaterFetchCalls = 0
        val likePages = mutableListOf<Int>()
        val watchQueue = ArrayDeque<CompletableDeferred<Result<CloudHistoryPage<CloudWatchHistoryItem>>>>()
        val likeQueue = ArrayDeque<CompletableDeferred<Result<CloudHistoryPage<CloudLikeHistoryItem>>>>()
        val watchLaterQueue = ArrayDeque<CompletableDeferred<Result<List<VideoSummary>>>>()
        val watchDeleteGates = mutableMapOf<String, CompletableDeferred<Result<Unit>>>()
        val watchLaterDeleteGates = mutableMapOf<String, CompletableDeferred<Result<Unit>>>()
        var nextWatchLaterDeleteResult: Result<Unit> = Result.success(Unit)

        override suspend fun getVideoCollection(target: VideoCollectionTarget, sortOrder: VideoSortOrder?, expectedSession: SessionRequestGuard?) = when (target) {
            VideoCollectionTarget.WatchLater -> run {
                watchLaterFetchCalls++
                (watchLaterQueue.removeFirstOrNull()?.await() ?: Result.success(emptyList())).map { testWatchLaterCollection(it) }
            }
            is VideoCollectionTarget.Mylist -> Result.success(testMylistCollection(target.mylistId))
            is VideoCollectionTarget.Series -> Result.success(testSeriesCollection(target.seriesId))
        }
        override suspend fun deleteWatchLaterItem(itemId: String, expectedSession: SessionRequestGuard?): Result<Unit> =
            watchLaterDeleteGates[itemId]?.await() ?: nextWatchLaterDeleteResult
        override suspend fun getCloudWatchHistory(cursor: String?, expectedSession: SessionRequestGuard?): Result<CloudHistoryPage<CloudWatchHistoryItem>> {
            watchFetchCalls++
            return watchQueue.removeFirstOrNull()?.await() ?: Result.success(CloudHistoryPage(emptyList()))
        }
        override suspend fun deleteCloudWatchHistoryVideo(videoId: String, expectedSession: SessionRequestGuard?): Result<Unit> =
            watchDeleteGates[videoId]?.await() ?: Result.success(Unit)
        override suspend fun getCloudLikeHistory(page: Int, expectedSession: SessionRequestGuard?): Result<CloudHistoryPage<CloudLikeHistoryItem>> {
            likePages += page
            return likeQueue.removeFirstOrNull()?.await() ?: Result.success(CloudHistoryPage(emptyList()))
        }
        override suspend fun unlikeCloudVideo(videoId: String, expectedSession: SessionRequestGuard?) = Result.success(Unit)
    }

    private fun summary(id: String, cloudItemId: Long = 0L) = VideoSummary(id, id, 0, 0, 0, 0, 60, "", "", cloudItemId = cloudItemId.takeIf { it > 0L })
    private fun watchItem(id: String) = CloudWatchHistoryItem(id, "2026-01-01T00:00:00Z", 0, summary(id))
    private fun likeItem(id: String) = CloudLikeHistoryItem("2026-01-01T00:00:00Z", null, summary(id))
}

private inline fun <reified T> reloadUnusedProxy(): T = T::class.java.let { t ->
    t.cast(Proxy.newProxyInstance(t.classLoader, arrayOf(t)) { _, m, _ -> error("想定外: ${m.name}") })!!
}
