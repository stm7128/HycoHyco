package com.github.stm7128.hycohyco.data.local.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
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
