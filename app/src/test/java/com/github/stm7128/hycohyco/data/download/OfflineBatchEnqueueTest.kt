package com.github.stm7128.hycohyco.data.download

import com.github.stm7128.hycohyco.domain.model.DownloadEnqueueResult
import com.github.stm7128.hycohyco.domain.model.DownloadStatus
import com.github.stm7128.hycohyco.domain.model.DownloadedVideoItem
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import org.junit.Assert.assertEquals
import org.junit.Test

class OfflineBatchEnqueueTest {
    @Test
    fun `保存済みと進行中を除外し失敗は再試行できる`() {
        val downloads = listOf(
            download("sm1", DownloadStatus.COMPLETED),
            download("sm2", DownloadStatus.QUEUED),
            download("sm3", DownloadStatus.DOWNLOADING),
            download("sm4", DownloadStatus.FAILED)
        )
        val videos = (1..5).map { video("sm$it") }

        assertEquals(listOf("sm4", "sm5"), filterEnqueueableVideos(videos, downloads).map { it.contentId })
    }

    @Test
    fun `ショートと空 ID を除き重複は最初の項目だけを採用する`() {
        val first = video("sm1", title = "先頭")
        val videos = listOf(
            video("SS1"), video("sm2", contentType = "short"), video("sm2"),
            first, video("sm1", title = "重複"), video(" ")
        )

        assertEquals(listOf(first), filterEnqueueableVideos(videos, emptyList()))
    }

    @Test
    fun `キュー同期は既に待機中の項目や入力内の重複を追加しない`() {
        val fresh = OfflineDownloadTask("sm3", "新規", "res-3")
        val waiting = OfflineDownloadTask("sm2", "待機中", "res-2")
        val queue = ArrayDeque(listOf(waiting))
        val candidates = listOf(waiting, fresh, fresh)
        queue.appendUnqueued(candidates)
        queue.appendUnqueued(candidates)

        assertEquals(listOf(waiting, fresh), queue.toList())
    }

    @Test
    fun `一括保存集計は既登録をスキップに削除中と失敗を失敗件数に仕分ける`() {
        val accumulator = BatchEnqueueAccumulator(initialSkipped = 1)
        accumulator.record("sm1", DownloadEnqueueResult.Enqueued, "res-1")
        accumulator.record("sm2", DownloadEnqueueResult.AlreadyRegistered, "res-2")
        accumulator.record("sm3", DownloadEnqueueResult.DeletingInProgress, "res-3")
        accumulator.record("sm4", DownloadEnqueueResult.Failed("DB失敗"), "res-4")
        accumulator.record("sm5", DownloadEnqueueResult.ServiceStartFailed("FGS制限"), "res-5")

        assertEquals(listOf("sm1"), accumulator.reservedIds)
        assertEquals(2, accumulator.skippedCount)
        assertEquals(3, accumulator.failedCount)
    }

    @Test
    fun `削除済み行を含む本体変換結果から一括保存対象を抽出すると管理行が除外される`() = kotlinx.coroutines.runBlocking {
        val loaded = com.github.stm7128.hycohyco.data.repository.CollectionPageLoader.loadPaged(
            target = com.github.stm7128.hycohyco.domain.model.VideoCollectionTarget.WatchLater,
            requestedSortOrder = com.github.stm7128.hycohyco.domain.model.VideoSortOrder.ADDED_AT_DESC,
            appliedSortOrder = com.github.stm7128.hycohyco.domain.model.VideoSortOrder.ADDED_AT_DESC,
            availableSortOrders = com.github.stm7128.hycohyco.domain.model.VideoSortOrder.MYLIST_SORT_ORDERS,
            deduplicateByItemId = true,
            allowDeletedManagement = true,
        ) { _, _ ->
            Result.success(
                com.github.stm7128.hycohyco.data.api.CollectionRawPage(
                    items = listOf(
                        com.github.stm7128.hycohyco.data.api.CollectionRawItem(video("smDel"), cloudItemId = 1L, isDeleted = true),
                        com.github.stm7128.hycohyco.data.api.CollectionRawItem(video("sm1"), cloudItemId = 2L, isDeleted = false),
                    ),
                    rawItemCount = 2,
                    totalCount = 2,
                    hasNext = false,
                    hasInvisibleItems = false,
                    metadata = com.github.stm7128.hycohyco.domain.model.CollectionMetadata.WatchLater,
                )
            )
        }.getOrThrow()

        assertEquals(listOf("smDel", "sm1"), loaded.entries.map { it.video.contentId })
        assertEquals(listOf("sm1"), filterEnqueueableVideos(loaded.videos, emptyList()).map { it.contentId })
    }

    private fun download(id: String, status: DownloadStatus) =
        DownloadedVideoItem(videoId = id, title = id, durationMs = 0, status = status)

    private fun video(id: String, title: String = id, contentType: String = "long") = VideoSummary(
        contentId = id, title = title, viewCounter = 0, commentCounter = 0, likeCounter = 0,
        mylistCounter = 0, lengthSeconds = 10, thumbnailUrl = "", startTime = "", contentType = contentType
    )
}
