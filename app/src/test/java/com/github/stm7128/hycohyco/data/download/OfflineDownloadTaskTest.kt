package com.github.stm7128.hycohyco.data.download

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class OfflineDownloadTaskTest {
    @Test
    fun `通信失敗を回収して次の予約を処理する`() = runBlocking {
        val events = mutableListOf<String>()
        for (id in listOf("先頭", "後続")) {
            runOfflineDownloadTask(
                onStarted = {},
                onCancelled = { error("通信失敗を中止として処理した") },
                onFailure = { events += "$id：${it.message}" },
                download = {
                    if (id == "先頭") throw IOException("通信失敗")
                    events += "$id：完了"
                }
            )
        }
        assertEquals(listOf("先頭：通信失敗", "後続：完了"), events)
    }

    @Test
    fun `項目だけの中止では停止後に後始末してワーカーを継続する`() = runBlocking {
        val events = mutableListOf<String>()
        val started = CompletableDeferred<Job>()
        val downloading = CompletableDeferred<Unit>()
        val worker = launch {
            runOfflineDownloadTask(
                onStarted = { started.complete(it) },
                onCancelled = { events += "後始末" },
                onFailure = { error("中止を通信失敗として処理した") },
                download = {
                    try {
                        downloading.complete(Unit)
                        awaitCancellation()
                    } finally {
                        events += "保存停止"
                    }
                }
            )
            events += "後続"
        }
        downloading.await()
        started.await().cancel()
        worker.join()

        assertEquals(listOf("保存停止", "後始末", "後続"), events)
    }

    @Test
    fun `ワーカー停止時は実行中の項目だけを後始末する`() = runBlocking {
        val events = mutableListOf<String>()
        val downloading = CompletableDeferred<Unit>()
        val worker = launch {
            runOfflineDownloadTask(
                onStarted = {},
                onCancelled = { events += "後始末" },
                onFailure = { error("停止を通信失敗として処理した") },
                download = {
                    downloading.complete(Unit)
                    awaitCancellation()
                }
            )
            events += "後続"
        }
        downloading.await()
        worker.cancelAndJoin()

        assertEquals(listOf("後始末"), events)
    }
}
