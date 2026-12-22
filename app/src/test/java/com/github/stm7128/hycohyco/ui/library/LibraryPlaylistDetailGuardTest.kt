package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.domain.model.ContentTreeRelatives
import com.github.stm7128.hycohyco.domain.model.LocalPlaylist
import com.github.stm7128.hycohyco.domain.model.PlaylistVideoItem
import com.github.stm7128.hycohyco.domain.model.QualityPreference
import com.github.stm7128.hycohyco.domain.model.VideoDetail
import com.github.stm7128.hycohyco.domain.model.VideoStreamSession
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.model.VideoTag
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import com.github.stm7128.hycohyco.domain.repository.VideoRepository
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M75 第2段階（R03）：ローカルプレイリスト詳細由来の編集・削除における対象再照合と競合保護の回帰テスト。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryPlaylistDetailGuardTest {

    @Test
    fun `詳細由来の名前変更は閉じた後やロック待機中の切替後に書き込まない`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + StandardTestDispatcher(testScheduler))
        val repo = GuardTestRepository()
        val vm = LibraryViewModel(repo, requestScope = scope)
        runCurrent()

        val plA = LocalPlaylist("plA", "A")
        val plB = LocalPlaylist("plB", "B")
        repo.playlistsFlow.value = listOf(plA, plB)

        // 1. 閉じた後は書き込まない
        vm.renamePlaylist("plA", "変更1", expectedActivePlaylistId = "plA")
        runCurrent()
        assertTrue(repo.renameCalls.isEmpty())

        // 2. ロック待機中に A -> B へ切り替えた後は書き込まない
        vm.openPlaylistDetail(plA)
        runCurrent()
        val gate = CompletableDeferred<Unit>()
        repo.orderGate = gate
        vm.movePlaylistVideo("plA", 0, 1)
        runCurrent()
        assertTrue(vm.playlistEdits.isLocked)

        vm.renamePlaylist("plA", "遅延変更", expectedActivePlaylistId = "plA")
        runCurrent()
        vm.openPlaylistDetail(plB)
        runCurrent()
        gate.complete(Unit)
        runCurrent()
        assertTrue(repo.renameCalls.isEmpty())

        // 3. B が開いたまま一致していれば通常成功する
        vm.renamePlaylist("plB", "新B", expectedActivePlaylistId = "plB")
        runCurrent()
        assertEquals(listOf("plB" to "新B"), repo.renameCalls)
        assertEquals("新B", vm.uiState.value.activePlaylist?.title)
    }

    @Test
    fun `単体削除は同じ動画が別一覧にあってもロック待機中の切替後に書き込まない`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + StandardTestDispatcher(testScheduler))
        val repo = GuardTestRepository()
        val vm = LibraryViewModel(repo, requestScope = scope)
        runCurrent()

        val plA = LocalPlaylist("plA", "A")
        val plB = LocalPlaylist("plB", "B")
        repo.playlistsFlow.value = listOf(plA, plB)
        vm.openPlaylistDetail(plA)
        runCurrent()
        vm.videoSummaryCache["sm1"] = summary("sm1")

        // ロック待機中に A -> B（どちらも sm1 を含む）へ切り替える
        val gate = CompletableDeferred<Unit>()
        repo.orderGate = gate
        vm.movePlaylistVideo("plA", 0, 1)
        runCurrent()

        vm.removeVideoFromPlaylist("plA", "sm1")
        runCurrent()
        vm.openPlaylistDetail(plB)
        runCurrent()
        gate.complete(Unit)
        runCurrent()

        assertTrue(repo.singleRemoveCalls.isEmpty())
        assertTrue("中止時はキャッシュを無効化しない", vm.videoSummaryCache.containsKey("sm1"))

        // B 上で一致していれば通常削除される
        vm.removeVideoFromPlaylist("plB", "sm1")
        runCurrent()
        assertEquals(listOf("plB" to "sm1"), repo.singleRemoveCalls)
    }

    @Test
    fun `一括削除はロック待機中の切替で書き込みを中止し元のbusyを解消する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + StandardTestDispatcher(testScheduler))
        val repo = GuardTestRepository()
        val vm = LibraryViewModel(repo, requestScope = scope)
        runCurrent()

        val plA = LocalPlaylist("plA", "A")
        val plB = LocalPlaylist("plB", "B")
        vm.openPlaylistDetail(plA)
        runCurrent()

        // ロック取得中に一括削除を待機させ、その後 B へ切り替える
        val gate = CompletableDeferred<Unit>()
        repo.orderGate = gate
        vm.movePlaylistVideo("plA", 0, 1)
        runCurrent()

        vm.enterSelectionMode(LibrarySelectionScope.LOCAL_PLAYLIST_DETAIL, setOf("sm1"), detailId = "plA", initialKey = "sm1")
        vm.removeSelectedPlaylistVideos("plA", listOf("sm1"))
        runCurrent()
        assertTrue(vm.uiState.value.selectionState.isBusy)

        vm.openPlaylistDetail(plB)
        runCurrent()
        gate.complete(Unit)
        runCurrent()

        assertTrue("ロック待機中に切り替えたため書き込まない", repo.batchRemoveCalls.isEmpty())
        assertFalse("中止後に元の busy が解消される", vm.uiState.value.selectionState.isBusy)
        assertFalse("中止後に元の選択モードが解除される", vm.uiState.value.selectionState.isActive)
    }

    @Test
    fun `一括削除の実行開始後に別一覧へ切り替えても新一覧の補完処理をキャンセルしない`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + StandardTestDispatcher(testScheduler))
        val repo = GuardTestRepository()
        val batchGate = CompletableDeferred<Int>()
        repo.batchRemoveGate = batchGate
        val enrichGate = CompletableDeferred<Result<List<VideoSummary>>>()
        val videoRepo = GuardVideoRepository(enrichGate)
        val vm = LibraryViewModel(repo, videoRepository = videoRepo, requestScope = scope)
        runCurrent()

        val plA = LocalPlaylist("plA", "A")
        val plB = LocalPlaylist("plB", "B")
        vm.openPlaylistDetail(plA)
        runCurrent()

        vm.enterSelectionMode(LibrarySelectionScope.LOCAL_PLAYLIST_DETAIL, setOf("sm1"), detailId = "plA", initialKey = "sm1")
        vm.removeSelectedPlaylistVideos("plA", listOf("sm1"))
        runCurrent()
        assertEquals(1, repo.batchRemoveCalls.size)
        assertTrue(vm.uiState.value.selectionState.isBusy)

        // 実行開始後に B へ切り替え、B の補完処理が開始される状態を作る
        vm.openPlaylistDetail(plB)
        runCurrent()
        val bEnrichJob = vm.enrichPlaylistJob
        assertTrue("B の補完処理が進行中であること", bEnrichJob?.isActive == true)

        // A の削除が遅延完了する
        batchGate.complete(1)
        runCurrent()

        assertTrue("B の補完処理がキャンセルされないこと", bEnrichJob?.isActive == true)
        assertFalse("A の busy が解消されること", vm.uiState.value.selectionState.isBusy)
    }

    private class GuardTestRepository : LibraryRepository by unusedProxy() {
        val playlistsFlow = MutableStateFlow<List<LocalPlaylist>>(emptyList())
        val videosByPlaylist = mutableMapOf(
            "plA" to MutableStateFlow(listOf(item("plA", "sm1", 0), item("plA", "sm2", 1))),
            "plB" to MutableStateFlow(listOf(item("plB", "sm1", 0), item("plB", "sm3", 1))),
        )
        val renameCalls = mutableListOf<Pair<String, String>>()
        val singleRemoveCalls = mutableListOf<Pair<String, String>>()
        val batchRemoveCalls = mutableListOf<Pair<String, List<String>>>()
        var orderGate: CompletableDeferred<Unit>? = null
        var batchRemoveGate: CompletableDeferred<Int>? = null

        override fun getWatchHistory() = emptyFlow<List<WatchHistoryItem>>()
        override fun getPlaylists() = playlistsFlow
        override fun getPlaylistVideos(playlistId: String) =
            videosByPlaylist.getOrPut(playlistId) { MutableStateFlow(emptyList()) }

        override suspend fun renamePlaylist(playlistId: String, newTitle: String) {
            renameCalls += playlistId to newTitle
            playlistsFlow.value = playlistsFlow.value.map { if (it.id == playlistId) it.copy(title = newTitle) else it }
        }

        override suspend fun updatePlaylistOrder(playlistId: String, orderedVideoIds: List<String>) {
            orderGate?.await()
        }

        override suspend fun removeVideoFromPlaylist(playlistId: String, videoId: String) {
            singleRemoveCalls += playlistId to videoId
        }

        override suspend fun removeVideosFromPlaylist(playlistId: String, videoIds: Collection<String>): Int {
            batchRemoveCalls += playlistId to videoIds.toList()
            return batchRemoveGate?.await() ?: videoIds.size
        }
    }

    private class GuardVideoRepository(
        private val pending: CompletableDeferred<Result<List<VideoSummary>>>,
    ) : VideoRepository by unusedProxy() {
        override suspend fun getVideoSummaries(videoIds: List<String>) = pending.await()
        override suspend fun getVideoDetail(videoId: String, expectedSession: SessionRequestGuard?) =
            Result.success(VideoDetail(videoId, videoId, "", 10L, "", 1L, 0L, 0L, 0L, ownerName = "u"))
        override suspend fun getStreamSession(videoId: String, preferredQualityId: String?, qualityPreference: QualityPreference, expectedSession: SessionRequestGuard?) =
            Result.success(VideoStreamSession(videoId, "", "", "", ""))
        override suspend fun getRecommendVideos(videoId: String, expectedSession: SessionRequestGuard?) = Result.success(emptyList<VideoSummary>())
        override suspend fun getContentTreeRelatives(videoId: String, limit: Int) = Result.success(ContentTreeRelatives())
        override suspend fun enrichTagsWithNicodic(tags: List<VideoTag>) = tags
    }

    private companion object {
        fun item(playlistId: String, videoId: String, index: Int) =
            PlaylistVideoItem(playlistId = playlistId, videoId = videoId, title = videoId, thumbnailUrl = "", durationMs = 0, orderIndex = index)

        fun summary(videoId: String) =
            VideoSummary(videoId, videoId, 10, 0, 0, 0, 60, "", "", ownerName = "投稿者")
    }
}

private inline fun <reified T> unusedProxy(): T = T::class.java.let { type ->
    type.cast(Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, _ ->
        error("想定外: ${method.name}")
    })!!
}
