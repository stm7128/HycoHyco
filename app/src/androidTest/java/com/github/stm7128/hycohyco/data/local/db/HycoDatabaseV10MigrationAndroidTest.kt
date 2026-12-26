package com.github.stm7128.hycohyco.data.local.db

import android.content.Context
import android.database.sqlite.SQLiteException
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.stm7128.hycohyco.data.backup.BackupPlaybackStatsDto
import com.github.stm7128.hycohyco.data.backup.BackupPlaybackStatsVideoMetaDto
import com.github.stm7128.hycohyco.data.repository.HycoLibraryLocalDataSource
import com.github.stm7128.hycohyco.domain.model.PLAYBACK_STATS_UNKNOWN_HOUR
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsDailyHourSummary
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsDateRange
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsDelta
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsTotal
import com.github.stm7128.hycohyco.domain.model.PlaybackStatsVideoMeta
import com.github.stm7128.hycohyco.domain.model.WatchHistoryItem
import java.time.LocalDate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HycoDatabaseV10MigrationAndroidTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val dbName = "test_hycohyco_v10_${System.nanoTime()}.db"
    private val helper = HycoDatabaseHelper(context, dbName)

    @After
    fun tearDown() {
        helper.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun `v9からv10移行で既存統計をwatchHour不明値で保持し新規時間帯加算と共存する`() {
        createV9Database()

        val db = helper.writableDatabase
        assertEquals(10, db.version)
        assertTrue(hasTable(db, PlaybackStatsVideoMetaDao.TABLE_NAME))

        val dao = PlaybackStatsDao(helper)
        val d1 = LocalDate.of(2026, 12, 20)
        val d2 = LocalDate.of(2026, 12, 21)

        // 移行データ（watch_hour = -1）と新規時間帯データ（watch_hour = 12, 23）を共存させる
        dao.addDeltas(
            listOf(
                PlaybackStatsDelta(d1, "sm9", 5_000L, 1, hour = 12),
                PlaybackStatsDelta(d2, "sm10", 8_000L, 2, hour = 23),
            )
        )

        assertEquals(
            listOf(
                BackupPlaybackStatsDto("2026-12-20", "sm9", 10_000L, 2, watchHour = PLAYBACK_STATS_UNKNOWN_HOUR),
                BackupPlaybackStatsDto("2026-12-20", "sm9", 5_000L, 1, watchHour = 12),
                BackupPlaybackStatsDto("2026-12-21", "sm10", 8_000L, 2, watchHour = 23),
            ),
            dao.getAllForBackup(),
        )
        assertEquals(
            listOf(
                PlaybackStatsTotal("sm9", 15_000L, 3),
                PlaybackStatsTotal("sm10", 8_000L, 2),
            ),
            dao.getTotalsByPeriod(d1, d2),
        )
        assertEquals(
            listOf(
                PlaybackStatsDailyHourSummary(d1, -1, 10_000L, 2, 1),
                PlaybackStatsDailyHourSummary(d1, 12, 5_000L, 1, 1),
                PlaybackStatsDailyHourSummary(d2, 23, 8_000L, 2, 1),
            ),
            dao.getDailyHourSummariesByPeriod(d1, d2),
        )
        assertEquals(PlaybackStatsDateRange(d1, d2), dao.getDateRange())
        assertEquals(mapOf("sm9" to d1, "sm10" to d2), dao.getFirstWatchedDates(listOf("sm9", "sm10")))
    }

    @Test
    fun `動画メタデータの非破壊upsertとバックアップ統合および履歴削除連動を検証する`() {
        createV9Database()
        val dao = PlaybackStatsDao(helper)

        val initial = PlaybackStatsVideoMeta(
            videoId = "sm9",
            title = "元タイトル",
            thumbnailUrl = "https://nicovideo.cdn.nimg.jp/thumbnails/9/9.jpg",
            ownerId = 42L,
            ownerName = "作者A",
            genre = "音楽",
            tags = listOf("ボカロ", "名曲"),
            contentType = "short",
            durationSec = 180L,
            updatedAt = 200L,
        )
        dao.upsertVideoMeta(initial)

        // 空値・0・long を渡しても既存非空値や short を潰さない
        dao.upsertVideoMeta(PlaybackStatsVideoMeta(videoId = "sm9", contentType = "long", updatedAt = 150L))
        assertEquals(initial, dao.getVideoMetas(listOf("sm9"))["sm9"])

        // バックアップ統合: 古い updatedAt は既存非空値を保護し、新しい updatedAt は非空値で更新する
        helper.importLibraryBackup(
            playlists = emptyList(),
            watchHistory = emptyList(),
            searchHistory = emptyList(),
            playbackStats = listOf(
                BackupPlaybackStatsDto("2026-12-20", "sm9", 20_000L, 1, watchHour = -1),
                BackupPlaybackStatsDto("2026-12-20", "sm9", 7_000L, 3, watchHour = 18),
            ),
            playbackStatsVideoMeta = listOf(
                BackupPlaybackStatsVideoMetaDto(
                    videoId = "sm9",
                    title = "古いバックアップ",
                    ownerName = "旧作者",
                    updatedAt = 100L,
                ),
            ),
        )
        assertEquals("元タイトル", dao.getVideoMetas(listOf("sm9"))["sm9"]?.title)

        helper.importLibraryBackup(
            playlists = emptyList(),
            watchHistory = emptyList(),
            searchHistory = emptyList(),
            playbackStatsVideoMeta = listOf(
                BackupPlaybackStatsVideoMetaDto(
                    videoId = "sm9",
                    title = "新バックアップ",
                    genre = "",
                    updatedAt = 500L,
                ),
                BackupPlaybackStatsVideoMetaDto(
                    videoId = "sm10",
                    title = "別動画",
                    updatedAt = 300L,
                ),
            ),
        )
        val merged = dao.getVideoMetas(listOf("sm9", "sm10"))
        assertEquals("新バックアップ", merged["sm9"]?.title)
        assertEquals("音楽", merged["sm9"]?.genre)
        assertEquals("short", merged["sm9"]?.contentType)
        assertEquals("別動画", merged["sm10"]?.title)

        // MAX 統合検証: 20_000 vs 10_000 -> 20_000、1 vs 2 -> 2
        val sm9Unknown = dao.getAllForBackup().first { it.videoId == "sm9" && it.watchHour == -1 }
        assertEquals(20_000L, sm9Unknown.watchDurationMs)
        assertEquals(2, sm9Unknown.playCount)

        // 履歴削除と同一トランザクションで統計・動画メタデータが双方削除される
        helper.insertOrUpdateWatchProgress(WatchHistoryItem("sm9", "元タイトル", "", 1000L, 0L, 1000L))
        helper.insertOrUpdateWatchProgress(WatchHistoryItem("sm10", "別動画", "", 1000L, 0L, 1000L))
        val localDataSource = HycoLibraryLocalDataSource(helper)
        localDataSource.deleteMergedWatchHistoriesAndStats(listOf("sm9"), accountId = null)
        assertTrue(dao.getVideoMetas(listOf("sm9")).isEmpty())
        assertTrue(dao.getAllForBackup().none { it.videoId == "sm9" })
        assertEquals("別動画", dao.getVideoMetas(listOf("sm10"))["sm10"]?.title)

        localDataSource.clearMergedWatchHistoryAndStats(accountId = null)
        assertTrue(dao.getVideoMetas(listOf("sm10")).isEmpty())
        assertTrue(dao.getAllForBackup().isEmpty())
    }

    @Test
    fun `v11からのダウングレード試行時はSQLiteExceptionを送出し既存データを保護する`() {
        context.openOrCreateDatabase(dbName, Context.MODE_PRIVATE, null).use { db ->
            db.execSQL("CREATE TABLE watch_history (video_id TEXT PRIMARY KEY, title TEXT NOT NULL)")
            db.execSQL("INSERT INTO watch_history VALUES ('sm999', '保護データ')")
            db.version = 11
        }
        val error = assertThrows(SQLiteException::class.java) { helper.writableDatabase }
        assertTrue(error.message.orEmpty().contains("ダウングレード"))
    }

    private fun createV9Database() {
        context.openOrCreateDatabase(dbName, Context.MODE_PRIVATE, null).use { db ->
            HycoDatabaseMigrations.onCreate(db)
            db.execSQL("DROP TABLE IF EXISTS ${PlaybackStatsVideoMetaDao.TABLE_NAME}")
            db.execSQL("DROP TABLE IF EXISTS ${PlaybackStatsDao.TABLE_NAME}")
            db.execSQL(
                "CREATE TABLE ${PlaybackStatsDao.TABLE_NAME} (" +
                    "watch_date TEXT NOT NULL, " +
                    "video_id TEXT NOT NULL, " +
                    "watch_duration_ms INTEGER NOT NULL DEFAULT 0, " +
                    "play_count INTEGER NOT NULL DEFAULT 0, " +
                    "PRIMARY KEY (watch_date, video_id)" +
                    ")"
            )
            db.execSQL(
                "INSERT INTO ${PlaybackStatsDao.TABLE_NAME} (watch_date, video_id, watch_duration_ms, play_count) " +
                    "VALUES ('2026-12-20', 'sm9', 10000, 2)"
            )
            db.version = 9
        }
    }

    private fun hasTable(db: android.database.sqlite.SQLiteDatabase, name: String): Boolean =
        db.rawQuery("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?", arrayOf(name))
            .use { it.moveToFirst() }
}
