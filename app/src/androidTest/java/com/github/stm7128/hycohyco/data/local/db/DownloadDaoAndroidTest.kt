package com.github.stm7128.hycohyco.data.local.db

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.stm7128.hycohyco.domain.model.DownloadEnqueueResult
import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DownloadDaoAndroidTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val dbName = "test_hycohyco_download_${System.nanoTime()}.db"
    private val helper = HycoDatabaseHelper(context, dbName)
    private val dao = DownloadDao(helper)
    private val item = DownloadedVideoItem(videoId = "sm9", title = "動画", durationMs = 1_000L)

    @After
    fun tearDown() {
        helper.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun `同じ動画を同時に予約できるのは一件だけ`() = runBlocking {
        helper.writableDatabase
        val start = CompletableDeferred<Unit>()
        val attempts = List(2) {
            async(Dispatchers.IO) {
                start.await()
                dao.reserve(item)
            }
        }

        start.complete(Unit)

        val results = attempts.awaitAll()
        assertEquals(1, results.count { it is DownloadEnqueueResult.Enqueued })
        assertEquals(1, results.count { it is DownloadEnqueueResult.AlreadyRegistered })
        assertEquals(listOf(item), dao.getAllDownloads())
    }

    @Test
    fun `失敗済みの予約だけを置き換えられる`() {
        assertTrue(dao.reserve(item) is DownloadEnqueueResult.Enqueued)
        val retry = item.copy(title = "再試行")
        assertTrue(dao.reserve(retry) is DownloadEnqueueResult.AlreadyRegistered)
        assertEquals(item, dao.getDownload(item.videoId))

        dao.updateStatus(item.videoId, DownloadStatus.FAILED, errorMessage = "保存失敗")

        assertTrue(dao.reserve(retry) is DownloadEnqueueResult.Enqueued)
        assertEquals(retry, dao.getDownload(item.videoId))
    }

    @Test
    fun `条件付き状態遷移は現在状態が一致するときだけ成功し競合上書きを防ぐ`() {
        assertTrue(dao.reserve(item) is DownloadEnqueueResult.Enqueued)
        assertTrue(dao.updateStatusIfCurrent(item.videoId, DownloadStatus.QUEUED, DownloadStatus.DOWNLOADING))
        assertFalse(
            dao.updateStatusIfCurrent(
                item.videoId,
                DownloadStatus.QUEUED,
                DownloadStatus.FAILED,
                errorMessage = "競合失敗",
            )
        )
        assertEquals(DownloadStatus.DOWNLOADING, dao.getDownload(item.videoId)?.status)

        val second = item.copy(videoId = "sm10")
        assertTrue(dao.reserve(second) is DownloadEnqueueResult.Enqueued)
        assertTrue(dao.updateStatusIfCurrent(second.videoId, DownloadStatus.QUEUED, DownloadStatus.FAILED, errorMessage = "中止"))
        assertFalse(dao.updateStatusIfCurrent(second.videoId, DownloadStatus.QUEUED, DownloadStatus.DOWNLOADING))
        assertEquals(DownloadStatus.FAILED, dao.getDownload(second.videoId)?.status)
    }

    @Test
    fun `削除後の再予約に対して旧reservationIdの条件付き遷移は失敗する`() {
        val first = item.copy(videoId = "sm_rebook", reservationId = "res-1")
        assertTrue(dao.reserve(first) is DownloadEnqueueResult.Enqueued)
        dao.delete("sm_rebook")

        val rebooked = item.copy(videoId = "sm_rebook", reservationId = "res-2")
        assertTrue(dao.reserve(rebooked) is DownloadEnqueueResult.Enqueued)

        assertFalse(
            dao.updateStatusIfCurrent(
                videoId = "sm_rebook",
                expectedStatus = DownloadStatus.QUEUED,
                newStatus = DownloadStatus.FAILED,
                errorMessage = "旧同期タイムアウト",
                expectedReservationId = "res-1",
            )
        )
        val stored = dao.getDownload("sm_rebook")
        assertEquals(DownloadStatus.QUEUED, stored?.status)
        assertEquals("res-2", stored?.reservationId)
    }

    @Test
    fun `進捗完了遷移は予約識別子一致時のみ成功し空IDや旧予約の遷移を拒否する`() {
        val current = item.copy(videoId = "sm_res_ops", reservationId = "res-new")
        assertTrue(dao.reserve(current) is DownloadEnqueueResult.Enqueued)
        assertTrue(
            dao.updateStatusIfCurrent(
                videoId = "sm_res_ops",
                expectedStatus = DownloadStatus.QUEUED,
                newStatus = DownloadStatus.DOWNLOADING,
                expectedReservationId = "res-new",
            )
        )
        assertFalse(dao.updateProgressIfCurrent("sm_res_ops", "", 50))
        assertFalse(dao.updateProgressIfCurrent("sm_res_ops", "res-old", 50))
        assertTrue(dao.updateProgressIfCurrent("sm_res_ops", "res-new", 50))
        assertEquals(50, dao.getDownload("sm_res_ops")?.progressPercent)

        assertFalse(
            dao.markCompletedIfCurrent("sm_res_ops", "res-old", "/m", "/c", null, 10L, 5L)
        )
        assertTrue(
            dao.markCompletedIfCurrent("sm_res_ops", "res-new", "/m", "/c", null, 10L, 5L)
        )
        assertEquals(DownloadStatus.COMPLETED, dao.getDownload("sm_res_ops")?.status)

        val legacyEmpty = item.copy(videoId = "sm_legacy", reservationId = "")
        assertTrue(dao.reserve(legacyEmpty) is DownloadEnqueueResult.Enqueued)
        assertFalse(dao.assignReservationIdIfEmpty("sm_legacy", ""))
        assertTrue(dao.assignReservationIdIfEmpty("sm_legacy", "uuid-1"))
        assertFalse(dao.assignReservationIdIfEmpty("sm_legacy", "uuid-2"))
        assertEquals("uuid-1", dao.getDownload("sm_legacy")?.reservationId)

        assertEquals(0, dao.deleteIfCurrent("sm_legacy", "uuid-wrong"))
        assertEquals(1, dao.deleteIfCurrent("sm_legacy", "uuid-1"))
        assertEquals(null, dao.getDownload("sm_legacy"))

        // FR-23: 空予約 ID 専用更新は通常 UUID 予約行を上書きしない
        val modernQueued = item.copy(videoId = "sm_modern_q", reservationId = "res-new")
        assertTrue(dao.reserve(modernQueued) is DownloadEnqueueResult.Enqueued)
        assertFalse(
            dao.updateStatusIfLegacyEmptyReservation(
                videoId = "sm_modern_q",
                expectedStatus = DownloadStatus.QUEUED,
                newStatus = DownloadStatus.FAILED,
                errorMessage = "誤上書き",
            ),
        )
        assertEquals(DownloadStatus.QUEUED, dao.getDownload("sm_modern_q")?.status)
        assertEquals("res-new", dao.getDownload("sm_modern_q")?.reservationId)

        val legacyQueued = item.copy(videoId = "sm_legacy_q", reservationId = "")
        assertTrue(dao.reserve(legacyQueued) is DownloadEnqueueResult.Enqueued)
        assertTrue(
            dao.updateStatusIfLegacyEmptyReservation(
                videoId = "sm_legacy_q",
                expectedStatus = DownloadStatus.QUEUED,
                newStatus = DownloadStatus.FAILED,
                errorMessage = "旧移行失敗",
            ),
        )
        assertEquals(DownloadStatus.FAILED, dao.getDownload("sm_legacy_q")?.status)
    }
}
