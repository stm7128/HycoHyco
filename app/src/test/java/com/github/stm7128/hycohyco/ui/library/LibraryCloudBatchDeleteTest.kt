package com.github.stm7128.hycohyco.ui.library

import com.github.stm7128.hycohyco.data.api.NicoApiException
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * M68-3b のクラウド一括削除・解除 全 12 ケース分類およびトークン消費検証（C01〜C12）。
 */
class LibraryCloudBatchDeleteTest {

    @Test
    fun `C01_C02_C05_成功と不正IDと404を区別し合計件数が一致する`() = runBlocking {
        val result = executeCloudBatchDelete(
            targets = listOf("ok", "", "missing404", "ok2"),
            validateId = { it.isNotBlank() && !it.equals("all", ignoreCase = true) },
            isSessionCurrent = { true },
            sendDelete = { id ->
                when (id) {
                    "missing404" -> Result.failure(NicoApiException(404, "not found"))
                    else -> Result.success(Unit)
                }
            },
            intervalMs = 0L,
        )
        assertEquals(4, result.totalCount)
        assertEquals(listOf("ok", "ok2"), result.succeededKeys)
        assertEquals(1, result.alreadyDeleted404Count)
        assertEquals(1, result.invalidIdFailedCount)
        assertEquals(0, result.failedCount)
        assertEquals(0, result.unknownCount)
        assertEquals(0, result.unprocessedCount)
        assertTrue(result.shouldReload)
        assertEquals(
            result.totalCount,
            result.succeededCount + result.alreadyDeleted404Count + result.invalidIdFailedCount +
                result.failedCount + result.unknownCount + result.unprocessedCount,
        )

        // Y-02: 不正 ID のみでは shouldReload == false
        val onlyInvalid = executeCloudBatchDelete(
            targets = listOf("", "all"),
            validateId = { it.isNotBlank() && !it.equals("all", ignoreCase = true) },
            isSessionCurrent = { true },
            sendDelete = { Result.success(Unit) },
            intervalMs = 0L,
        )
        assertEquals(2, onlyInvalid.invalidIdFailedCount)
        assertFalse(onlyInvalid.shouldReload)
    }

    @Test
    fun `C03_C04_C06_401_403_429で即中断し再読込を抑止する`() = runBlocking {
        val r401 = executeCloudBatchDelete(
            targets = listOf("a", "b", "c"),
            validateId = { true },
            isSessionCurrent = { true },
            sendDelete = { Result.failure(NicoApiException(401, "unauth")) },
            intervalMs = 0L,
        )
        assertEquals(CloudBatchStopReason.UNAUTHORIZED_401, r401.stopReason)
        assertEquals(1, r401.failedCount)
        assertEquals(2, r401.unprocessedCount)
        assertFalse(r401.shouldReload)

        val r403 = executeCloudBatchDelete(
            targets = listOf("a", "b"),
            validateId = { true },
            isSessionCurrent = { true },
            sendDelete = { Result.failure(NicoApiException(403, "forbidden")) },
            intervalMs = 0L,
        )
        assertEquals(CloudBatchStopReason.FORBIDDEN_403, r403.stopReason)
        assertEquals(1, r403.failedCount)
        assertEquals(1, r403.unprocessedCount)
        assertFalse(r403.shouldReload)

        val r5xx = executeCloudBatchDelete(
            targets = listOf("1", "ok", "2", "3", "4", "rest"),
            validateId = { true },
            isSessionCurrent = { true },
            sendDelete = { id ->
                if (id == "ok") Result.success(Unit) else Result.failure(NicoApiException(503, "unavailable"))
            },
            intervalMs = 0L,
        )
        assertEquals(CloudBatchStopReason.SERVER_ERROR_LIMIT, r5xx.stopReason)
        assertEquals(listOf("ok"), r5xx.succeededKeys)
        assertEquals(4, r5xx.unknownCount)
        assertEquals(1, r5xx.unprocessedCount)
        assertTrue(r5xx.shouldReload)

        val r429 = executeCloudBatchDelete(
            targets = listOf("a", "b"),
            validateId = { true },
            isSessionCurrent = { true },
            sendDelete = { Result.failure(NicoApiException(429, "rate limit", retryAfterSeconds = 30L)) },
            intervalMs = 0L,
        )
        assertEquals(CloudBatchStopReason.RATE_LIMITED_429, r429.stopReason)
        assertEquals(30L, r429.retryAfterSeconds)
        assertEquals(1, r429.failedCount)
        assertEquals(1, r429.unprocessedCount)
        assertFalse(r429.shouldReload)
        assertTrue(buildCloudBatchDeleteSummaryMessage("削除", r429).contains("30秒後"))
    }

    @Test
    fun `C07_C08_C09_C10_通信断と送信後キャンセルはunknownに分類する`() = runBlocking {
        val rNet = executeCloudBatchDelete(
            targets = listOf("a", "b"),
            validateId = { true },
            isSessionCurrent = { true },
            sendDelete = { throw IOException("timeout") },
            intervalMs = 0L,
        )
        assertEquals(1, rNet.unknownCount)
        assertEquals(1, rNet.unprocessedCount)
        assertFalse(rNet.shouldReload)

        var partial: CloudBatchDeleteResult<String>? = null
        var caughtCancel: CancellationException? = null
        try {
            executeCloudBatchDelete(
                targets = listOf("a", "b", "c"),
                validateId = { true },
                isSessionCurrent = { true },
                sendDelete = { throw CancellationException("cancelled after send") },
                intervalMs = 0L,
                onCancelledResult = { partial = it },
            )
        } catch (ce: CancellationException) {
            caughtCancel = ce
        }
        assertNotNull(caughtCancel)
        val rCancel = requireNotNull(partial)
        assertEquals(CloudBatchStopReason.CANCELLED, rCancel.stopReason)
        assertEquals(1, rCancel.unknownCount)
        assertEquals(2, rCancel.unprocessedCount)
        assertFalse(rCancel.shouldReload)

        // 送信前待機中のキャンセルは unknownCount = 0・残件を unprocessed にして再送出する
        val delayEntered = CompletableDeferred<Unit>()
        var preSendPartial: CloudBatchDeleteResult<String>? = null
        var preSendCaught: CancellationException? = null
        val job = launch {
            try {
                executeCloudBatchDelete(
                    targets = listOf("a", "b", "c"),
                    validateId = { true },
                    isSessionCurrent = { true },
                    sendDelete = { Result.success(Unit) },
                    intervalMs = 5_000L,
                    onCancelledResult = { preSendPartial = it },
                )
            } catch (ce: CancellationException) {
                preSendCaught = ce
            }
        }
        kotlinx.coroutines.yield()
        delayEntered.complete(Unit)
        job.cancel()
        job.join()
        assertNotNull(preSendCaught)
        val pre = requireNotNull(preSendPartial)
        assertEquals(listOf("a"), pre.succeededKeys)
        assertEquals(0, pre.unknownCount)
        assertEquals(2, pre.unprocessedCount)
    }

    @Test
    fun `C11_C12_使い捨て確認トークンは1回消費で無効化されセッション切替で破棄される`() {
        val coordinator = CloudBatchCoordinator()
        val guard = SessionRequestGuard(userId = 10L, sessionCookie = "secret-cookie", generation = 1L)
        val token = coordinator.issueConfirmation(guard)

        assertNotNull(coordinator.consumeConfirmation(token))
        assertNull(coordinator.consumeConfirmation(token))

        val token2 = coordinator.issueConfirmation(guard)
        coordinator.invalidate()
        assertNull(coordinator.consumeConfirmation(token2))
    }
}
