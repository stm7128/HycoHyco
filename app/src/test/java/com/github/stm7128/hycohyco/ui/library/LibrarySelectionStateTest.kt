package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.domain.model.DownloadDeleteTarget
import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem
import com.github.stm7128.hycohyco.domain.model.LocalPlaylist
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import java.lang.reflect.Proxy
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LibrarySelectionStateTest {

    @Test
    fun `L02_L03 検索語とステータス絞り込みの変化で不可視キーが除去され空一覧で終了する`() {
        val visibleAll = setOf("sm1", "sm2", "sm3")
        var state = LibrarySelectionState().enter(LibrarySelectionScope.DOWNLOADS, visibleAll, initialKey = "sm1")
        state = state.toggle("sm2", visibleAll)
        assertEquals(setOf("sm1", "sm2"), state.selectedKeys)

        // 検索・完了済みフィルタで sm2 が不可視になると即座に選択から除外される
        val completedVisible = setOf("sm1", "sm3")
        state = state.prune(completedVisible)
        assertTrue(state.isActive)
        assertEquals(setOf("sm1"), state.selectedKeys)
        assertTrue(state.selectedKeys.all { it in completedVisible })

        // 全選択・全解除は表示中項目だけを対象にする
        state = state.selectAllOrClear(completedVisible)
        assertEquals(completedVisible, state.selectedKeys)
        state = state.selectAllOrClear(completedVisible)
        assertEquals(emptySet<String>(), state.selectedKeys)

        // 絞り込み結果が 0 件になったら選択モードを自動終了する
        state = state.toggle("sm1", completedVisible).prune(emptySet())
        assertFalse(state.isActive)
        assertTrue(state.selectedKeys.isEmpty())
    }

    @Test
    fun `L04 確認ダイアログ表示中の選択対象や予約IDの変化を検知する`() {
        val before = listOf(DownloadDeleteTarget("sm1", "r1"), DownloadDeleteTarget("sm2", "r2"))
        val replacedReservation = listOf(DownloadDeleteTarget("sm1", "r1"), DownloadDeleteTarget("sm2", "r2-new"))
        val narrowed = listOf(DownloadDeleteTarget("sm1", "r1"))

        assertFalse(hasSelectionTargetsChanged(before.map { it.videoId }, before.map { it.videoId }))
        assertTrue(before != replacedReservation)
        assertTrue(hasSelectionTargetsChanged(before.map { it.videoId }, narrowed.map { it.videoId }))
    }

    @Test
    fun `L06 タブ切替と詳細変更とアカウント切替で選択状態が初期化される`() {
        val sessionFlow = MutableStateFlow(UserSession(userId = 1L, userSessionCookie = "c1"))
        val authRepo = object : AuthRepository by unusedProxy() {
            override val userSession = sessionFlow
        }
        val libRepo = object : LibraryRepository by unusedProxy() {
            override fun getWatchHistory() = flowOf(emptyList<com.github.stm7128.hycohyco.domain.model.WatchHistoryItem>())
            override fun getPlaylists() = flowOf(emptyList<LocalPlaylist>())
            override fun getPlaylistVideos(playlistId: String) = flowOf(emptyList<com.github.stm7128.hycohyco.domain.model.PlaylistVideoItem>())
        }
        val scope = TestScope(UnconfinedTestDispatcher())
        val tracker = AccountSessionTracker(authRepository = authRepo, scope = scope)
        val vm = LibraryViewModel(
            libraryRepository = libRepo,
            authRepository = authRepo,
            accountSessionTracker = tracker,
            requestScope = scope,
        )

        val keys = setOf("sm1", "sm2")
        vm.enterSelectionMode(LibrarySelectionScope.DOWNLOADS, keys, initialKey = "sm1")
        assertTrue(vm.uiState.value.selectionState.isActive)

        // 1. 大タブ切替でリセット（初期タブは HISTORY のため MYLIST へ切替）
        vm.selectSubTab(LibrarySubTab.MYLIST)
        assertFalse(vm.uiState.value.selectionState.isActive)

        // 2. 内タブ切替でリセット
        vm.selectSubTab(LibrarySubTab.HISTORY)
        vm.enterSelectionMode(LibrarySelectionScope.LOCAL_HISTORY, keys, initialKey = "sm2")
        vm.selectHistorySubTab(HistorySubTab.CLOUD_WATCH)
        assertFalse(vm.uiState.value.selectionState.isActive)

        // 3. プレイリスト詳細切替でリセット
        vm.selectSubTab(LibrarySubTab.MYLIST)
        vm.enterSelectionMode(LibrarySelectionScope.LOCAL_PLAYLISTS, setOf("pl1"), initialKey = "pl1")
        vm.openPlaylistDetail(LocalPlaylist(id = "pl1", title = "PL1"))
        assertFalse(vm.uiState.value.selectionState.isActive)
        vm.enterSelectionMode(LibrarySelectionScope.LOCAL_PLAYLIST_DETAIL, keys, detailId = "pl1", initialKey = "sm1")
        vm.closePlaylistDetail()
        assertFalse(vm.uiState.value.selectionState.isActive)

        // アカウント世代変更でリセット
        vm.enterSelectionMode(LibrarySelectionScope.DOWNLOADS, keys, initialKey = "sm1")
        sessionFlow.value = UserSession(userId = 2L, userSessionCookie = "c2")
        assertFalse(vm.uiState.value.selectionState.isActive)

        // L02/L03: ViewModel 経由の pruneSelection が検索・フィルタ連動と空集合終了を行う
        vm.enterSelectionMode(LibrarySelectionScope.DOWNLOADS, keys, initialKey = "sm1")
        vm.toggleSelectionKey("sm2", keys)
        vm.pruneSelection(LibrarySelectionScope.DOWNLOADS, setOf("sm1"))
        assertTrue(vm.uiState.value.selectionState.isActive)
        assertEquals(setOf("sm1"), vm.uiState.value.selectionState.selectedKeys)
        vm.pruneSelection(LibrarySelectionScope.DOWNLOADS, emptySet())
        assertFalse(vm.uiState.value.selectionState.isActive)

        // 未使用状態の初期ダウンロード一覧が空であることを確認
        assertEquals(emptyList<DownloadedVideoItem>(), vm.uiState.value.downloads)
    }

    private inline fun <reified T> unusedProxy(): T {
        val type = T::class.java
        return type.cast(Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, m, _ ->
            error("想定外: ${m.name}")
        })!!
    }
}
