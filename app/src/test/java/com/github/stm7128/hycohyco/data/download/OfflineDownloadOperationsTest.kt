package com.github.stm7128.hycohyco.data.download

import com.github.stm7128.hycohyco.domain.model.DownloadDeleteOutcome
import com.github.stm7128.hycohyco.domain.model.DownloadEnqueueResult
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineDownloadOperationsTest {
    @Test(timeout = 5_000)
    fun `削除は保存停止と後始末を待ち対象の再予約を防ぐ`() = runBlocking {
        val operations = OfflineDownloadOperations()
        val writing = CompletableDeferred<Unit>()
        val stopped = CompletableDeferred<Unit>()
        val cleanup = CompletableDeferred<Unit>()
        val deleted = AtomicBoolean(false)
        val worker = launch(start = CoroutineStart.UNDISPATCHED) {
            operations.runTask(
                videoId = "sm9",
                onCancelled = {
                    assertTrue(stopped.isCompleted)
                    cleanup.await()
                },
                onFailure = { throw it },
                download = {
                    try {
                        writing.complete(Unit)
                        awaitCancellation()
                    } finally {
                        stopped.complete(Unit)
                    }
                }
            )
        }
        writing.await()
        val deleteOutcome = CompletableDeferred<DownloadDeleteOutcome>()
        val deletion = launch(start = CoroutineStart.UNDISPATCHED) {
            deleteOutcome.complete(
                operations.delete(
                    videoId = "sm9",
                    shouldProceedDelete = { true },
                ) {
                    deleted.set(true)
                    1
                }
            )
        }

        stopped.await()
        assertFalse(deleted.get())
        assertEquals(
            DownloadEnqueueResult.DeletingInProgress,
            operations.reserve("sm9") { error("削除中の動画を予約した") }
        )
        assertEquals(DownloadEnqueueResult.Enqueued, operations.reserve("sm10") { DownloadEnqueueResult.Enqueued })
        cleanup.complete(Unit)

        deletion.join()
        worker.join()
        assertTrue(deleted.get())
        assertEquals(DownloadDeleteOutcome.DELETED, deleteOutcome.await())
        assertEquals(DownloadEnqueueResult.Enqueued, operations.reserve("sm9") { DownloadEnqueueResult.Enqueued })
    }
}
