package com.github.stm7128.hycohyco.data.local.db

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.stm7128.hycohyco.data.backup.BackupManager
import com.github.stm7128.hycohyco.data.backup.BackupPlaylistDto
import com.github.stm7128.hycohyco.data.backup.BackupPlaylistItemDto
import com.github.stm7128.hycohyco.data.backup.BackupRootDto
import com.github.stm7128.hycohyco.data.backup.BackupSearchHistoryDto
import com.github.stm7128.hycohyco.data.backup.BackupWatchHistoryDto
import com.github.stm7128.hycohyco.data.local.NgPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.PlayerPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.ThemePreferencesDataSource
import com.github.stm7128.hycohyco.domain.model.LocalPlaylist
import com.github.stm7128.hycohyco.domain.model.PlaylistVideoItem
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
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
    fun `更新日時の書き込みに失敗すると動画追加も取り消す`() {
        val playlist = LocalPlaylist(id = "pl_1", title = "作業用BGM")
        dbHelper.insertPlaylist(playlist)
        dbHelper.writableDatabase.execSQL(
            """
            CREATE TRIGGER reject_playlist_timestamp BEFORE UPDATE OF updated_at ON playlists
            BEGIN
                SELECT RAISE(ABORT, '更新日時の書き込み失敗');
            END
            """.trimIndent()
        )

        assertThrows(SQLiteConstraintException::class.java) {
            dbHelper.insertPlaylistItem(
                PlaylistVideoItem("pl_1", "sm100", "楽曲A", "", 180_000L, orderIndex = 0)
            )
        }

        assertEquals(playlist.updatedAt, dbHelper.getAllPlaylists().single().updatedAt)
        assertTrue(dbHelper.getPlaylistVideos(playlist.id).isEmpty())
    }

    @Test
    fun `検索履歴の再登録はピンを保持し反転は既存の行だけに作用する`() {
        val keyword = "ボカロ"
        dbHelper.togglePinSearch(keyword)
        assertTrue(dbHelper.getAllSearchHistory().isEmpty())

        dbHelper.insertOrUpdateSearch(keyword)
        dbHelper.togglePinSearch(keyword)
        dbHelper.insertOrUpdateSearch(keyword)
        assertTrue(dbHelper.getAllSearchHistory().single().isPinned)

        dbHelper.togglePinSearch(keyword)
        assertFalse(dbHelper.getAllSearchHistory().single().isPinned)
    }

    @Test
    fun batchImportersPersistHistoryPlaylistsAndPinnedSearchAtomically() {
        dbHelper.importLibraryBackup(
            watchHistory = listOf(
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
            ),
            playlists = listOf(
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
            ),
            searchHistory = listOf(BackupSearchHistoryDto(keyword = "ボカロ", isPinned = true, searchedAt = 3_000L)),
        )

        assertEquals(listOf("sm1"), dbHelper.getAllWatchHistory().map { it.videoId })
        assertEquals(1, dbHelper.getPlaylistVideos("pl_backup").size)
        val search = dbHelper.getAllSearchHistory().single()
        assertEquals("ボカロ", search.keyword)
        assertTrue(search.isPinned)
    }

    @Test
    fun `検索履歴の書き込みが失敗したらプレイリストと視聴履歴も取り消す`() {
        dbHelper.writableDatabase.execSQL(
            """
            CREATE TRIGGER reject_search_history BEFORE INSERT ON ${HycoDatabaseHelper.TABLE_SEARCH_HISTORY}
            WHEN NEW.keyword = '失敗行'
            BEGIN
                SELECT RAISE(ABORT, '検索履歴の書き込み失敗');
            END
            """.trimIndent()
        )

        assertThrows(SQLiteConstraintException::class.java) {
            dbHelper.importLibraryBackup(
                playlists = listOf(
                    BackupPlaylistDto(id = "pl_backup", items = listOf(BackupPlaylistItemDto(videoId = "sm2")))
                ),
                watchHistory = listOf(BackupWatchHistoryDto(videoId = "sm1")),
                searchHistory = listOf(
                    BackupSearchHistoryDto(keyword = "先に挿入する行"),
                    BackupSearchHistoryDto(keyword = "失敗行"),
                ),
            )
        }

        assertTrue(dbHelper.getAllPlaylists().isEmpty())
        assertTrue(dbHelper.getPlaylistVideos("pl_backup").isEmpty())
        assertTrue(dbHelper.getAllWatchHistory().isEmpty())
        assertTrue(dbHelper.getAllSearchHistory().isEmpty())
    }

    @Test
    fun `一覧が30件でもバックアップには検索履歴が全件入る`() {
        val history = List(35) { index ->
            BackupSearchHistoryDto(
                keyword = "検索履歴 ${index + 1}",
                isPinned = index < 2,
                searchedAt = 100L - index,
            )
        }
        dbHelper.importLibraryBackup(emptyList(), emptyList(), history)
        assertEquals(history.take(30).map { it.keyword }, dbHelper.getAllSearchHistory().map { it.keyword })

        val backupFile = File.createTempFile("hyco-backup-", ".json", context.cacheDir)
        val preferencesFile = File(context.cacheDir, "$dbName.preferences_pb")
        val scopeJob = SupervisorJob()
        val scope = CoroutineScope(Dispatchers.IO + scopeJob)
        try {
            val preferences = PreferenceDataStoreFactory.create(scope = scope) { preferencesFile }
            val manager = BackupManager(
                dbHelper,
                ThemePreferencesDataSource(preferences),
                PlayerPreferencesDataSource(preferences),
                NgPreferencesDataSource(preferences),
            )
            runBlocking { manager.exportBackup(context, Uri.fromFile(backupFile)).getOrThrow() }
            assertEquals(history, Json.decodeFromString<BackupRootDto>(backupFile.readText()).searchHistory)
        } finally {
            runBlocking { scopeJob.cancelAndJoin() }
            backupFile.delete()
            preferencesFile.delete()
        }
    }
}
