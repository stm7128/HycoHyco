package com.github.stm7128.hycohyco.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * [insertPlayNextInQueue] および [appendToPlaybackQueue] の純粋リスト遷移テスト。
 */
class PlaybackQueueOperationsTest {

    @Test
    fun `再生中動画の直後へターゲットを挿入できる`() {
        val result = insertPlayNextInQueue(
            currentVideoId = "sm1",
            currentQueue = listOf("sm1", "sm2", "sm3"),
            targetVideoId = "sm99"
        )
        assertEquals(listOf("sm1", "sm99", "sm2", "sm3"), result)
    }

    @Test
    fun `キューが空で再生中動画がある場合は現在動画と次動画を組にして保持する`() {
        val result = insertPlayNextInQueue(
            currentVideoId = "sm1",
            currentQueue = emptyList(),
            targetVideoId = "sm99"
        )
        assertEquals(listOf("sm1", "sm99"), result)
    }

    @Test
    fun `既にキュー後方にある動画を次に再生へ選ぶと重複せず直後へ移動する`() {
        val result = insertPlayNextInQueue(
            currentVideoId = "sm1",
            currentQueue = listOf("sm1", "sm2", "sm99", "sm3"),
            targetVideoId = "sm99"
        )
        assertEquals(listOf("sm1", "sm99", "sm2", "sm3"), result)
    }

    @Test
    fun `再生中と同じ動画IDを指定した場合はキューを変更しない`() {
        val initial = listOf("sm1", "sm2")
        assertEquals(initial, insertPlayNextInQueue("sm1", initial, "sm1"))
        assertEquals(initial, appendToPlaybackQueue("sm1", initial, "sm1"))
    }

    @Test
    fun `キュー末尾追加は現在動画を含めつつ重複排除して末尾に並べる`() {
        assertEquals(
            listOf("sm1", "sm50"),
            appendToPlaybackQueue("sm1", emptyList(), "sm50")
        )
        assertEquals(
            listOf("sm1", "sm3", "sm2"),
            appendToPlaybackQueue("sm1", listOf("sm1", "sm2", "sm3"), "sm2")
        )
    }

    @Test
    fun currentLoadingIdKeepsMixedPlaylistOrder() {
        val mixed = listOf("sm1", "ss2", "sm3")
        val (result, queue) = decideQueueAction("ss2", mixed, "sm4", true)
        assertEquals(QueueActionResult.ADDED, result)
        assertEquals(listOf("sm1", "ss2", "sm4", "sm3"), queue)
    }

    @Test
    fun invalidAndDuplicateActionsDoNotMutateQueue() {
        val queue = listOf("sm1", "sm2")
        assertEquals(QueueActionResult.INVALID to queue, decideQueueAction("sm1", queue, "", false))
        assertEquals(QueueActionResult.UNCHANGED to queue, decideQueueAction("sm1", queue, "sm1", true))
        assertEquals(QueueActionResult.UNCHANGED to queue, decideQueueAction("sm1", queue, "sm2", true))
        assertEquals(QueueActionResult.START_NOW to listOf("sm3"), decideQueueAction(null, queue, "sm3", false))
    }
}
