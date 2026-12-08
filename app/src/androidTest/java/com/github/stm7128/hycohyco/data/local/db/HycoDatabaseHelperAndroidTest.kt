package com.github.stm7128.hycohyco.data.local.db

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.stm7128.hycohyco.data.backup.BackupPlaylistDto
import com.github.stm7128.hycohyco.data.backup.BackupPlaylistItemDto
import com.github.stm7128.hycohyco.data.backup.BackupSearchHistoryDto
import com.github.stm7128.hycohyco.data.backup.BackupWatchHistoryDto
import com.github.stm7128.hycohyco.domain.model.LocalPlaylist
import com.github.stm7128.hycohyco.domain.model.PlaylistVideoItem
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Android 実 SQLite 上での [HycoDatabaseHelper] および一括トランザクションインポートの統合テスト。
 * 本番データベースへ干渉しないよう、テストごとに一意な DB ファイルを作成する。
 */
@RunWith(AndroidJUnit4::class)
class HycoDatabaseHelperAndroidTest {

    private lateinit var context: Context
    private lateinit var dbName: String
    private lateinit var dbHelper: HycoDatabaseHelper

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        dbName = "test_hycohyco_${System.nanoTime()}.db"
        dbHelper = HycoDatabaseHelper(context = context, databaseName = dbName)
    }

    @After
    fun tearDown() {
        dbHelper.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun watchProgressPreservesExistingStatsWhenRewrittenWithZeroCounters() {
        dbHelper.insertOrUpdateWatchProgress(
            WatchHistoryItem(
                videoId = "sm9",
                title = "レッツゴー！陰陽師",
                thumbnailUrl = "https://example.com/sm9.jpg",
                durationMs = 319_000L,
                lastPositionMs = 45_000L,
                lastWatchedAt = 1_000L,
                ownerName = "公式",
                viewCounter = 20_000_000,
                commentCounter = 5_000_000,
                likeCounter = 120_000,
                mylistCounter = 350_000,
            )
        )
        dbHelper.insertOrUpdateWatchProgress(
            WatchHistoryItem(
                videoId = "sm9",
                title = "レッツゴー！陰陽師",
                thumbnailUrl = "https://example.com/sm9.jpg",
                durationMs = 319_000L,
                lastPositionMs = 120_000L,
                lastWatchedAt = 2_000L,
                ownerName = "公式",
            )
        )

        assertEquals(120_000L, dbHelper.getLastPosition("sm9"))
        val item = dbHelper.getAllWatchHistory().single()
        assertEquals(20_000_000, item.viewCounter)
        assertEquals(120_000, item.likeCounter)
    }

    @Test
    fun deletePlaylistRemovesPlaylistAndItemsInSingleTransaction() {
        val playlist = LocalPlaylist(id = "pl_1", title = "作業用BGM")
        dbHelper.insertPlaylist(playlist)
        dbHelper.insertPlaylistItem(
            PlaylistVideoItem(
                playlistId = "pl_1",
                videoId = "sm100",
                title = "楽曲A",
                thumbnailUrl = "",
                durationMs = 180_000L,
                orderIndex = 0,
            )
        )

        assertEquals(1, dbHelper.getAllPlaylists().single().videoCount)
        assertEquals(1, dbHelper.getPlaylistVideos("pl_1").size)

        dbHelper.deletePlaylist("pl_1")
        assertTrue(dbHelper.getAllPlaylists().isEmpty())
        assertTrue(dbHelper.getPlaylistVideos("pl_1").isEmpty())
    }

    @Test
    fun batchImportersPersistHistoryPlaylistsAndPinnedSearchAtomically() {
        dbHelper.importWatchHistoryBatch(
            listOf(
                BackupWatchHistoryDto(
                    videoId = "sm1",
                    title = "動画1",
                    thumbnailUrl = "",
                    durationMs = 60_000L,
                    lastPositionMs = 12_000L,
                    lastWatchedAt = 5_000L,
                ),
                BackupWatchHistoryDto(
                    videoId = "",
                    title = "無効行はスキップ",
                    thumbnailUrl = "",
                    durationMs = 0L,
                    lastPositionMs = 0L,
                    lastWatchedAt = 0L,
                ),
            )
        )
        dbHelper.importPlaylistsBatch(
            listOf(
                BackupPlaylistDto(
                    id = "pl_backup",
                    title = "復元プレイリスト",
                    createdAt = 100L,
                    updatedAt = 200L,
                    items = listOf(
                        BackupPlaylistItemDto(
                            videoId = "sm2",
                            title = "曲2",
                            thumbnailUrl = "",
                            durationMs = 90_000L,
                            orderIndex = 0,
                        )
                    ),
                )
            )
        )
        dbHelper.importSearchHistoryBatch(
            listOf(
                BackupSearchHistoryDto(keyword = "ボカロ", isPinned = true, searchedAt = 3_000L)
            )
        )

        assertEquals(listOf("sm1"), dbHelper.getAllWatchHistory().map { it.videoId })
        assertEquals(1, dbHelper.getPlaylistVideos("pl_backup").size)
        val search = dbHelper.getAllSearchHistory().single()
        assertEquals("ボカロ", search.keyword)
        assertTrue(search.isPinned)
    }
}
