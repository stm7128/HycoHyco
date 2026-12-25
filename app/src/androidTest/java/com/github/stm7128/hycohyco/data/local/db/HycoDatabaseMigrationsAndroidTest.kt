package com.github.stm7128.hycohyco.data.local.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsDelta
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsTotal
import java.time.LocalDate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HycoDatabaseMigrationsAndroidTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val dbName = "test_hycohyco_migration_${System.nanoTime()}.db"
    private val helper = HycoDatabaseHelper(context, dbName)

    @After
    fun tearDown() {
        helper.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun `新規データベースはWALと外部キー検査を有効にする`() {
        val db = helper.writableDatabase
        assertConnectionSettings(db)
        assertEquals(HycoDatabaseHelper.DATABASE_VERSION, db.version)
        assertTrue(hasSchemaEntry(db, "index", WATCH_HISTORY_INDEX))
    }

    @Test
    fun `移行は追加済みのカラムと索引を使い既存データを保持する`() {
        context.openOrCreateDatabase(dbName, Context.MODE_PRIVATE, null).use { db ->
            db.execSQL(
                """
                CREATE TABLE watch_history (
                    video_id TEXT PRIMARY KEY,
                    last_watched_at INTEGER NOT NULL,
                    view_counter INTEGER NOT NULL DEFAULT 0
                )
                """.trimIndent()
            )
            db.execSQL("INSERT INTO watch_history VALUES ('sm9', 100, 42)")
            db.execSQL("CREATE INDEX $WATCH_HISTORY_INDEX ON watch_history(last_watched_at DESC)")
            db.execSQL(
                """
                CREATE TABLE playlist_items (
                    playlist_id TEXT NOT NULL,
                    video_id TEXT NOT NULL,
                    owner_name TEXT NOT NULL DEFAULT '',
                    PRIMARY KEY (playlist_id, video_id)
                )
                """.trimIndent()
            )
            db.execSQL("INSERT INTO playlist_items VALUES ('pl1', 'sm9', '投稿者')")
            db.version = 1
        }

        val db = helper.writableDatabase
        assertConnectionSettings(db)
        assertEquals(HycoDatabaseHelper.DATABASE_VERSION, db.version)
        assertTrue(hasSchemaEntry(db, "table", DownloadDao.TABLE_NAME))
        assertTrue(hasSchemaEntry(db, "index", WATCH_HISTORY_INDEX))
        db.rawQuery("SELECT view_counter, comment_counter, like_counter, mylist_counter FROM watch_history", null)
            .use {
                assertTrue(it.moveToFirst())
                assertEquals(listOf(42, 0, 0, 0), (0 until it.columnCount).map(it::getInt))
            }
        db.rawQuery("SELECT owner_name, view_counter, comment_counter, like_counter, mylist_counter FROM playlist_items", null)
            .use {
                assertTrue(it.moveToFirst())
                assertEquals("投稿者", it.getString(0))
                assertEquals(listOf(0, 0, 0, 0), (1 until it.columnCount).map(it::getInt))
            }
    }

    @Test
    fun `索引を追加できなければそれまでのスキーマ変更とバージョン更新を取り消す`() {
        context.openOrCreateDatabase(dbName, Context.MODE_PRIVATE, null).use { db ->
            db.execSQL("CREATE TABLE watch_history (video_id TEXT PRIMARY KEY)")
            db.execSQL("CREATE TABLE playlist_items (video_id TEXT PRIMARY KEY)")
            db.version = 1
        }

        assertThrows(SQLiteException::class.java) { helper.writableDatabase }
        context.openOrCreateDatabase(dbName, Context.MODE_PRIVATE, null).use { db ->
            assertEquals(1, db.version)
            assertFalse(hasSchemaEntry(db, "table", DownloadDao.TABLE_NAME))
            db.rawQuery("SELECT * FROM watch_history", null).use {
                assertEquals(listOf("video_id"), it.columnNames.toList())
            }
            db.rawQuery("SELECT * FROM playlist_items", null).use {
                assertEquals(listOf("video_id"), it.columnNames.toList())
            }
        }
    }

    @Test
    fun `v5からv6への移行でCOMPLETEDを維持し既存QUEUEDをUNKNOWNで補完する`() {
        context.openOrCreateDatabase(dbName, Context.MODE_PRIVATE, null).use { db ->
            db.execSQL(
                """
                CREATE TABLE watch_history (
                    video_id TEXT PRIMARY KEY,
                    title TEXT NOT NULL,
                    thumbnail_url TEXT NOT NULL,
                    duration_ms INTEGER NOT NULL,
                    last_position_ms INTEGER NOT NULL,
                    last_watched_at INTEGER NOT NULL,
                    owner_name TEXT NOT NULL DEFAULT '',
                    view_counter INTEGER NOT NULL DEFAULT 0,
                    comment_counter INTEGER NOT NULL DEFAULT 0,
                    like_counter INTEGER NOT NULL DEFAULT 0,
                    mylist_counter INTEGER NOT NULL DEFAULT 0
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE ${DownloadDao.TABLE_NAME} (
                    video_id TEXT PRIMARY KEY,
                    title TEXT NOT NULL,
                    duration_ms INTEGER NOT NULL,
                    owner_name TEXT NOT NULL DEFAULT '',
                    thumbnail_url TEXT NOT NULL DEFAULT '',
                    download_type TEXT NOT NULL,
                    status TEXT NOT NULL,
                    progress_percent INTEGER NOT NULL DEFAULT 0,
                    media_file_path TEXT,
                    comments_file_path TEXT,
                    thumbnail_file_path TEXT,
                    media_size_bytes INTEGER NOT NULL DEFAULT 0,
                    comments_size_bytes INTEGER NOT NULL DEFAULT 0,
                    created_at INTEGER NOT NULL,
                    completed_at INTEGER,
                    error_message TEXT
                )
                """.trimIndent()
            )
            db.execSQL(
                "INSERT INTO ${DownloadDao.TABLE_NAME} (video_id, title, duration_ms, download_type, status, created_at) " +
                    "VALUES ('sm_comp', '完了済み', 1000, 'VIDEO_AND_DANMAKU', 'COMPLETED', 1)"
            )
            db.execSQL(
                "INSERT INTO ${DownloadDao.TABLE_NAME} (video_id, title, duration_ms, download_type, status, created_at) " +
                    "VALUES ('sm_q', '待機中', 1000, 'VIDEO_AND_DANMAKU', 'QUEUED', 2)"
            )
            db.version = 5
        }

        val db = helper.writableDatabase
        assertEquals(HycoDatabaseHelper.DATABASE_VERSION, db.version)
        val dao = DownloadDao(helper)
        val comp = dao.getDownload("sm_comp")
        val queued = dao.getDownload("sm_q")
        assertEquals("COMPLETED", comp?.status?.name)
        assertEquals("UNKNOWN", comp?.ownerAccountKey)
        assertEquals("", comp?.reservationId)
        assertEquals("QUEUED", queued?.status?.name)
        assertEquals("UNKNOWN", queued?.ownerAccountKey)
        assertEquals("", queued?.reservationId)
    }

    @Test
    fun `v7からv8への移行で既存端末履歴をUNKNOWNとして保持し同期テーブルを作成する`() {
        context.openOrCreateDatabase(dbName, Context.MODE_PRIVATE, null).use { db ->
            db.execSQL(
                """
                CREATE TABLE watch_history (
                    video_id TEXT PRIMARY KEY,
                    title TEXT NOT NULL,
                    thumbnail_url TEXT NOT NULL,
                    duration_ms INTEGER NOT NULL,
                    last_position_ms INTEGER NOT NULL,
                    last_watched_at INTEGER NOT NULL,
                    owner_name TEXT NOT NULL DEFAULT '',
                    view_counter INTEGER NOT NULL DEFAULT 0,
                    comment_counter INTEGER NOT NULL DEFAULT 0,
                    like_counter INTEGER NOT NULL DEFAULT 0,
                    mylist_counter INTEGER NOT NULL DEFAULT 0
                )
                """.trimIndent()
            )
            db.execSQL(
                "INSERT INTO watch_history VALUES ('sm7', '旧履歴', '', 60000, 12000, 999, '投稿者', 1, 2, 3, 4)"
            )
            db.version = 7
        }

        val db = helper.writableDatabase
        assertEquals(HycoDatabaseHelper.DATABASE_VERSION, db.version)
        assertTrue(hasSchemaEntry(db, "table", WatchHistorySyncSchema.TABLE_IMPORTED_WATCH_HISTORY))
        assertTrue(hasSchemaEntry(db, "table", WatchHistorySyncSchema.TABLE_WATCH_HISTORY_SYNC_STATE))
        assertTrue(hasSchemaEntry(db, "table", WatchHistorySyncSchema.TABLE_WATCH_HISTORY_TOMBSTONES))
        assertTrue(hasSchemaEntry(db, "table", PlaybackStatsDao.TABLE_NAME))
        assertTrue(hasSchemaEntry(db, "index", WatchHistorySyncSchema.INDEX_IMPORTED_ACCOUNT_WATCHED))
        val items = helper.getAllWatchHistory()
        assertEquals(1, items.size)
        assertEquals("sm7", items[0].videoId)
        assertEquals(12000L, items[0].lastPositionMs)
        assertEquals("UNKNOWN", items[0].contentType.name)

        val stateDao = WatchHistorySyncStateDao(helper)
        val syncDao = WatchHistorySyncDao(helper)
        stateDao.updateSyncSettings(10L, com.github.stm7128.hycohyco.domain.model.WatchHistorySyncInterval.EVERY_6H, wifiOnly = false)
        stateDao.recordOutcomeWithoutAdvancingSuccess(10L, com.github.stm7128.hycohyco.domain.model.WatchHistorySyncStatus.FAILED, "初回失敗")
        syncDao.clearImportedWatchHistoryOnly(10L, deletedAtMs = 5000L)
        val state = stateDao.getSyncState(10L)
        assertEquals(com.github.stm7128.hycohyco.domain.model.WatchHistorySyncInterval.EVERY_6H, state.autoSyncInterval)
        assertFalse(state.wifiOnly)
        assertEquals(com.github.stm7128.hycohyco.domain.model.WatchHistorySyncStatus.FAILED, state.lastSyncStatus)
        assertEquals(5000L, state.clearCutoffAt)
    }

    @Test
    fun `v8からv9への移行で既存履歴を保持し空テーブルを追加して再加算と削除を検証する`() {
        context.openOrCreateDatabase(dbName, Context.MODE_PRIVATE, null).use { db ->
            db.execSQL(
                "CREATE TABLE watch_history (video_id TEXT PRIMARY KEY, title TEXT NOT NULL, thumbnail_url TEXT NOT NULL, " +
                    "duration_ms INTEGER NOT NULL, last_position_ms INTEGER NOT NULL, last_watched_at INTEGER NOT NULL, " +
                    "owner_name TEXT NOT NULL DEFAULT '', view_counter INTEGER NOT NULL DEFAULT 0, " +
                    "comment_counter INTEGER NOT NULL DEFAULT 0, like_counter INTEGER NOT NULL DEFAULT 0, " +
                    "mylist_counter INTEGER NOT NULL DEFAULT 0, content_type TEXT NOT NULL DEFAULT 'UNKNOWN')"
            )
            db.execSQL("INSERT INTO watch_history VALUES ('sm8', 'v8履歴', '', 10000, 3000, 888, '投稿者', 1, 2, 3, 4, 'VIDEO')")
            db.version = 8
        }
        val db = helper.writableDatabase
        assertEquals(HycoDatabaseHelper.DATABASE_VERSION, db.version)
        assertTrue(hasSchemaEntry(db, "table", PlaybackStatsDao.TABLE_NAME))
        assertEquals("sm8", helper.getAllWatchHistory().single().videoId)

        val dao = PlaybackStatsDao(helper)
        val d1 = LocalDate.of(2026, 12, 22)
        val d2 = LocalDate.of(2026, 12, 23)
        assertTrue(dao.getTotalsByPeriod(d1, d2).isEmpty())

        dao.addDeltas(listOf(PlaybackStatsDelta(d1, "sm8", 5_000L, 1), PlaybackStatsDelta(d1, "sm9", 2_000L, 0)))
        dao.addDeltas(listOf(PlaybackStatsDelta(d1, "sm8", 3_000L, 0), PlaybackStatsDelta(d2, "sm8", 4_000L, 1)))
        assertEquals(
            listOf(PlaybackStatsTotal("sm8", 12_000L, 2), PlaybackStatsTotal("sm9", 2_000L, 0)),
            dao.getTotalsByPeriod(d1, d2),
        )
        assertEquals(listOf(PlaybackStatsTotal("sm8", 4_000L, 1)), dao.getTotalsByPeriod(d2, d2))
        assertEquals(2, dao.deleteByVideoIds(listOf("sm8")))
        assertEquals(listOf(PlaybackStatsTotal("sm9", 2_000L, 0)), dao.getTotalsByPeriod(d1, d2))
        assertEquals(1, dao.clearAll())
        assertTrue(dao.getTotalsByPeriod(d1, d2).isEmpty())
        assertEquals("sm8", helper.getAllWatchHistory().single().videoId)
    }

    @Test
    fun `DBダウングレード試行時はSQLiteExceptionを送出し既存データを保持する`() {
        val futureVersion = HycoDatabaseHelper.DATABASE_VERSION + 1
        context.openOrCreateDatabase(dbName, Context.MODE_PRIVATE, null).use { db ->
            db.execSQL("CREATE TABLE watch_history (video_id TEXT PRIMARY KEY, title TEXT NOT NULL)")
            db.execSQL("INSERT INTO watch_history VALUES ('sm999', '保護対象')")
            db.version = futureVersion
        }
        val error = assertThrows(SQLiteException::class.java) { helper.writableDatabase }
        assertTrue(error.message.orEmpty().contains("ダウングレード"))
        context.openOrCreateDatabase(dbName, Context.MODE_PRIVATE, null).use { db ->
            assertEquals(futureVersion, db.version)
            db.rawQuery("SELECT video_id, title FROM watch_history", null).use {
                assertTrue(it.moveToFirst())
                assertEquals("sm999", it.getString(0))
                assertEquals("保護対象", it.getString(1))
            }
        }
    }

    private fun assertConnectionSettings(db: SQLiteDatabase) {
        db.rawQuery("PRAGMA journal_mode", null).use {
            assertTrue(it.moveToFirst())
            assertEquals("wal", it.getString(0))
        }
        db.rawQuery("PRAGMA foreign_keys", null).use {
            assertTrue(it.moveToFirst())
            assertEquals(1, it.getInt(0))
        }
    }

    private fun hasSchemaEntry(db: SQLiteDatabase, type: String, name: String): Boolean =
        db.rawQuery("SELECT 1 FROM sqlite_master WHERE type = ? AND name = ?", arrayOf(type, name))
            .use { it.moveToFirst() }

    private companion object {
        const val WATCH_HISTORY_INDEX = "idx_watch_history_last_watched_at"
    }
}
