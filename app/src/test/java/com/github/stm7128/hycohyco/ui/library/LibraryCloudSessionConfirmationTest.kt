package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.domain.model.CloudMylist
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
import java.lang.reflect.Proxy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M68-F7 Step 2（F-B02 / F7-B02, C05, T-02）のセッション世代必須化・一括トークン検証・選択ガード統合テスト。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryCloudSessionConfirmationTest {

    @Test
    fun `F-B02_F7-B02_旧世代で捕捉した単体破壊操作や全消去はアカウント切替や再認証後にAPI送信されない`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val sessionFlow = MutableStateFlow(UserSession(userId = 1L, nickname = "A", userSessionCookie = "user_session=A"))
        val tracker = AccountSessionTracker().apply { bindSessionFlow(sessionFlow, scope) }
        val repo = RecordingGuardRepo()
        val vm = createViewModel(scope, sessionFlow, tracker, repo)

        val genA = vm.uiState.value.sessionGeneration
        assertTrue(genA > 0L)

        // A の状態で開いていた画面／共通アクションシートの世代を捕捉した後、B へ切替
        sessionFlow.value = UserSession(userId = 2L, nickname = "B", userSessionCookie = "user_session=B")
        val genB = vm.uiState.value.sessionGeneration
        assertTrue(genB > genA)
        vm.updateUiState {
            it.copy(
                watchLaterVideos = listOf(summary("smB", cloudItemId = 201L)),
                cloudMylists = listOf(CloudMylist(20L, "Bリスト")),
                activeCloudMylist = CloudMylist(20L, "Bリスト"),
                activeCloudMylistVideos = listOf(summary("smBM", cloudItemId = 202L)),
            )
        }

        // 旧世代 genA のコールバックが確定されても B へは 1 件も送信されない
        vm.clearAllCloudWatchHistory(genA)
        vm.deleteCloudWatchHistoryItem("smB", genA)
        vm.deleteWatchLaterItem("201", genA)
        vm.deleteCloudMylistItem(20L, "202", genA)
        vm.unlikeHistoryVideo("smB", genA)
        vm.deleteNicoruSendHistory("nic-b", genA)
        vm.deleteCloudMylist(20L, genA)
        vm.updateCloudMylist(20L, "X", "", false, genA)
        vm.createCloudMylist("X", "", false, genA)
        assertTrue(repo.invokedGuards.isEmpty())

        // 同一アカウントの明示的再認証 (markExplicitSessionTransition) でも genB は無効化される
        tracker.markExplicitSessionTransition()
        val genBReauth = vm.uiState.value.sessionGeneration
        assertTrue(genBReauth > genB)
        vm.deleteWatchLaterItem("201", genB)
        assertTrue(repo.invokedGuards.isEmpty())

        // 最新世代 genBReauth を渡したときのみ現在セッションの guard で実行される
        vm.deleteWatchLaterItem("201", genBReauth)
        assertEquals(listOf(genBReauth to 2L), repo.invokedGuards.map { it.generation to it.userId })
    }

    @Test
    fun `C05_確認トークン発行後にアカウント切替すると旧トークンの一括削除はAPI送信0件で拒否される`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val sessionFlow = MutableStateFlow(UserSession(userId = 1L, nickname = "A", userSessionCookie = "user_session=A"))
        val tracker = AccountSessionTracker().apply { bindSessionFlow(sessionFlow, scope) }
        val repo = RecordingGuardRepo()
        val vm = createViewModel(scope, sessionFlow, tracker, repo)

        vm.enterSelectionMode(LibrarySelectionScope.WATCH_LATER, setOf("10"), initialKey = "10")
        val staleToken = vm.issueCloudBatchConfirmToken()

        sessionFlow.value = UserSession(userId = 2L, nickname = "B", userSessionCookie = "user_session=B")
        vm.deleteSelectedWatchLaterItems(staleToken, listOf(10L))

        assertTrue(repo.invokedGuards.isEmpty())
    }

    @Test
    fun `T-02_非所有マイリストやニコられた履歴でのenterSelectionModeは本番パスで拒否される`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val sessionFlow = MutableStateFlow(UserSession(userId = 1L, nickname = "A", userSessionCookie = "user_session=A"))
        val tracker = AccountSessionTracker().apply { bindSessionFlow(sessionFlow, scope) }
        val vm = createViewModel(scope, sessionFlow, tracker, RecordingGuardRepo())

        vm.updateUiState {
            it.copy(
                cloudMylists = listOf(CloudMylist(1L, "所有マイリスト")),
                selectedSubTab = LibrarySubTab.HISTORY,
                selectedHistorySubTab = HistorySubTab.CLOUD_NICORU_PASSIVE,
            )
        }

        // 非所有マイリスト (id=999) の選択開始は拒否される
        vm.enterSelectionMode(LibrarySelectionScope.CLOUD_MYLIST_DETAIL, setOf("50"), detailId = "999", initialKey = "50")
        assertFalse(vm.uiState.value.selectionState.isActive)

        // ニコられた履歴タブ上での選択開始は拒否される
        vm.enterSelectionMode(LibrarySelectionScope.CLOUD_NICORU_ACTIVE, setOf("nic-1"), initialKey = "nic-1")
        assertFalse(vm.uiState.value.selectionState.isActive)

        // ニコったタブ＋所有マイリストなら開始可能
        vm.selectHistorySubTab(HistorySubTab.CLOUD_NICORU_ACTIVE)
        vm.enterSelectionMode(LibrarySelectionScope.CLOUD_NICORU_ACTIVE, setOf("nic-1"), initialKey = "nic-1")
        assertTrue(vm.uiState.value.selectionState.isActive)
        vm.exitSelectionMode()

        vm.enterSelectionMode(LibrarySelectionScope.CLOUD_MYLIST_DETAIL, setOf("50"), detailId = "1", initialKey = "50")
        assertTrue(vm.uiState.value.selectionState.isActive)
    }

    private fun createViewModel(
        scope: CoroutineScope,
        sessionFlow: MutableStateFlow<UserSession>,
        tracker: AccountSessionTracker,
        cloudRepo: RecordingGuardRepo,
    ): LibraryViewModel {
        val authRepo = object : AuthRepository {
            override val userSession: Flow<UserSession> = sessionFlow
            override suspend fun importSessionCookie(cookieValue: String) = Result.success(sessionFlow.value)
            override suspend fun refreshProfile() = Result.success(sessionFlow.value)
            override suspend fun logout() { sessionFlow.value = UserSession() }
        }
        val localRepo = object : LibraryRepository by confirmUnusedProxy() {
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

    private class RecordingGuardRepo : CloudLibraryRepository by confirmUnusedProxy() {
        override val cloudMutations: Flow<CloudLibraryMutationEvent> = emptyFlow()
        val invokedGuards = mutableListOf<SessionRequestGuard>()
        private fun record(guard: SessionRequestGuard?): Result<Unit> {
            if (guard != null) invokedGuards += guard
            return Result.success(Unit)
        }
        override suspend fun getVideoCollection(target: VideoCollectionTarget, sortOrder: VideoSortOrder?, expectedSession: SessionRequestGuard?) = Result.success(testWatchLaterCollection())
        override suspend fun getMylists(expectedSession: SessionRequestGuard?) = Result.success(emptyList<CloudMylist>())
        override suspend fun getNicoruSendHistory(cursor: String?, expectedSession: SessionRequestGuard?) =
            Result.success(com.github.stm7128.hycohyco.domain.model.CloudHistoryPage<com.github.stm7128.hycohyco.domain.model.NicoruHistoryItem>(emptyList()))
        override suspend fun createMylist(name: String, description: String, isPublic: Boolean, expectedSession: SessionRequestGuard?): Result<CloudMylist> {
            expectedSession?.let { invokedGuards += it }
            return Result.success(CloudMylist(100L, name))
        }
        override suspend fun updateMylist(mylistId: Long, name: String, description: String, isPublic: Boolean, expectedSession: SessionRequestGuard?) = record(expectedSession)
        override suspend fun deleteMylist(mylistId: Long, expectedSession: SessionRequestGuard?) = record(expectedSession)
        override suspend fun deleteWatchLaterItem(itemId: String, expectedSession: SessionRequestGuard?) = record(expectedSession)
        override suspend fun deleteMylistItem(mylistId: Long, itemId: String, expectedSession: SessionRequestGuard?) = record(expectedSession)
        override suspend fun deleteCloudWatchHistory(videoId: String?, expectedSession: SessionRequestGuard?) = record(expectedSession)
        override suspend fun deleteCloudWatchHistoryVideo(videoId: String, expectedSession: SessionRequestGuard?) = record(expectedSession)
        override suspend fun unlikeCloudVideo(videoId: String, expectedSession: SessionRequestGuard?) = record(expectedSession)
        override suspend fun deleteNicoruSendItem(nicoruId: String, expectedSession: SessionRequestGuard?) = record(expectedSession)
    }

    private fun summary(id: String, cloudItemId: Long) = VideoSummary(id, id, 0, 0, 0, 0, 10, "", "", cloudItemId = cloudItemId)
}

private inline fun <reified T> confirmUnusedProxy(): T = T::class.java.let { t ->
    t.cast(Proxy.newProxyInstance(t.classLoader, arrayOf(t)) { _, m, _ -> error("想定外: ${m.name}") })!!
}
