package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.domain.model.LocalPlaylist
import com.github.stm7128.hycohyco.domain.model.PlaylistVideoItem
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem
import com.github.stm7128.hycohyco.domain.repository.LibraryRepository
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class LocalPlaylistEditTest {
    @Test
    fun `範囲内の移動で順序を振り直し範囲外と同位置は無操作になる`() {
        val items = listOf(item("A", 3), item("B", 7), item("C", 8))
        val moved = movePlaylistItem(items, 0, 2)
        assertEquals(listOf("B", "C", "A"), moved.map { it.videoId })
        assertEquals(listOf(0, 1, 2), moved.map { it.orderIndex })
        assertSame(items, movePlaylistItem(items, 0, -1))
        assertSame(items, movePlaylistItem(items, 3, 1))
        assertSame(items, movePlaylistItem(items, 1, 1))
    }

    @Test
    fun `名前変更は空白を拒否し詳細と一覧へ反映する`() = runBlocking {
        val repository = PlaylistStub()
        val scope = CoroutineScope(coroutineContext + Job())
        try {
            val model = LibraryViewModel(repository, requestScope = scope)
            model.openPlaylistDetail(repository.playlistState.value.single())
            yield()
            model.renamePlaylist("一覧", "　 ")
            model.renamePlaylist("一覧", " 新しい名前 ")
            yield()
            assertEquals(listOf("新しい名前"), repository.savedTitles)
            assertEquals("新しい名前", model.uiState.value.activePlaylist?.title)
            assertEquals("新しい名前", model.uiState.value.playlists.single().title)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `並び順を即時表示し保存失敗時は保存済みに戻す`() = runBlocking {
        val repository = PlaylistStub()
        val scope = CoroutineScope(coroutineContext + Job())
        try {
            val model = LibraryViewModel(repository, requestScope = scope)
            model.openPlaylistDetail(repository.playlistState.value.single())
            yield()
            model.movePlaylistVideo("別の一覧", 0, 1)
            model.movePlaylistVideo("一覧", 0, 1)
            assertEquals(listOf("B", "A"), model.uiState.value.activePlaylistVideos.map { it.videoId })
            yield()
            assertEquals(listOf(listOf("B", "A")), repository.savedOrders)
            repository.orderResult.completeExceptionally(IllegalStateException("保存失敗"))
            yield()
            assertEquals(listOf("A", "B"), model.uiState.value.activePlaylistVideos.map { it.videoId })
            assertEquals("プレイリストの並び替えを保存できませんでした", model.uiState.value.actionMessage)
        } finally {
            scope.cancel()
        }
    }

    private class PlaylistStub : LibraryRepository by unusedRepository() {
        val playlistState = MutableStateFlow(listOf(LocalPlaylist("一覧", "元の名前")))
        val savedTitles = mutableListOf<String>()
        val savedOrders = mutableListOf<List<String>>()
        val orderResult = CompletableDeferred<Unit>()

        override fun getWatchHistory() = emptyFlow<List<WatchHistoryItem>>()
        override fun getPlaylists() = playlistState
        override fun getPlaylistVideos(playlistId: String) = MutableStateFlow(listOf(item("A", 0), item("B", 1)))
        override suspend fun renamePlaylist(playlistId: String, newTitle: String) {
            savedTitles += newTitle
            playlistState.value = playlistState.value.map { if (it.id == playlistId) it.copy(title = newTitle) else it }
        }
        override suspend fun updatePlaylistOrder(playlistId: String, orderedVideoIds: List<String>) {
            savedOrders += orderedVideoIds
            orderResult.await()
        }
    }

    private companion object {
        fun item(id: String, index: Int) =
            PlaylistVideoItem(playlistId = "一覧", videoId = id, title = id, thumbnailUrl = "", durationMs = 0, orderIndex = index)

        fun unusedRepository(): LibraryRepository {
            val type = LibraryRepository::class.java
            return type.cast(Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, _ ->
                error("想定外の操作：${method.name}")
            })!!
        }
    }
}
