package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.domain.model.ContentTreeRelatives
import com.github.stm7128.hycohyco.domain.model.LocalPlaylist
import com.github.stm7128.hycohyco.domain.model.PlaylistVideoItem
import com.github.stm7128.hycohyco.domain.model.QualityPreference
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.VideoDetail
import com.github.stm7128.hycohyco.domain.model.VideoStreamSession
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.model.VideoTag
import com.github.stm7128.hycohyco.domain.model.WatchHistoryContentType
import com.github.stm7128.hycohyco.domain.model.WatchHistoryDeleteScope
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import com.github.stm7128.hycohyco.domain.repository.VideoRepository
import com.github.stm7128.hycohyco.domain.repository.WatchHistoryLocalProgressStore
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import java.io.IOException
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M68-F6（L07, L10）：ローカル履歴・プレイリスト一括削除の排他制御・キャッシュ/補完世代保護・失敗時維持。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryLocalBatchDeleteTest {

    @Test
    fun `L07_プレイリスト削除はplaylistEdits排他下でpendingOrders無効化とactivePlaylist閉鎖を行う`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(backgroundScope.coroutineContext + dispatcher)
        val repo = FakeLocalLibraryRepo().apply {
            playlistsFlow.value = listOf(LocalPlaylist("pl1", "PL1"), LocalPlaylist("pl2", "PL2"))
            playlistVideosMap["pl1"] = MutableStateFlow(
                listOf(
                    PlaylistVideoItem("pl1", "sm1", "1", "", 1000L, 0, 1L),
                    PlaylistVideoItem("pl1", "sm2", "2", "", 1000L, 1, 2L),
                    PlaylistVideoItem("pl1", "sm3", "3", "", 1000L, 2, 3L),
                ),
            )
        }
        val vm = createViewModel(scope, repo, FakeEnrichVideoRepo())
        runCurrent()

        vm.openPlaylistDetail(LocalPlaylist("pl1", "PL1"))
        runCurrent()
        assertEquals(3, vm.uiState.value.activePlaylistVideos.size)

        // renamePlaylist が playlistEdits を保持している間、一括削除は排他待ちする
        val renameGate = CompletableDeferred<Unit>()
        repo.renameGate = renameGate
        vm.renamePlaylist("pl1", "変更後PL1")
        runCurrent()
        assertTrue(vm.playlistEdits.isLocked)

        vm.pendingPlaylistOrders["pl1"] = listOf("sm2", "sm1", "sm3")
        vm.enterSelectionMode(LibrarySelectionScope.LOCAL_PLAYLIST_DETAIL, setOf("sm1", "sm2", "sm3"), detailId = "pl1", initialKey = "sm1")
        vm.removeSelectedPlaylistVideos("pl1", listOf("sm1", "sm3"))
        runCurrent()
        assertEquals(0, repo.removedPlaylistItemCalls)

        renameGate.complete(Unit)
        runCurrent()
        assertEquals(1, repo.removedPlaylistItemCalls)
        assertFalse("pl1" in vm.pendingPlaylistOrders)
        assertEquals(listOf("sm2" to 0), repo.playlistVideosMap.getValue("pl1").value.map { it.videoId to it.orderIndex })
        assertFalse(vm.uiState.value.selectionState.isActive)

        // activePlaylist 本体の削除時は activePlaylist を閉鎖してキャッシュも破棄する
        vm.videoSummaryCache["sm2"] = VideoSummary("sm2", "2", 1, 0, 0, 0, 10, "", "")
        vm.deleteSelectedPlaylists(listOf("pl1"))
        runCurrent()
        assertNull(vm.uiState.value.activePlaylist)
        assertFalse("sm2" in vm.videoSummaryCache.snapshotKeys())
    }

    @Test
    fun `L10_視聴履歴削除失敗時はキャッシュと選択を維持し成功時は進行中補完をキャンセルして遅延応答を破棄する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val repo = FakeLocalLibraryRepo().apply {
            historyFlow.value = listOf(WatchHistoryItem("sm1", "旧タイトル", "", 60_000L, 0L, 100L))
        }
        val videoRepo = FakeEnrichVideoRepo()
        val pendingSummary = CompletableDeferred<Result<List<VideoSummary>>>()
        videoRepo.nextBatchResult = pendingSummary

        val vm = createViewModel(scope, repo, videoRepo)
        vm.videoSummaryCache["sm1"] = VideoSummary("sm1", "キャッシュ", 10, 0, 0, 0, 60, "", "", ownerName = "投稿者A")

        // 1. 削除失敗時はキャッシュ・選択状態・一覧を維持する
        repo.failHistoryDelete = true
        vm.enterSelectionMode(LibrarySelectionScope.LOCAL_HISTORY, setOf("sm1"), initialKey = "sm1")
        vm.deleteSelectedWatchHistories(listOf("sm1"))
        assertTrue("キャッシュが消されないこと", vm.videoSummaryCache.containsKey("sm1"))
        assertTrue("選択モードを維持すること", vm.uiState.value.selectionState.isActive)
        assertFalse(vm.uiState.value.selectionState.isBusy)

        // 2. 新規履歴で補完中に削除成功すると補完 Job はキャンセルされ、遅延結果が返ってもキャッシュを汚染しない
        repo.historyFlow.value = listOf(WatchHistoryItem("sm2", "未補完", "", 60_000L, 0L, 200L))
        assertTrue(vm.enrichHistoryJob?.isActive == true)
        repo.failHistoryDelete = false
        vm.enterSelectionMode(LibrarySelectionScope.LOCAL_HISTORY, setOf("sm2"), initialKey = "sm2")
        vm.deleteSelectedWatchHistories(listOf("sm2"))

        assertNull(vm.enrichHistoryJob)
        assertFalse(vm.videoSummaryCache.containsKey("sm2"))
        pendingSummary.complete(Result.success(listOf(VideoSummary("sm2", "遅延取得", 50, 0, 0, 0, 60, "", "", ownerName = "遅延") )))
        assertFalse("世代不一致で遅延補完がキャッシュへ混入しないこと", vm.videoSummaryCache.containsKey("sm2"))
    }

    @Test
    fun `F2_一括削除のIO待機中にアカウント切替が起きても新画面のメッセージと選択状態を上書きしない`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val sessionFlow = MutableStateFlow(UserSession(userId = 1L, userSessionCookie = "s1"))
        val auth = object : AuthRepository by localBatchUnusedProxy() {
            override val userSession: Flow<UserSession> = sessionFlow
        }
        val deleteGate = CompletableDeferred<Int>()
        val repo = FakeLocalLibraryRepo().apply {
            historyFlow.value = listOf(WatchHistoryItem("sm1", "タイトル", "", 60_000L, 0L, 100L))
            scopedDeleteGate = deleteGate
        }
        val vm = LibraryViewModel(
            libraryRepository = repo,
            authRepository = auth,
            videoRepository = FakeEnrichVideoRepo(),
            accountSessionTracker = AccountSessionTracker(auth, scope),
            requestScope = scope,
        )
        vm.enterSelectionMode(LibrarySelectionScope.LOCAL_HISTORY, setOf("sm1"), initialKey = "sm1")
        val scopeA = WatchHistoryDeleteScope(accountId = 1L, sessionGeneration = vm.uiState.value.sessionGeneration)
        vm.deleteSelectedWatchHistories(listOf("sm1"), scopeA)
        assertTrue(vm.uiState.value.selectionState.isBusy)

        // IO 待機中に B へ切替
        sessionFlow.value = UserSession(userId = 2L, userSessionCookie = "s2")
        assertFalse(vm.uiState.value.selectionState.isActive)
        assertNull(vm.uiState.value.actionMessage)

        // 旧要求が完了しても新画面の状態を上書きしない
        deleteGate.complete(1)
        assertNull(vm.uiState.value.actionMessage)
    }

    @Test
    fun `F7_切替中は旧履歴を消し遅延通知も破棄する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val sessions = MutableStateFlow(UserSession(userId = 1L, userSessionCookie = "s1"))
        val tracker = AccountSessionTracker().apply { bindSessionFlow(sessions, scope) }
        val repo = FakeLocalLibraryRepo()
        val old = WatchHistoryItem("sm1", "旧履歴", "", 60_000L, 0L, 100L)
        repo.historyFlow.value = listOf(old)
        val vm = LibraryViewModel(repo, accountSessionTracker = tracker, requestScope = scope)
        vm.historyTransformJob?.join()
        assertEquals(listOf(old), vm.uiState.value.filteredHistoryItems)
        val next = kotlinx.coroutines.flow.MutableSharedFlow<List<WatchHistoryItem>>(replay = 1)
        repo.historySource = next
        sessions.value = UserSession(userId = 2L, userSessionCookie = "s2")
        repo.historyFlow.value = listOf(old.copy(title = "遅延"))
        assertTrue(vm.uiState.value.historyItems.isEmpty())
        assertTrue(vm.uiState.value.filteredHistoryItems.isEmpty())
        next.emit(listOf(old.copy(title = "新履歴")))
        vm.historyTransformJob?.join()
        assertEquals("新履歴", vm.uiState.value.filteredHistoryItems.single().title)
    }

    @Test
    fun `F7_投稿者の補完で検索条件を変えずに表示が更新される`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val repo = FakeLocalLibraryRepo()
        repo.historyFlow.value = listOf(WatchHistoryItem("sm1", "動画", "", 60_000L, 0L, 100L))
        val pending = CompletableDeferred<Result<List<VideoSummary>>>()
        val vm = createViewModel(scope, repo, FakeEnrichVideoRepo().apply { nextBatchResult = pending })
        vm.setWatchHistorySearchQuery("投稿者")
        vm.historyTransformJob?.join()
        assertTrue(vm.uiState.value.filteredHistoryItems.isEmpty())
        pending.complete(Result.success(listOf(VideoSummary("sm1", "動画", 50, 0, 0, 0, 60, "", "", ownerName = "投稿者"))))
        vm.historyTransformJob?.join()
        assertEquals("投稿者", vm.uiState.value.filteredHistoryItems.single().ownerName)
    }

    private fun createViewModel(scope: CoroutineScope, repo: FakeLocalLibraryRepo, videoRepo: FakeEnrichVideoRepo): LibraryViewModel {
        val auth = object : AuthRepository by localBatchUnusedProxy() {
            override val userSession: Flow<UserSession> = MutableStateFlow(UserSession(userId = 1L, userSessionCookie = "s1"))
        }
        return LibraryViewModel(
            libraryRepository = repo,
            authRepository = auth,
            videoRepository = videoRepo,
            accountSessionTracker = AccountSessionTracker(auth, scope),
            requestScope = scope,
        )
    }

    private class FakeLocalLibraryRepo : LibraryRepository by localBatchUnusedProxy(), WatchHistoryLocalProgressStore {
        val historyFlow = MutableStateFlow<List<WatchHistoryItem>>(emptyList())
        val playlistsFlow = MutableStateFlow<List<LocalPlaylist>>(emptyList())
        val playlistVideosMap = mutableMapOf<String, MutableStateFlow<List<PlaylistVideoItem>>>()
        var renameGate: CompletableDeferred<Unit>? = null
        var scopedDeleteGate: CompletableDeferred<Int>? = null
        var failHistoryDelete = false
        var removedPlaylistItemCalls = 0

        override suspend fun getLocalLastPosition(videoId: String): Long = 0L
        override suspend fun saveWatchProgressWithType(
            videoId: String, title: String, thumbnailUrl: String, durationMs: Long,
            positionMs: Long, ownerName: String, contentType: WatchHistoryContentType,
        ) = Unit
        override suspend fun deleteWatchHistoryForScope(videoId: String, scope: WatchHistoryDeleteScope): Boolean = true
        override suspend fun deleteWatchHistoriesForScope(videoIds: Collection<String>, scope: WatchHistoryDeleteScope): Int {
            scopedDeleteGate?.let { return it.await() }
            return deleteWatchHistories(videoIds)
        }
        override suspend fun clearAllWatchHistoryForScope(scope: WatchHistoryDeleteScope): Boolean = true
        override suspend fun clearImportedWatchHistory(accountId: Long, expectedSessionGeneration: Long?): Boolean = true

        var historySource: Flow<List<WatchHistoryItem>> = historyFlow
        override fun getWatchHistory(): Flow<List<WatchHistoryItem>> = historySource
        override fun getPlaylists(): Flow<List<LocalPlaylist>> = playlistsFlow
        override fun getPlaylistVideos(playlistId: String): Flow<List<PlaylistVideoItem>> =
            playlistVideosMap.getOrPut(playlistId) { MutableStateFlow(emptyList()) }

        override suspend fun renamePlaylist(playlistId: String, newTitle: String) {
            renameGate?.await()
        }

        override suspend fun deleteWatchHistories(videoIds: Collection<String>): Int {
            if (failHistoryDelete) throw IOException("SQLite 削除失敗")
            val idSet = videoIds.toSet()
            historyFlow.value = historyFlow.value.filterNot { it.videoId in idSet }
            return idSet.size
        }

        override suspend fun deletePlaylists(playlistIds: Collection<String>): Int {
            val idSet = playlistIds.toSet()
            playlistsFlow.value = playlistsFlow.value.filterNot { it.id in idSet }
            return idSet.size
        }

        override suspend fun removeVideosFromPlaylist(playlistId: String, videoIds: Collection<String>): Int {
            removedPlaylistItemCalls++
            val flow = playlistVideosMap.getOrPut(playlistId) { MutableStateFlow(emptyList()) }
            val next = flow.value.filterNot { it.videoId in videoIds }.mapIndexed { idx, item -> item.copy(orderIndex = idx) }
            flow.value = next
            return videoIds.size
        }
    }

    private class FakeEnrichVideoRepo : VideoRepository by localBatchUnusedProxy() {
        var nextBatchResult: CompletableDeferred<Result<List<VideoSummary>>>? = null
        override suspend fun getVideoSummaries(videoIds: List<String>) =
            nextBatchResult?.await() ?: Result.success(emptyList())
        override suspend fun getVideoDetail(videoId: String, expectedSession: SessionRequestGuard?) =
            Result.success(VideoDetail(videoId, videoId, "", 10L, "", 1L, 0L, 0L, 0L, ownerName = "u"))
        override suspend fun getStreamSession(videoId: String, preferredQualityId: String?, qualityPreference: QualityPreference, expectedSession: SessionRequestGuard?) =
            Result.success(VideoStreamSession(videoId, "", "", "", ""))
        override suspend fun getRecommendVideos(videoId: String, expectedSession: SessionRequestGuard?) = Result.success(emptyList<VideoSummary>())
        override suspend fun getContentTreeRelatives(videoId: String, limit: Int) = Result.success(ContentTreeRelatives())
        override suspend fun enrichTagsWithNicodic(tags: List<VideoTag>) = tags
    }

}

private inline fun <reified T> localBatchUnusedProxy(): T = T::class.java.let { t ->
    t.cast(Proxy.newProxyInstance(t.classLoader, arrayOf(t)) { _, m, _ -> error("想定外: ${m.name}") })!!
}

private fun <T : Any> com.github.stm7128.hycohyco.ui.common.BoundedSummaryCache<T>.snapshotKeys(): Set<String> =
    listOf("sm1", "sm2", "sm3").filter { containsKey(it) }.toSet()
