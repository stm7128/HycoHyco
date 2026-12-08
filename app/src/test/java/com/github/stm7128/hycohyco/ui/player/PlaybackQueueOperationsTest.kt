package com.github.stm7128.hycohyco.ui.player

import com.github.stm7128.hycohyco.domain.model.VideoDetail
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * [PlaybackQueueOperations] の純粋リスト遷移・ナビゲーション・メタデータ解決テスト。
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

    @Test
    fun `キューアイテムの並び替えと境界外ガードが正しく動作する`() {
        val initial = listOf("sm1", "sm2", "sm3")
        assertEquals(listOf("sm1", "sm3", "sm2"), movePlaybackQueueItem(initial, 2, 1))
        assertEquals(listOf("sm2", "sm1", "sm3"), movePlaybackQueueItem(initial, 0, 1))
        assertEquals(initial, movePlaybackQueueItem(initial, 1, 1))
        assertEquals(initial, movePlaybackQueueItem(initial, -1, 1))
        assertEquals(initial, movePlaybackQueueItem(initial, 1, 3))
    }

    @Test
    fun `個別削除は待機動画のみ削除し現在再生中と境界外は無変更にする`() {
        val initial = listOf("sm1", "sm2", "sm3")
        assertEquals(listOf("sm1", "sm3"), removePlaybackQueueItem(initial, 1, "sm1"))
        assertEquals(listOf("sm2", "sm3"), removePlaybackQueueItem(initial, 0, "sm2"))
        assertEquals(initial, removePlaybackQueueItem(initial, 0, "sm1"))
        assertEquals(initial, removePlaybackQueueItem(initial, -1, "sm1"))
        assertEquals(initial, removePlaybackQueueItem(initial, 5, "sm1"))
    }

    @Test
    fun `指定アイテムを次に再生へ移動でき再生中自身は無変更にする`() {
        val initial = listOf("sm1", "sm2", "sm3", "sm4")
        assertEquals(listOf("sm1", "sm4", "sm2", "sm3"), moveQueueItemToPlayNext(initial, 3, "sm1"))
        assertEquals(initial, moveQueueItemToPlayNext(initial, 0, "sm1"))
        assertEquals(initial, moveQueueItemToPlayNext(initial, 9, "sm1"))
    }

    @Test
    fun `前後スキップと残数ナビゲーション状態を正確に算出する`() {
        val queue = listOf("sm1", "sm2", "sm3")
        val first = resolveQueueNavigation(queue, "sm1")
        assertEquals(0, first.currentIndex)
        assertNull(first.previousVideoId)
        assertEquals("sm2", first.nextVideoId)
        assertEquals(2, first.remainingCount)

        val middle = resolveQueueNavigation(queue, "sm2")
        assertEquals(1, middle.currentIndex)
        assertEquals("sm1", middle.previousVideoId)
        assertEquals("sm3", middle.nextVideoId)
        assertEquals(1, middle.remainingCount)

        val last = resolveQueueNavigation(queue, "sm3")
        assertEquals(2, last.currentIndex)
        assertEquals("sm2", last.previousVideoId)
        assertNull(last.nextVideoId)
        assertEquals(0, last.remainingCount)

        val missing = resolveQueueNavigation(queue, "sm99")
        assertEquals(-1, missing.currentIndex)
        assertNull(missing.previousVideoId)
        assertNull(missing.nextVideoId)
        assertEquals(3, missing.remainingCount)
    }

    @Test
    fun `既知メタデータ合成はキュー外を整理しつつ詳細と関連動画を補完し未解決IDだけを返す`() {
        val detail = VideoDetail(
            id = "sm1",
            title = "再生中タイトル",
            description = "",
            durationSeconds = 125L,
            thumbnailUrl = "https://example.com/1.jpg",
            viewCount = 100L,
            commentCount = 20L,
            mylistCount = 5L,
            likeCount = 10L,
            ownerName = "投稿者A",
            ownerId = 42L,
            registeredAt = "2026-01-01T00:00:00+09:00",
        )
        val recommend = VideoSummary(
            contentId = "sm2",
            title = "関連タイトル",
            viewCounter = 200,
            commentCounter = 30,
            likeCounter = 15,
            mylistCounter = 8,
            lengthSeconds = 60,
            thumbnailUrl = "https://example.com/2.jpg",
            startTime = "2026-01-02T00:00:00+09:00",
            ownerName = "投稿者B",
            ownerId = "84",
        )
        val stale = recommend.copy(contentId = "sm_old", title = "古い動画")
        val merged = collectKnownQueueSummaries(
            queueIds = listOf("sm1", "sm2", "sm3", ""),
            existingSummaries = mapOf("sm_old" to stale),
            videoDetail = detail,
            recommendVideos = listOf(recommend),
        )
        assertEquals(setOf("sm1", "sm2"), merged.keys)
        assertEquals("再生中タイトル", merged["sm1"]?.title)
        assertEquals("関連タイトル", merged["sm2"]?.title)
        assertEquals(listOf("sm3"), findMissingQueueVideoIds(listOf("sm1", "sm2", "sm3", "sm3", ""), merged))
    }
}
