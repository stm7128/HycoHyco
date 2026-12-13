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
}
