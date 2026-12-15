package com.github.stm7128.hycohyco.data.local.db

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.github.stm7128.hycohyco.data.backup.BackupWatchHistoryDto
import com.github.stm7128.hycohyco.domain.model.WatchHistoryContentType
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncInterval
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HycoDatabaseBackupWatchHistorySyncAndroidTest {
    private lateinit var dbHelper: HycoDatabaseHelper
    private lateinit var syncDao: WatchHistorySyncDao
    private lateinit var stateDao: WatchHistorySyncStateDao
    private val dbName = "test_m70_backup_sync_${System.nanoTime()}.db"

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.deleteDatabase(dbName)
        dbHelper = HycoDatabaseHelper(context, dbName)
        syncDao = WatchHistorySyncDao(dbHelper)
        stateDao = WatchHistorySyncStateDao(dbHelper)
    }

    @After
    fun tearDown() {
        dbHelper.close()
        InstrumentationRegistry.getInstrumentation().targetContext.deleteDatabase(dbName)
    }

    @Test
    fun `バックアップ読出は端末共通行のみ対象とし復元後もA_Bの取り込み履歴と同期設定を混入・破壊しない`() {
        dbHelper.insertOrUpdateWatchProgress(
            WatchHistoryItem("smShared", "端末共有", "", 60_000L, 12_000L, 1000L, contentType = WatchHistoryContentType.LONG)
        )
        insertImported(10L, "smShared", watchedAt = 2000L, posMs = 20_000L)
        insertImported(10L, "smOnlyA", watchedAt = 2500L, posMs = 30_000L)
        insertImported(20L, "smOnlyB", watchedAt = 3000L, posMs = 40_000L)
        stateDao.updateSyncSettings(10L, WatchHistorySyncInterval.EVERY_6H, wifiOnly = true)

        // バックアップ書き出し相当: 端末共通行のみ取得（A/B 取り込み分を混ぜない）
        val exported = dbHelper.getAllWatchHistory()
        assertEquals(listOf("smShared"), exported.map { it.videoId })

        // 旧形式復元相当: content_type は UNKNOWN になり、同期設定と A/B 取り込み行は壊れない
        dbHelper.clearWatchHistory()
        dbHelper.importLibraryBackup(
            playlists = emptyList(),
            watchHistory = listOf(
                BackupWatchHistoryDto(
                    videoId = "smRestored",
                    title = "復元動画",
                    thumbnailUrl = "",
                    durationMs = 90_000L,
                    lastPositionMs = 15_000L,
                    lastWatchedAt = 5000L,
                )
            ),
            searchHistory = emptyList(),
        )

        val localAfter = dbHelper.getAllWatchHistory()
        assertEquals(listOf("smRestored"), localAfter.map { it.videoId })
        assertEquals(WatchHistoryContentType.UNKNOWN, localAfter[0].contentType)

        // A の同期設定・取り込み履歴と B の取り込み履歴が保持されている
        assertEquals(WatchHistorySyncInterval.EVERY_6H, stateDao.getSyncState(10L).autoSyncInterval)
        assertFalse(stateDao.getSyncState(20L).initialImportCompleted)
        assertEquals(listOf("smOnlyA", "smShared"), syncDao.getImportedWatchHistory(10L).map { it.videoId })
        assertEquals(listOf("smOnlyB"), syncDao.getImportedWatchHistory(20L).map { it.videoId })
        assertEquals(listOf("smRestored", "smOnlyA", "smShared"), syncDao.getMergedWatchHistory(10L).map { it.videoId })
        assertEquals(listOf("smRestored", "smOnlyB"), syncDao.getMergedWatchHistory(20L).map { it.videoId })
    }

    private fun insertImported(accountId: Long, videoId: String, watchedAt: Long, posMs: Long) {
        val values = ContentValues().apply {
            put("account_id", accountId)
            put("video_id", videoId)
            put("title", "cloud-$videoId")
            put("thumbnail_url", "")
            put("duration_ms", 60_000L)
            put("last_position_ms", posMs)
            put("has_playback_position", 1)
            put("last_watched_at", watchedAt)
        }
        dbHelper.writableDatabase.insertWithOnConflict(
            WatchHistorySyncSchema.TABLE_IMPORTED_WATCH_HISTORY,
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }
}
