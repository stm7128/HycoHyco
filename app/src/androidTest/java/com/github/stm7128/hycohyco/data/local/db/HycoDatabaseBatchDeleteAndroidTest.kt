package com.github.stm7128.hycohyco.data.local.db

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.github.stm7128.hycohyco.domain.model.LocalPlaylist
import com.github.stm7128.hycohyco.domain.model.PlaylistVideoItem
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * M68-3a の SQLite チャンク分割一括削除および順序正規化の回帰テスト（L07〜L11）。
 */
@RunWith(AndroidJUnit4::class)
class HycoDatabaseBatchDeleteAndroidTest {
    private lateinit var dbHelper: HycoDatabaseHelper
    private val dbName = "test_m68_3a_batch_delete.db"

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.deleteDatabase(dbName)
        dbHelper = HycoDatabaseHelper(context, dbName)
    }

    @After
    fun tearDown() {
        dbHelper.close()
        InstrumentationRegistry.getInstrumentation().targetContext.deleteDatabase(dbName)
    }

    @Test
    fun deleteWatchHistories_handlesEmptyAndChunksOver500() {
        assertEquals(0, dbHelper.deleteWatchHistories(emptyList()))
        val ids = (1..520).map { "sm$it" }
        ids.forEach { id ->
            dbHelper.insertOrUpdateWatchProgress(
                WatchHistoryItem(id, "title-$id", "", 60_000L, 1_000L, 100L),
            )
        }
        assertEquals(505, dbHelper.deleteWatchHistories(ids.take(505) + listOf("sm1", "")))
        assertEquals(15, dbHelper.getAllWatchHistory().size)
    }

    @Test
    fun deletePlaylists_removesChildrenAndReturnsParentCount() {
        dbHelper.insertPlaylist(LocalPlaylist("p1", "list1", 0, 1L, 1L))
        dbHelper.insertPlaylist(LocalPlaylist("p2", "list2", 0, 2L, 2L))
        dbHelper.insertPlaylistItem(PlaylistVideoItem("p1", "sm1", "t1", "", 1000L, 0, 1L))
        dbHelper.insertPlaylistItem(PlaylistVideoItem("p2", "sm2", "t2", "", 1000L, 0, 2L))

        assertEquals(1, dbHelper.deletePlaylists(listOf("p1", "p1", "missing")))
        assertEquals(emptyList<PlaylistVideoItem>(), dbHelper.getPlaylistVideos("p1"))
        assertEquals(listOf("p2"), dbHelper.getAllPlaylists().map { it.id })
        assertEquals(listOf("sm2"), dbHelper.getPlaylistVideos("p2").map { it.videoId })
    }

    @Test
    fun deletePlaylistItemsAndNormalize_compactsOrderIndex() {
        dbHelper.insertPlaylist(LocalPlaylist("p1", "list1", 0, 1L, 1L))
        listOf("sm0", "sm1", "sm2", "sm3").forEachIndexed { idx, id ->
            dbHelper.insertPlaylistItem(PlaylistVideoItem("p1", id, id, "", 1000L, idx, idx.toLong()))
        }

        assertEquals(2, dbHelper.deletePlaylistItemsAndNormalize("p1", listOf("sm1", "sm3")))
        val remaining = dbHelper.getPlaylistVideos("p1")
        assertEquals(listOf("sm0", "sm2"), remaining.map { it.videoId })
        assertEquals(listOf(0, 1), remaining.map { it.orderIndex })
    }
}
