package com.github.stm7128.hycohyco.data.local.db

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.github.stm7128.hycohyco.domain.model.ImportedWatchHistoryRecord
import com.github.stm7128.hycohyco.domain.model.WatchHistoryContentType
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncInterval
import com.github.stm7128.hycohyco.domain.model.WatchHistorySyncStatus
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HycoDatabaseWatchHistorySyncAndroidTest {
    private lateinit var dbHelper: HycoDatabaseHelper
    private lateinit var syncDao: WatchHistorySyncDao
    private val dbName = "test_m70_watch_history_sync_${System.nanoTime()}.db"

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        context.deleteDatabase(dbName)
        dbHelper = HycoDatabaseHelper(context, dbName)
        syncDao = WatchHistorySyncDao(dbHelper)
    }

    @After
    fun tearDown() {
        dbHelper.close()
        InstrumentationRegistry.getInstrumentation().targetContext.deleteDatabase(dbName)
    }

    @Test
    fun `アカウント別取り込み履歴の統合読取と削除ロールバックおよび再視聴復活を検証する`() {
        dbHelper.insertOrUpdateWatchProgress(
            WatchHistoryItem("sm1", "端末1", "", 60_000L, 10_000L, 1000L, contentType = WatchHistoryContentType.LONG)
        )
        insertImported(accountId = 10L, videoId = "sm1", watchedAt = 2000L, positionMs = 30_000L)
        insertImported(accountId = 10L, videoId = "sm2", watchedAt = 2500L, positionMs = 15_000L)
        insertImported(accountId = 20L, videoId = "sm2", watchedAt = 3000L, positionMs = 45_000L)

        // ゲスト・A・B の分離
        assertEquals(listOf("sm1"), syncDao.getMergedWatchHistory(null).map { it.videoId })
        assertEquals(listOf("sm2", "sm1"), syncDao.getMergedWatchHistory(10L).map { it.videoId })
        assertEquals(30_000L, syncDao.getMergedLastPosition("sm1", 10L))
        assertEquals(10_000L, dbHelper.getLastPosition("sm1"))

        // A で sm1 と sm2 を削除: 端末行と A の取り込み行は消えるが B の取り込み行は残る
        val deleted = syncDao.deleteMergedWatchHistories(listOf("sm1", "sm2"), accountId = 10L, deletedAtMs = 5000L)
        assertEquals(2, deleted)
        assertTrue(syncDao.getMergedWatchHistory(10L).isEmpty())
        assertEquals(listOf("sm2"), syncDao.getMergedWatchHistory(20L).map { it.videoId })

        // 削除記録により同時刻以下は再取り込み抑止、再視聴した新しい時刻のみ復活
        assertTrue(syncDao.isSuppressedByTombstone(10L, "sm1", 5000L))
        assertFalse(syncDao.isSuppressedByTombstone(10L, "sm1", 5001L))

        // 途中例外時はロールバックされる
        dbHelper.insertOrUpdateWatchProgress(WatchHistoryItem("sm3", "端末3", "", 60_000L, 1000L, 1000L))
        dbHelper.writableDatabase.execSQL(
            """
            CREATE TRIGGER IF NOT EXISTS trigger_fail_sync_delete
            BEFORE DELETE ON ${HycoDatabaseMigrations.TABLE_WATCH_HISTORY}
            WHEN OLD.video_id = 'sm3'
            BEGIN
                SELECT RAISE(ABORT, '削除例外');
            END;
            """.trimIndent()
        )
        var failed = false
        try {
            syncDao.deleteMergedWatchHistories(listOf("sm3"), accountId = 10L, deletedAtMs = 6000L)
        } catch (_: Exception) {
            failed = true
        } finally {
            dbHelper.writableDatabase.execSQL("DROP TRIGGER IF EXISTS trigger_fail_sync_delete")
        }
        assertTrue(failed)
        assertEquals(listOf("sm3"), dbHelper.getAllWatchHistory().map { it.videoId })
        assertEquals(0L, syncDao.queryItemTombstone(dbHelper.readableDatabase, 10L, "sm3"))
    }

    @Test
    fun `取り込み履歴のみ全消去で端末共通行を残しつつ一括削除基準時刻を記録する`() {
        dbHelper.insertOrUpdateWatchProgress(WatchHistoryItem("smLocal", "端末", "", 60_000L, 10_000L, 1000L))
        insertImported(accountId = 10L, videoId = "smCloud", watchedAt = 8000L, positionMs = 20_000L)

        syncDao.clearImportedWatchHistoryOnly(accountId = 10L, deletedAtMs = 7000L)

        assertEquals(listOf("smLocal"), dbHelper.getAllWatchHistory().map { it.videoId })
        assertTrue(syncDao.getImportedWatchHistory(10L).isEmpty())
        assertTrue(syncDao.isSuppressedByTombstone(10L, "smCloud", 8000L))
        assertFalse(syncDao.isSuppressedByTombstone(10L, "smCloud", 8001L))
    }

    @Test
    fun `設定・失敗結果・全消去基準を独立して更新し既存値と他アカウントを保持する`() {
        val stateDao = WatchHistorySyncStateDao(dbHelper)
        // 新規行への設定変更・失敗記録・全消去
        stateDao.updateSyncSettings(10L, WatchHistorySyncInterval.EVERY_6H, wifiOnly = false)
        assertEquals(WatchHistorySyncInterval.EVERY_6H, stateDao.getSyncState(10L).autoSyncInterval)
        assertFalse(stateDao.getSyncState(10L).wifiOnly)

        stateDao.updateSyncSettings(20L, WatchHistorySyncInterval.EVERY_24H, wifiOnly = true)
        stateDao.commitSyncBatch(
            accountId = 10L,
            candidates = listOf(
                ImportedWatchHistoryRecord(
                    accountId = 10L,
                    videoId = "sm10",
                    title = "動画10",
                    thumbnailUrl = "",
                    durationMs = 60_000L,
                    lastPositionMs = 5_000L,
                    hasPlaybackPosition = true,
                    lastWatchedAt = 3_000L,
                )
            ),
            completedAllPages = true,
            excludedCount = 0,
            duplicateCount = 0,
            nowMs = 10_000L,
        )

        // 設定変更→失敗記録→全消去→再設定で前回成功時刻・初回完了・削除基準・他アカウントが保持される
        stateDao.updateSyncSettings(10L, WatchHistorySyncInterval.EVERY_12H, wifiOnly = true)
        stateDao.recordOutcomeWithoutAdvancingSuccess(10L, WatchHistorySyncStatus.FAILED, "通信エラー")
        syncDao.clearImportedWatchHistoryOnly(accountId = 10L, deletedAtMs = 9_000L)
        // 時計逆行でも clear_cutoff_at は最大値を維持する
        syncDao.clearImportedWatchHistoryOnly(accountId = 10L, deletedAtMs = 4_000L)
        stateDao.updateSyncSettings(10L, WatchHistorySyncInterval.OFF, wifiOnly = false)

        val state10 = stateDao.getSyncState(10L)
        assertEquals(10_000L, state10.lastSyncSuccessAt)
        assertEquals(3_000L, state10.lastSyncedViewedAt)
        assertTrue(state10.initialImportCompleted)
        assertEquals(WatchHistorySyncStatus.FAILED, state10.lastSyncStatus)
        assertEquals("通信エラー", state10.lastSyncMessage)
        assertEquals(9_000L, state10.clearCutoffAt)
        assertEquals(WatchHistorySyncInterval.OFF, state10.autoSyncInterval)
        assertFalse(state10.wifiOnly)

        val state20 = stateDao.getSyncState(20L)
        assertEquals(WatchHistorySyncInterval.EVERY_24H, state20.autoSyncInterval)
        assertTrue(state20.wifiOnly)
        assertEquals(0L, state20.clearCutoffAt)

        // clear_cutoff_at 更新失敗時は削除もロールバックされる
        insertImported(accountId = 10L, videoId = "smRollback", watchedAt = 12_000L, positionMs = 1_000L)
        dbHelper.writableDatabase.execSQL(
            """
            CREATE TRIGGER IF NOT EXISTS trigger_fail_cutoff_update
            BEFORE UPDATE ON ${WatchHistorySyncSchema.TABLE_WATCH_HISTORY_SYNC_STATE}
            WHEN NEW.account_id = 10 AND NEW.clear_cutoff_at > 9000
            BEGIN
                SELECT RAISE(ABORT, '基準時刻更新失敗');
            END;
            """.trimIndent()
        )
        var failed = false
        try {
            syncDao.clearImportedWatchHistoryOnly(accountId = 10L, deletedAtMs = 15_000L)
        } catch (_: Exception) {
            failed = true
        } finally {
            dbHelper.writableDatabase.execSQL("DROP TRIGGER IF EXISTS trigger_fail_cutoff_update")
        }
        assertTrue(failed)
        assertEquals(listOf("smRollback"), syncDao.getImportedWatchHistory(10L).map { it.videoId })
        assertEquals(9_000L, stateDao.getSyncState(10L).clearCutoffAt)
    }

    @Test
    fun `同一入力や欠損補完後の2回目適用は更新0件となりカウンターのみの更新は反映する`() {
        val stateDao = WatchHistorySyncStateDao(dbHelper)
        val first = ImportedWatchHistoryRecord(
            accountId = 30L,
            videoId = "smR01",
            title = "元タイトル",
            thumbnailUrl = "https://example.com/1.jpg",
            durationMs = 120_000L,
            lastPositionMs = 60_000L,
            hasPlaybackPosition = true,
            lastWatchedAt = 5_000L,
            ownerName = "投稿者",
            ownerId = "100",
            contentType = WatchHistoryContentType.LONG,
            viewCounter = 100,
        )
        val r1 = stateDao.commitSyncBatch(30L, listOf(first), completedAllPages = true, 0, 0, 10_000L)
        assertEquals(1, r1.addedCount)

        // 位置欠損・タイトル欠損の再適用は既存値を保持し updated = 0
        val missingPosAndTitle = first.copy(
            title = "",
            lastPositionMs = 0L,
            hasPlaybackPosition = false,
            importedAt = 20_000L,
        )
        val r2 = stateDao.commitSyncBatch(30L, listOf(missingPosAndTitle), completedAllPages = true, 0, 0, 20_000L)
        assertEquals(0, r2.addedCount)
        assertEquals(0, r2.updatedCount)
        assertEquals(1, r2.unchangedCount)

        val r3 = stateDao.commitSyncBatch(30L, listOf(missingPosAndTitle), completedAllPages = true, 0, 0, 30_000L)
        assertEquals(0, r3.updatedCount)
        assertEquals(1, r3.unchangedCount)
        val stored = syncDao.getImportedWatchHistory(30L).single()
        assertEquals(60_000L, stored.lastPositionMs)
        assertEquals("元タイトル", stored.title)

        // カウンターだけの変更は updated = 1
        val counterChanged = first.copy(viewCounter = 250)
        val r4 = stateDao.commitSyncBatch(30L, listOf(counterChanged), completedAllPages = true, 0, 0, 40_000L)
        assertEquals(1, r4.updatedCount)
        assertEquals(250, syncDao.getImportedWatchHistory(30L).single().viewCounter)
    }

    private fun insertImported(accountId: Long, videoId: String, watchedAt: Long, positionMs: Long) {
        val values = ContentValues().apply {
            put("account_id", accountId)
            put("video_id", videoId)
            put("title", "cloud-$videoId")
            put("thumbnail_url", "")
            put("duration_ms", 60_000L)
            put("last_position_ms", positionMs)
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
