package com.github.stm7128.hycohyco.data.local.db

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.stm7128.hycohyco.domain.model.LocalPlaylist
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HycoDatabasePlaylistOpsAndroidTest {

    private lateinit var context: Context
    private lateinit var dbName: String
    private lateinit var helper: HycoDatabaseHelper

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        dbName = "test_hycohyco_pl_ops_${System.nanoTime()}.db"
        helper = HycoDatabaseHelper(context, dbName)
        helper.insertPlaylist(LocalPlaylist(id = "pl1", title = "テスト", createdAt = 1L, updatedAt = 1L))
    }

    @After
    fun tearDown() {
        helper.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun `並行追加でもorder_indexが連番一意になり既存動画の再追加は順序を崩さない`() = runBlocking {
        helper.writableDatabase
        val start = CompletableDeferred<Unit>()
        val results = List(8) { index ->
            async(Dispatchers.IO) {
                start.await()
                helper.appendOrUpdatePlaylistItem(
                    playlistId = "pl1",
                    videoId = "sm${index + 1}",
                    title = "動画${index + 1}",
                    thumbnailUrl = "",
                    durationMs = 10_000L,
                )
            }
        }
        start.complete(Unit)
        results.awaitAll()

        val initialVideos = helper.getPlaylistVideos("pl1")
        assertEquals((0..7).toList(), initialVideos.map { it.orderIndex })
        assertEquals(8, initialVideos.map { it.videoId }.toSet().size)

        val target = initialVideos[2]
        val updated = helper.appendOrUpdatePlaylistItem(
            playlistId = "pl1",
            videoId = target.videoId,
            title = "更新後タイトル",
            thumbnailUrl = "",
            durationMs = 10_000L,
        )
        assertEquals(target.orderIndex, updated.orderIndex)
        assertEquals("更新後タイトル", helper.getPlaylistVideos("pl1")[2].title)
    }
}
