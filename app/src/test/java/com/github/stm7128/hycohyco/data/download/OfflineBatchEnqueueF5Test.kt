package com.github.stm7128.hycohyco.data.download

import com.github.stm7128.hycohyco.domain.model.DownloadEnqueueResult
import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.DownloadType
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.domain.repository.DownloadRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.ui.library.actionMessage
import java.lang.reflect.Proxy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class OfflineBatchEnqueueF5Test {

    @Test
    fun `1件目予約後のAからBやAからBからAおよびログアウトでB所有の誤予約0件となり残りを中止する`() = runTest {
        val sessionFlow = MutableStateFlow(UserSession(userId = 1L, userSessionCookie = "user_session=A"))
        val tracker = tracker(sessionFlow, CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler)))
        val ownerA = DownloadedVideoItem.accountKeyForSession(1L, true)
        val genA = tracker.state.value.generation
        val binding = BatchEnqueueAccountBinding(ownerA, genA)

        // 1件目予約後に A -> B -> A へ戻っても世代が違うため2件目は中止、既予約1件目は A 所有のまま sync で確定
        val reserved = mutableListOf<DownloadedVideoItem>()
        val synced = mutableListOf<DownloadReservationKey>()
        val repo1 = fakeRepo(reserved) { item ->
            if (item.videoId == "sm1") {
                sessionFlow.value = UserSession(userId = 2L, userSessionCookie = "user_session=B")
                sessionFlow.value = UserSession(userId = 1L, userSessionCookie = "user_session=A2")
            }
            DownloadEnqueueResult.Enqueued
        }
        val manager1 = OfflineDownloadManager(
            downloadRepository = repo1,
            offlineDownloader = null,
            startService = { _, _, _ -> },
            syncQueuedAndAwait = { keys ->
                synced += keys
                Result.success(keys.toSet())
            },
            accountSessionTracker = tracker,
        )
        val videos = listOf(video("sm1"), video("sm2"), video("sm3"))
        val resABA = runBlocking { manager1.enqueueBatch(videos, emptyList(), DownloadType.VIDEO_AND_DANMAKU, binding) }
        assertTrue(resABA.abortedBySessionChange)
        assertEquals(1, resABA.enqueuedCount)
        assertEquals(2, resABA.unattemptedCount)
        assertEquals(3, resABA.enqueuedCount + resABA.skippedCount + resABA.failedCount + resABA.cancelledOrSupersededCount + resABA.unattemptedCount)
        assertEquals(listOf("sm1" to ownerA), reserved.map { it.videoId to it.ownerAccountKey })
        assertEquals(1, synced.size)
        assertTrue(resABA.actionMessage().contains("未試行 2件"))

        // ログアウト時は即座に中止し書込0件
        val reservedLogout = mutableListOf<DownloadedVideoItem>()
        val sessionLogout = MutableStateFlow(UserSession(userId = 1L, userSessionCookie = "user_session=A"))
        val trackerLogout = tracker(sessionLogout, CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler)))
        val genLogout = trackerLogout.state.value.generation
        sessionLogout.value = UserSession()
        val managerLogout = OfflineDownloadManager(
            downloadRepository = fakeRepo(reservedLogout),
            offlineDownloader = null,
            startService = { _, _, _ -> },
            syncQueuedAndAwait = { Result.success(it.toSet()) },
            accountSessionTracker = trackerLogout,
        )
        val resLogout = runBlocking {
            managerLogout.enqueueBatch(videos, emptyList(), DownloadType.VIDEO_AND_DANMAKU, BatchEnqueueAccountBinding(ownerA, genLogout))
        }
        assertTrue(resLogout.abortedBySessionChange)
        assertTrue(reservedLogout.isEmpty())
        assertEquals(3, resLogout.unattemptedCount)
    }

    @Test
    fun `削除や再予約との競合時はconfirmQueueSyncでobsoleteに分類されローカルは従来通り動く`() = runTest {
        val sessionFlow = MutableStateFlow(UserSession(userId = 1L, userSessionCookie = "user_session=A"))
        val tracker = tracker(sessionFlow, CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler)))
        val ownerA = DownloadedVideoItem.accountKeyForSession(1L, true)
        val binding = BatchEnqueueAccountBinding(ownerA, tracker.state.value.generation)

        val reserved = mutableListOf<DownloadedVideoItem>()
        val repo = fakeRepo(reserved) { item ->
            if (item.videoId == "sm2") {
                // sm1 が外部で再予約（reservationId差し替え）され、さらにセッションが B へ交代
                reserved[0] = reserved[0].copy(reservationId = "other-res")
                sessionFlow.value = UserSession(userId = 2L, userSessionCookie = "user_session=B")
            }
            DownloadEnqueueResult.Enqueued
        }
        val manager = OfflineDownloadManager(
            downloadRepository = repo,
            offlineDownloader = null,
            startService = { _, _, _ -> },
            syncQueuedAndAwait = { keys ->
                // sm1 は削除・差し替え済みとして同期結果に含まれない、sm2 は確定
                Result.success(keys.filter { it.videoId == "sm2" }.toSet())
            },
            accountSessionTracker = tracker,
        )
        val res = runBlocking {
            manager.enqueueBatch(listOf(video("sm1"), video("sm2"), video("sm3")), emptyList(), DownloadType.VIDEO_AND_DANMAKU, binding)
        }
        assertEquals(1, res.enqueuedCount)
        assertEquals(1, res.cancelledOrSupersededCount)
        assertEquals(1, res.unattemptedCount)
        assertTrue(reserved.none { it.ownerAccountKey != ownerA })

        // ローカル由来 (accountBinding == null) はセッション変更後も従来通り予約できる
        val localReserved = mutableListOf<DownloadedVideoItem>()
        val localManager = OfflineDownloadManager(
            downloadRepository = fakeRepo(localReserved),
            offlineDownloader = null,
            startService = { _, _, _ -> },
            syncQueuedAndAwait = { Result.success(it.toSet()) },
            accountSessionTracker = tracker,
        )
        val localRes = runBlocking { localManager.enqueueBatch(listOf(video("smLocal")), emptyList(), DownloadType.VIDEO_AND_DANMAKU, null) }
        assertEquals(1, localRes.enqueuedCount)
    }

    @Test
    fun `getAllDownloadsやreserveのCancellationExceptionを消さず再送出する`() = runTest {
        val repo = object : DownloadRepository by f5UnusedProxy() {
            override fun getAllDownloads(): Flow<List<DownloadedVideoItem>> = flow {
                throw CancellationException("cancelled")
            }
        }
        val manager = OfflineDownloadManager(
            downloadRepository = repo,
            offlineDownloader = null,
            startService = { _, _, _ -> },
            syncQueuedAndAwait = { Result.success(emptySet()) },
        )
        val caught = runCatching {
            runBlocking { manager.enqueueBatch(listOf(video("sm1")), emptyList(), DownloadType.VIDEO_AND_DANMAKU) }
        }.exceptionOrNull()
        assertTrue(caught is CancellationException)
    }

    private fun fakeRepo(
        reserved: MutableList<DownloadedVideoItem>,
        onReserve: (DownloadedVideoItem) -> DownloadEnqueueResult = { DownloadEnqueueResult.Enqueued },
    ): DownloadRepository = object : DownloadRepository by f5UnusedProxy() {
        override fun getAllDownloads(): Flow<List<DownloadedVideoItem>> = flowOf(emptyList())
        override fun getDownload(videoId: String): DownloadedVideoItem? = reserved.lastOrNull { it.videoId == videoId }
        override fun reserveDownload(item: DownloadedVideoItem): DownloadEnqueueResult {
            reserved += item
            return onReserve(item)
        }
        override fun updateStatus(videoId: String, status: DownloadStatus, progressPercent: Int, errorMessage: String?) = Unit
        override fun updateStatusIfCurrent(videoId: String, expectedStatus: DownloadStatus, newStatus: DownloadStatus, progressPercent: Int, errorMessage: String?, expectedReservationId: String?) = true
    }

    private fun tracker(sessionFlow: MutableStateFlow<UserSession>, scope: CoroutineScope): AccountSessionTracker {
        val auth = AuthRepository::class.java.let { cls ->
            cls.cast(Proxy.newProxyInstance(cls.classLoader, arrayOf(cls)) { _, m, _ ->
                if (m.name == "getUserSession") sessionFlow else error(m.name)
            })!!
        }
        return AccountSessionTracker(auth, scope)
    }

    private fun video(id: String) = VideoSummary(id, id, 1, 0, 0, 0, 60, "", "")
}

private inline fun <reified T> f5UnusedProxy(): T = T::class.java.let { t ->
    t.cast(Proxy.newProxyInstance(t.classLoader, arrayOf(t)) { _, m, _ -> error("想定外: ${m.name}") })!!
}
