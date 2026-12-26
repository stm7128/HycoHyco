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
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryRepository
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import com.github.stm7128.hycohyco.ui.common.shouldAutoLoadMore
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
 * M68-F3 回帰テスト（FR-13〜FR-18）：
 * アカウント切替時の一括選択解除、開始前キャンセル時の Mutex 解放、ロード競合/429 抑止、単体・一括排他と ID 検証。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryCloudBatchViewModelTest {

    @Test
    fun `FR-13_FR-14_一括削除中のアカウント切替でクラウド選択状態が強制解除され旧応答が新セッションへ漏れない`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val repo = FakeBatchCloudRepo()
        val auth = FakeSwitchAuthRepo(UserSession(userId = 1L, nickname = "UserA", userSessionCookie = "user_session=A"))
        val vm = createViewModel(scope, repo, auth)

        val firstGate = CompletableDeferred<Result<Unit>>()
        repo.watchLaterDeleteGates["101"] = firstGate

        vm.enterSelectionMode(LibrarySelectionScope.WATCH_LATER, setOf("101", "102"), initialKey = "101")
        vm.toggleSelectionKey("102", setOf("101", "102"))
        val tokenA = vm.issueCloudBatchConfirmToken()
        vm.deleteSelectedWatchLaterItems(tokenA, listOf(101L, 102L))
        assertTrue(vm.uiState.value.selectionState.isBusy)
        assertEquals(listOf("101"), repo.deletedWatchLaterIds)

        // アカウント A -> B 切替：クラウド選択は即座に強制リセットされ、2 件目へ進まない
        auth.sessionFlow.value = UserSession(userId = 2L, nickname = "UserB", userSessionCookie = "user_session=B")
        assertFalse(vm.uiState.value.selectionState.isBusy)
        assertFalse(vm.uiState.value.selectionState.isActive)

        // 遅延完了が返っても B 側状態は汚染されない
        firstGate.complete(Result.success(Unit))
        assertFalse(vm.uiState.value.selectionState.isBusy)
        assertEquals(listOf("101"), repo.deletedWatchLaterIds)

        // 新アカウント B で再び選択モードへ入り操作できる
        vm.enterSelectionMode(LibrarySelectionScope.WATCH_LATER, setOf("201"), initialKey = "201")
        assertTrue(vm.uiState.value.selectionState.isActive)
        val tokenB = vm.issueCloudBatchConfirmToken()
        vm.deleteSelectedWatchLaterItems(tokenB, listOf(201L))
        assertEquals(listOf("101", "201"), repo.deletedWatchLaterIds)
    }

    @Test
    fun `FR-13b_クラウド外ローカル選択のisBusyはセッション切替で消去されない`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val auth = FakeSwitchAuthRepo(UserSession(userId = 1L, nickname = "A", userSessionCookie = "user_session=A"))
        val vm = createViewModel(scope, FakeBatchCloudRepo(), auth)

        vm.enterSelectionMode(LibrarySelectionScope.DOWNLOADS, setOf("sm1"), initialKey = "sm1")
        vm.updateUiState { it.copy(selectionState = it.selectionState.copy(isBusy = true)) }
        auth.sessionFlow.value = UserSession(userId = 2L, nickname = "B", userSessionCookie = "user_session=B")

        assertTrue(vm.uiState.value.selectionState.isBusy)
        assertEquals(LibrarySelectionScope.DOWNLOADS, vm.uiState.value.selectionState.scope)
    }

    @Test
    fun `FR-15_クラウド操作のキャンセル後もMutexとisBusyが解放され後続操作を実行できる`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(backgroundScope.coroutineContext + SupervisorJob() + dispatcher)
        val repo = FakeBatchCloudRepo()
        val auth = FakeSwitchAuthRepo(UserSession(userId = 1L, nickname = "UserA", userSessionCookie = "user_session=A"))
        val vm = createViewModel(scope, repo, auth)
        runCurrent()

        val stalled = CompletableDeferred<Result<Unit>>()
        repo.watchLaterDeleteGates["101"] = stalled
        vm.enterSelectionMode(LibrarySelectionScope.WATCH_LATER, setOf("101", "102"), initialKey = "101")
        val token1 = vm.issueCloudBatchConfirmToken()
        vm.deleteSelectedWatchLaterItems(token1, listOf(101L, 102L))
        assertTrue(vm.cloudBatchCoordinator.mutationMutex.isLocked)

        vm.cloudMutationJob?.cancel()
        runCurrent()
        assertFalse(vm.cloudBatchCoordinator.mutationMutex.isLocked)
        assertFalse(vm.cloudBatchCoordinator.isMutationRunning)
        assertFalse(vm.uiState.value.selectionState.isBusy)

        val token2 = vm.issueCloudBatchConfirmToken()
        vm.deleteSelectedWatchLaterItems(token2, listOf(102L))
        runCurrent()
        assertEquals(listOf("101", "102"), repo.deletedWatchLaterIds)
        assertFalse(vm.cloudBatchCoordinator.mutationMutex.isLocked)
    }

    @Test
    fun `FR-16_一括削除開始で進行中ロードを解除し別タブ遷移時は戻り時に1回だけ再取得する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val repo = FakeBatchCloudRepo()
        val auth = FakeSwitchAuthRepo(UserSession(userId = 1L, nickname = "UserA", userSessionCookie = "user_session=A"))
        val vm = createViewModel(scope, repo, auth)

        val watchPending = CompletableDeferred<Result<CloudHistoryPage<CloudWatchHistoryItem>>>()
        repo.watchQueue += watchPending
        vm.selectSubTab(LibrarySubTab.HISTORY)
        vm.selectHistorySubTab(HistorySubTab.CLOUD_WATCH)
        assertTrue(vm.uiState.value.isCloudWatchLoading)

        val deleteGate = CompletableDeferred<Result<Unit>>()
        repo.historyDeleteGates["sm1"] = deleteGate
        vm.enterSelectionMode(LibrarySelectionScope.CLOUD_WATCH_HISTORY, setOf("sm1"), initialKey = "sm1")
        val token = vm.issueCloudBatchConfirmToken()
        vm.deleteSelectedCloudWatchHistory(token, listOf("sm1"))
        assertFalse(vm.uiState.value.isCloudWatchLoading)

        // 一括削除中にローカル履歴へ移動してから完了 -> 別タブ移動時は dirtyCloudScopes へ記録
        vm.selectHistorySubTab(HistorySubTab.LOCAL)
        val callsBeforeDone = repo.watchFetchCalls
        deleteGate.complete(Result.success(Unit))
        assertEquals(callsBeforeDone, repo.watchFetchCalls)
        assertTrue(LibrarySelectionScope.CLOUD_WATCH_HISTORY in vm.uiState.value.dirtyCloudScopes)

        // 再表示時に 1 回だけ再取得され、dirty フラグが消える
        repo.watchQueue += CompletableDeferred(Result.success(CloudHistoryPage(emptyList())))
        vm.selectHistorySubTab(HistorySubTab.CLOUD_WATCH)
        assertEquals(callsBeforeDone + 1, repo.watchFetchCalls)
        assertFalse(LibrarySelectionScope.CLOUD_WATCH_HISTORY in vm.uiState.value.dirtyCloudScopes)
    }

    @Test
    fun `FR-17_429クールダウン中は自動ページングを抑止し経過後または手動更新で解除する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val repo = FakeBatchCloudRepo()
        val auth = FakeSwitchAuthRepo(UserSession(userId = 1L, nickname = "UserA", userSessionCookie = "user_session=A"))
        val vm = createViewModel(scope, repo, auth)
        var nowMs = 10_000L
        vm.cloudBatchCoordinator.clockMs = { nowMs }

        repo.watchQueue += CompletableDeferred(Result.success(CloudHistoryPage(listOf(watchItem("sm1"), watchItem("sm2")), nextCursor = "c1")))
        vm.selectSubTab(LibrarySubTab.HISTORY)
        vm.selectHistorySubTab(HistorySubTab.CLOUD_WATCH)

        repo.historyDeleteGates["sm2"] = CompletableDeferred(
            Result.failure(NicoApiException(429, "rate limit", retryAfterSeconds = 30L)),
        )
        vm.enterSelectionMode(LibrarySelectionScope.CLOUD_WATCH_HISTORY, setOf("sm1", "sm2"), initialKey = "sm2")
        val token = vm.issueCloudBatchConfirmToken()
        vm.deleteSelectedCloudWatchHistory(token, listOf("sm2"))

        assertFalse(isCloudScopeAutoLoadAllowed(vm.uiState.value, LibrarySelectionScope.CLOUD_WATCH_HISTORY, nowMs + 1_000L))
        assertFalse(shouldAutoLoadMore(isNearBottom = true, hasMore = true, isLoadingMore = false, loadMoreError = null, enabled = false))
        assertTrue(isCloudScopeAutoLoadAllowed(vm.uiState.value, LibrarySelectionScope.CLOUD_WATCH_HISTORY, nowMs + 30_000L))

        repo.watchQueue += CompletableDeferred(Result.success(CloudHistoryPage(emptyList())))
        vm.loadCloudWatchHistory(reset = true)
        assertTrue(isCloudScopeAutoLoadAllowed(vm.uiState.value, LibrarySelectionScope.CLOUD_WATCH_HISTORY, nowMs + 1_000L))
    }

    @Test
    fun `FR-18_一括中の単体変更を排他拒否し不正な数値動画IDでの単体削除は送信しない`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val repo = FakeBatchCloudRepo()
        val auth = FakeSwitchAuthRepo(UserSession(userId = 1L, nickname = "UserA", userSessionCookie = "user_session=A"))
        val vm = createViewModel(scope, repo, auth)

        val gate = CompletableDeferred<Result<Unit>>()
        repo.watchLaterDeleteGates["101"] = gate
        vm.enterSelectionMode(LibrarySelectionScope.WATCH_LATER, setOf("101", "102"), initialKey = "101")
        val token = vm.issueCloudBatchConfirmToken()
        vm.deleteSelectedWatchLaterItems(token, listOf(101L, 102L))

        // 進行中に単体削除・マイリスト作成を試行しても横取りせず拒否される
        val gen = vm.uiState.value.sessionGeneration
        vm.deleteWatchLaterItem("999", gen)
        vm.createCloudMylist("Test", "", false, gen)
        vm.unlikeHistoryVideo("sm1", gen)
        vm.deleteNicoruSendHistory("nic1", gen)
        assertEquals(listOf("101"), repo.deletedWatchLaterIds)
        assertEquals(0, repo.mylistCreateCalls)
        assertEquals("他のクラウド操作を実行中です", vm.uiState.value.actionMessage)

        gate.complete(Result.success(Unit))
        advanceTimeBy(200L)
        assertEquals(listOf("101", "102"), repo.deletedWatchLaterIds)

        // N-07: cloudItemId 欠落の数値 contentId("12345") や "0" / "" は API 呼び出し 0 回で拒否
        val countBeforeInvalid = repo.deletedWatchLaterIds.size
        vm.updateUiState {
            it.copy(watchLaterVideos = listOf(VideoSummary("12345", "数値動画ID", 0, 0, 0, 0, 10, "", "", cloudItemId = null)))
        }
        vm.deleteWatchLaterItem("12345", gen)
        vm.deleteWatchLaterItem("0", gen)
        vm.deleteWatchLaterItem("sm12345", gen)
        vm.deleteCloudMylistItem(1L, "0", gen)
        assertEquals(countBeforeInvalid, repo.deletedWatchLaterIds.size)
        assertEquals(0, repo.deletedMylistItemIds.size)
        assertEquals("アイテム ID 未取得のため一覧を更新してください", vm.uiState.value.actionMessage)
    }

    private fun createViewModel(
        scope: CoroutineScope,
        cloudRepo: FakeBatchCloudRepo,
        authRepo: FakeSwitchAuthRepo,
    ): LibraryViewModel {
        val tracker = AccountSessionTracker(authRepo, scope)
        val localRepo = object : LibraryRepository by unusedProxy() {
            override fun getWatchHistory(): Flow<List<WatchHistoryItem>> = emptyFlow()
            override fun getPlaylists(): Flow<List<LocalPlaylist>> = emptyFlow()
        }
        return LibraryViewModel(
            libraryRepository = localRepo,
            authRepository = authRepo,
            cloudLibraryRepository = cloudRepo,
            accountSessionTracker = tracker,
            requestScope = scope,
        )
    }

    private class FakeSwitchAuthRepo(initial: UserSession) : AuthRepository {
        val sessionFlow = MutableStateFlow(initial)
        override val userSession: Flow<UserSession> = sessionFlow
        override suspend fun importSessionCookie(cookieValue: String) = Result.success(sessionFlow.value)
        override suspend fun refreshProfile() = Result.success(sessionFlow.value)
        override suspend fun logout() { sessionFlow.value = UserSession() }
    }

    private class FakeBatchCloudRepo : CloudLibraryRepository by unusedProxy() {
        override val cloudMutations: Flow<CloudLibraryMutationEvent> = emptyFlow()
        val deletedWatchLaterIds = mutableListOf<String>()
        val deletedMylistItemIds = mutableListOf<String>()
        val watchLaterDeleteGates = mutableMapOf<String, CompletableDeferred<Result<Unit>>>()
        val historyDeleteGates = mutableMapOf<String, CompletableDeferred<Result<Unit>>>()
        val watchQueue = ArrayDeque<CompletableDeferred<Result<CloudHistoryPage<CloudWatchHistoryItem>>>>()
        var watchFetchCalls = 0
        var mylistCreateCalls = 0

        override suspend fun getVideoCollection(target: VideoCollectionTarget, sortOrder: VideoSortOrder?, expectedSession: SessionRequestGuard?) = Result.success(testWatchLaterCollection())
        override suspend fun getMylists(expectedSession: SessionRequestGuard?) = Result.success(emptyList<CloudMylist>())
        override suspend fun createMylist(name: String, description: String, isPublic: Boolean, expectedSession: SessionRequestGuard?): Result<CloudMylist> {
            mylistCreateCalls++
            return Result.success(CloudMylist(1L, name))
        }
        override suspend fun deleteWatchLaterItem(itemId: String, expectedSession: SessionRequestGuard?): Result<Unit> {
            deletedWatchLaterIds += itemId
            return watchLaterDeleteGates[itemId]?.await() ?: Result.success(Unit)
        }
        override suspend fun deleteMylistItem(mylistId: Long, itemId: String, expectedSession: SessionRequestGuard?): Result<Unit> {
            deletedMylistItemIds += itemId
            return Result.success(Unit)
        }
        override suspend fun getCloudWatchHistory(cursor: String?, expectedSession: SessionRequestGuard?): Result<CloudHistoryPage<CloudWatchHistoryItem>> {
            watchFetchCalls++
            return watchQueue.removeFirstOrNull()?.await() ?: Result.success(CloudHistoryPage(emptyList()))
        }
        override suspend fun deleteCloudWatchHistoryVideo(videoId: String, expectedSession: SessionRequestGuard?): Result<Unit> =
            historyDeleteGates[videoId]?.await() ?: Result.success(Unit)
        override suspend fun unlikeCloudVideo(videoId: String, expectedSession: SessionRequestGuard?): Result<Unit> = Result.success(Unit)
        override suspend fun deleteNicoruSendItem(nicoruId: String, expectedSession: SessionRequestGuard?): Result<Unit> = Result.success(Unit)
    }

    private companion object {
        fun watchItem(id: String) = CloudWatchHistoryItem(
            id, "2026-01-01T00:00:00Z", 10,
            VideoSummary(id, id, 10, 0, 0, 0, 60, "", ""),
        )
        inline fun <reified T> unusedProxy(): T {
            val type = T::class.java
            return type.cast(Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, m, _ ->
                error("想定外呼び出し: ${m.name}")
            })!!
        }
    }
}
