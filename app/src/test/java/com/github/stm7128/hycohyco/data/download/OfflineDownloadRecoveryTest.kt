package com.github.stm7128.hycohyco.data.download

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.github.stm7128.hycohyco.data.local.AuthPreferencesDataSource
import com.github.stm7128.hycohyco.data.local.SessionCipher
import com.github.stm7128.hycohyco.domain.model.DownloadEnqueueResult
import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.DownloadType
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.repository.DownloadRepository
import java.io.IOException
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineDownloadRecoveryTest {

    @Test
    fun `起動時復旧計画は同一アカウント待機のみ再開しGUESTとUNKNOWNと別アカウントとDOWNLOADINGを区別する`() {
        val downloads = listOf(
            item("sm_done", DownloadStatus.COMPLETED, "user:10"),
            item("sm_fail", DownloadStatus.FAILED, "user:10"),
            item("sm_dl", DownloadStatus.DOWNLOADING, DownloadedVideoItem.ACCOUNT_KEY_GUEST),
            item("sm_guest_q", DownloadStatus.QUEUED, DownloadedVideoItem.ACCOUNT_KEY_GUEST),
            item("sm_unknown_q", DownloadStatus.QUEUED, DownloadedVideoItem.ACCOUNT_KEY_UNKNOWN),
            item("sm_other_q", DownloadStatus.QUEUED, "user:99"),
        )

        val guestPlan = resolveStartupDownloadRecoveryPlan(downloads, DownloadedVideoItem.ACCOUNT_KEY_GUEST)
        assertEquals(listOf("sm_guest_q"), guestPlan.resumableTasks.map { it.videoId })
        assertEquals(listOf("sm_dl", "sm_unknown_q", "sm_other_q"), guestPlan.failActions.map { it.videoId })
        assertTrue(guestPlan.failActions.first { it.videoId == "sm_unknown_q" }.errorMessage.contains("確認できない"))
        assertTrue(guestPlan.failActions.first { it.videoId == "sm_other_q" }.errorMessage.contains("アカウント切替"))
        assertTrue(guestPlan.failActions.all { it.deletePartialFiles })

        val loggedInPlan = resolveStartupDownloadRecoveryPlan(downloads, "user:99")
        assertEquals(listOf("sm_other_q"), loggedInPlan.resumableTasks.map { it.videoId })
        assertTrue(loggedInPlan.failActions.any { it.videoId == "sm_guest_q" })
    }

    @Test
    fun `起動時復旧は新規予約0件でも1度だけ実行されサービス同期失敗や未確認時はFAILEDへ移行する`() = runBlocking {
        val dbItems = linkedMapOf(
            "sm_ok" to item("sm_ok", DownloadStatus.QUEUED, DownloadedVideoItem.ACCOUNT_KEY_GUEST),
            "sm_drop" to item("sm_drop", DownloadStatus.QUEUED, DownloadedVideoItem.ACCOUNT_KEY_GUEST),
            "sm_unknown" to item("sm_unknown", DownloadStatus.QUEUED, DownloadedVideoItem.ACCOUNT_KEY_UNKNOWN),
            "sm_completed" to item("sm_completed", DownloadStatus.COMPLETED, "user:10"),
        )
        var syncCalls = 0
        val repo = object : DownloadRepository by unusedProxy() {
            override fun getAllDownloads() = MutableStateFlow(dbItems.values.toList())
            override fun getDownload(videoId: String) = dbItems[videoId]
            override fun reserveDownload(item: DownloadedVideoItem): DownloadEnqueueResult {
                dbItems[item.videoId] = item
                return DownloadEnqueueResult.Enqueued
            }
            override fun updateStatus(videoId: String, status: DownloadStatus, progressPercent: Int, errorMessage: String?) {
                dbItems[videoId]?.let { dbItems[videoId] = it.copy(status = status, progressPercent = progressPercent, errorMessage = errorMessage) }
            }
            override fun updateStatusIfCurrent(
                videoId: String, expectedStatus: DownloadStatus, newStatus: DownloadStatus,
                progressPercent: Int, errorMessage: String?, expectedReservationId: String?,
            ): Boolean {
                val cur = dbItems[videoId]?.takeIf { it.status == expectedStatus } ?: return false
                if (expectedReservationId != null && cur.reservationId != expectedReservationId) return false
                dbItems[videoId] = cur.copy(status = newStatus, progressPercent = progressPercent, errorMessage = errorMessage)
                return true
            }
        }
        val manager = OfflineDownloadManager(
            downloadRepository = repo,
            offlineDownloader = null,
            startService = { _, _, _ -> },
            syncQueuedAndAwait = {
                syncCalls++
                Result.success(setOf(DownloadReservationKey("sm_ok", "res-sm_ok")))
            },
        )

        manager.recoverInterruptedDownloads()
        manager.recoverInterruptedDownloads()

        assertEquals(1, syncCalls)
        assertEquals(DownloadStatus.COMPLETED, dbItems["sm_completed"]?.status)
        assertEquals(DownloadStatus.QUEUED, dbItems["sm_ok"]?.status)
        assertEquals(DownloadStatus.FAILED, dbItems["sm_drop"]?.status)
        assertEquals("待機中の保存を開始できませんでした", dbItems["sm_drop"]?.errorMessage)
        assertEquals(DownloadStatus.FAILED, dbItems["sm_unknown"]?.status)

        // DB キュー読込エラー時は全待機項目を FAILED へ移行する
        val failingRepoDb = linkedMapOf("sm_a" to item("sm_a", DownloadStatus.QUEUED, DownloadedVideoItem.ACCOUNT_KEY_GUEST))
        val failRepo = object : DownloadRepository by unusedProxy() {
            override fun getAllDownloads() = MutableStateFlow(failingRepoDb.values.toList())
            override fun getDownload(videoId: String) = failingRepoDb[videoId]
            override fun updateStatus(videoId: String, status: DownloadStatus, progressPercent: Int, errorMessage: String?) {
                failingRepoDb[videoId]?.let { failingRepoDb[videoId] = it.copy(status = status, errorMessage = errorMessage) }
            }
            override fun updateStatusIfCurrent(
                videoId: String, expectedStatus: DownloadStatus, newStatus: DownloadStatus,
                progressPercent: Int, errorMessage: String?, expectedReservationId: String?,
            ): Boolean {
                val cur = failingRepoDb[videoId]?.takeIf { it.status == expectedStatus } ?: return false
                if (expectedReservationId != null && cur.reservationId != expectedReservationId) return false
                failingRepoDb[videoId] = cur.copy(status = newStatus, progressPercent = progressPercent, errorMessage = errorMessage)
                return true
            }
        }
        val failManager = OfflineDownloadManager(
            downloadRepository = failRepo,
            offlineDownloader = null,
            startService = { _, _, _ -> },
            syncQueuedAndAwait = { Result.failure(IOException("キュー読込失敗")) },
        )
        failManager.recoverInterruptedDownloads()
        assertEquals(DownloadStatus.FAILED, failingRepoDb["sm_a"]?.status)
    }

    @Test
    fun `DL実行直前のアカウント照合は予約元不一致とUNKNOWNを通信前に遮断する`() = runBlocking<Unit> {
        val sessionStore = MutableStateFlow(emptyPreferences())
        val ds = object : DataStore<Preferences> {
            override val data = sessionStore
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences) =
                transform(sessionStore.value).also { sessionStore.value = it }
        }
        val cipher = object : SessionCipher {
            override fun encrypt(session: UserSession) = "${session.userId}|${session.userSessionCookie}"
            override fun decrypt(encoded: String): UserSession {
                val parts = encoded.split("|", limit = 2)
                return UserSession(
                    userSessionCookie = parts.getOrElse(1) { "" },
                    userId = parts[0].toLongOrNull() ?: 0L,
                )
            }
        }
        val auth = AuthPreferencesDataSource(ds, cipher)
        auth.saveSession(UserSession(userSessionCookie = "cookieA", userId = 100L))

        val cookie = resolveVerifiedDownloadCookie(auth, "user:100")
        assertEquals("user_session=cookieA", cookie)

        // 2件目の開始前にアカウント B へ切り替わった場合は遮断される
        auth.saveSession(UserSession(userSessionCookie = "cookieB", userId = 200L))
        assertThrows(DownloadAccountMismatchException::class.java) {
            runBlocking { resolveVerifiedDownloadCookie(auth, "user:100") }
        }

        // ログアウト後 (GUEST) と UNKNOWN の検証
        auth.clearSession()
        assertEquals("", resolveVerifiedDownloadCookie(auth, DownloadedVideoItem.ACCOUNT_KEY_GUEST))
        assertThrows(DownloadAccountMismatchException::class.java) {
            runBlocking { resolveVerifiedDownloadCookie(auth, DownloadedVideoItem.ACCOUNT_KEY_UNKNOWN) }
        }
    }

    @Test
    fun `途中ファイル削除がIOExceptionでも後続復旧を継続しキュー同期待機は先行をキャンセルしない`() = runBlocking {
        val dbItems = linkedMapOf(
            "sm_bad" to item("sm_bad", DownloadStatus.DOWNLOADING, DownloadedVideoItem.ACCOUNT_KEY_GUEST),
            "sm_next" to item("sm_next", DownloadStatus.DOWNLOADING, DownloadedVideoItem.ACCOUNT_KEY_GUEST),
        )
        val repo = object : DownloadRepository by unusedProxy() {
            override fun getAllDownloads() = MutableStateFlow(dbItems.values.toList())
            override fun getDownload(videoId: String) = dbItems[videoId]
            override fun updateStatus(videoId: String, status: DownloadStatus, progressPercent: Int, errorMessage: String?) {
                dbItems[videoId]?.let { dbItems[videoId] = it.copy(status = status, errorMessage = errorMessage) }
            }
            override fun updateStatusIfCurrent(
                videoId: String, expectedStatus: DownloadStatus, newStatus: DownloadStatus,
                progressPercent: Int, errorMessage: String?, expectedReservationId: String?,
            ): Boolean {
                val cur = dbItems[videoId]?.takeIf { it.status == expectedStatus } ?: return false
                if (expectedReservationId != null && cur.reservationId != expectedReservationId) return false
                dbItems[videoId] = cur.copy(status = newStatus, progressPercent = progressPercent, errorMessage = errorMessage)
                return true
            }
        }
        val firstSyncEntered = CompletableDeferred<Unit>()
        val allowFirstSyncFinish = CompletableDeferred<Unit>()
        var concurrentCalls = 0
        var maxConcurrent = 0
        val manager = OfflineDownloadManager(
            downloadRepository = repo,
            offlineDownloader = null,
            startService = { _, _, _ -> },
            syncQueuedAndAwait = { keys ->
                concurrentCalls++
                if (concurrentCalls > maxConcurrent) maxConcurrent = concurrentCalls
                if (!firstSyncEntered.isCompleted) {
                    firstSyncEntered.complete(Unit)
                    allowFirstSyncFinish.await()
                }
                concurrentCalls--
                Result.success(keys.toSet())
            },
            deletePartialFiles = { videoId -> if (videoId == "sm_bad") throw IOException("削除失敗") },
        )
        manager.recoverInterruptedDownloads()
        assertEquals(DownloadStatus.FAILED, dbItems["sm_bad"]?.status)
        assertEquals(DownloadStatus.FAILED, dbItems["sm_next"]?.status)

        val (timedOutId, w1) = OfflineDownloadQueueSyncNotifier.prepareWaiter()
        val (activeId, w2) = OfflineDownloadQueueSyncNotifier.prepareWaiter()
        assertFalse(w1.isCancelled)
        OfflineDownloadQueueSyncNotifier.clearWaiter(timedOutId, w1)
        assertTrue(w1.isCancelled)
        val expectedKeys = setOf(DownloadReservationKey("sm1", "res-1"), DownloadReservationKey("sm2", "res-2"))
        OfflineDownloadQueueSyncNotifier.notifySuccess(timedOutId, setOf(DownloadReservationKey("stale_only", "res-stale")))
        assertFalse(w2.isCompleted)
        OfflineDownloadQueueSyncNotifier.notifySuccess(activeId, expectedKeys)
        assertEquals(expectedKeys, w2.await().getOrThrow())

        // syncMutex 直列化確認: 2つの同期要求が同時に confirmQueueSync 内へ入らない
        val batchDb = java.util.concurrent.ConcurrentHashMap<String, DownloadedVideoItem>()
        val batchRepo = object : DownloadRepository by unusedProxy() {
            override fun getAllDownloads() = MutableStateFlow(batchDb.values.toList())
            override fun getDownload(videoId: String) = batchDb[videoId]
            override fun reserveDownload(item: DownloadedVideoItem): DownloadEnqueueResult {
                batchDb[item.videoId] = item
                return DownloadEnqueueResult.Enqueued
            }
            override fun updateStatus(videoId: String, status: DownloadStatus, progressPercent: Int, errorMessage: String?) {
                batchDb[videoId]?.let { batchDb[videoId] = it.copy(status = status, errorMessage = errorMessage) }
            }
            override fun updateStatusIfCurrent(
                videoId: String, expectedStatus: DownloadStatus, newStatus: DownloadStatus,
                progressPercent: Int, errorMessage: String?, expectedReservationId: String?,
            ): Boolean {
                val cur = batchDb[videoId]?.takeIf { it.status == expectedStatus } ?: return false
                if (expectedReservationId != null && cur.reservationId != expectedReservationId) return false
                batchDb[videoId] = cur.copy(status = newStatus, progressPercent = progressPercent, errorMessage = errorMessage)
                return true
            }
        }
        val serialEntered = CompletableDeferred<Unit>()
        val allowSerialFinish = CompletableDeferred<Unit>()
        var serialConcurrent = 0
        var serialMaxConcurrent = 0
        val serialManager = OfflineDownloadManager(
            downloadRepository = batchRepo,
            offlineDownloader = null,
            startService = { _, _, _ -> },
            syncQueuedAndAwait = { keys ->
                serialConcurrent++
                if (serialConcurrent > serialMaxConcurrent) serialMaxConcurrent = serialConcurrent
                try {
                    if (!serialEntered.isCompleted) serialEntered.complete(Unit)
                    allowSerialFinish.await()
                    Result.success(keys.toSet())
                } finally {
                    serialConcurrent--
                }
            },
        )
        serialManager.recoverInterruptedDownloads()
        val batchJob1 = async(Dispatchers.Default) {
            serialManager.enqueueBatch(
                listOf(VideoSummary("sm_b1", "b1", 1, 0, 0, 0, 10, "", "")),
                emptyList(),
                DownloadType.VIDEO_AND_DANMAKU,
            )
        }
        serialEntered.await()
        val batchJob2 = async(Dispatchers.Default) {
            serialManager.enqueueBatch(
                listOf(VideoSummary("sm_b2", "b2", 1, 0, 0, 0, 10, "", "")),
                emptyList(),
                DownloadType.VIDEO_AND_DANMAKU,
            )
        }
        allowSerialFinish.complete(Unit)
        batchJob1.await()
        batchJob2.await()
        assertEquals(1, serialMaxConcurrent)
    }

    private fun item(id: String, status: DownloadStatus, accountKey: String) = DownloadedVideoItem(
        videoId = id, title = id, durationMs = 10_000L, status = status, ownerAccountKey = accountKey, reservationId = "res-$id",
    )

    private inline fun <reified T> unusedProxy(): T {
        val type = T::class.java
        return type.cast(Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, m, _ ->
            error("想定外: ${m.name}")
        })!!
    }
}
