package com.github.stm7128.hycohyco.data.repository

import com.github.stm7128.hycohyco.data.api.CollectionRawItem
import com.github.stm7128.hycohyco.data.api.CollectionRawPage
import com.github.stm7128.hycohyco.domain.model.CloudMylist
import com.github.stm7128.hycohyco.domain.model.CloudMylistAccessScope
import com.github.stm7128.hycohyco.domain.model.CollectionMetadata
import com.github.stm7128.hycohyco.domain.model.UserSeries
import com.github.stm7128.hycohyco.domain.model.VideoCollectionTarget
import com.github.stm7128.hycohyco.domain.model.VideoSortOrder
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CollectionPageLoaderTest {

    @Test
    fun `T05_10ページを超える1001件を全件取得でき0と99と100と101件の境界で過不足なく停止する`() = runBlocking {
        for (total in listOf(0, 99, 100, 101, 200, 337, 1001)) {
            val pagesRequested = mutableListOf<Int>()
            val result = CollectionPageLoader.loadPaged(
                target = VideoCollectionTarget.WatchLater,
                requestedSortOrder = VideoSortOrder.ADDED_AT_DESC,
                appliedSortOrder = VideoSortOrder.ADDED_AT_DESC,
                availableSortOrders = VideoSortOrder.MYLIST_SORT_ORDERS,
                deduplicateByItemId = true,
                pageSize = 100,
            ) { page, pageSize ->
                pagesRequested += page
                val start = (page - 1) * pageSize
                val end = minOf(start + pageSize, total)
                val items = (start until end).map { idx ->
                    CollectionRawItem(video("sm$idx"), cloudItemId = (idx + 1).toLong())
                }
                Result.success(
                    CollectionRawPage(
                        items = items,
                        rawItemCount = items.size,
                        totalCount = total,
                        hasNext = end < total,
                        hasInvisibleItems = false,
                        metadata = CollectionMetadata.WatchLater,
                    )
                )
            }.getOrThrow()

            assertEquals(total, result.videos.size)
            val expectedPages = if (total == 0) 1 else (total + 99) / 100
            assertEquals((1..expectedPages).toList(), pagesRequested)
        }
    }

    @Test
    fun `T05_シリーズの一括成功時は追加通信せず件数不足時は最初からページ取得し直す`() = runBlocking {
        var pagedCalls = 0
        val unpagedOk = CollectionPageLoader.loadSeries(
            target = VideoCollectionTarget.Series(321570L),
            requestedSortOrder = VideoSortOrder.REGISTERED_AT_ASC,
            appliedSortOrder = VideoSortOrder.REGISTERED_AT_ASC,
            availableSortOrders = VideoSortOrder.SERIES_SORT_ORDERS,
            fetchUnpaged = {
                val items = (1..107).map { CollectionRawItem(video("sm$it"), null) }
                Result.success(
                    CollectionRawPage(items, 107, 107, null, false, CollectionMetadata.Series(UserSeries(321570L, "S")))
                )
            },
            fetchPaged = { _, _ ->
                pagedCalls++
                error("一括取得成功時は呼ばれない")
            },
        ).getOrThrow()
        assertEquals(0, pagedCalls)
        assertEquals(107, unpagedOk.videos.size)

        val calledPages = mutableListOf<Int>()
        val fallbackPaged = CollectionPageLoader.loadSeries(
            target = VideoCollectionTarget.Series(999L),
            requestedSortOrder = VideoSortOrder.REGISTERED_AT_ASC,
            appliedSortOrder = VideoSortOrder.REGISTERED_AT_ASC,
            availableSortOrders = VideoSortOrder.SERIES_SORT_ORDERS,
            pageSize = 100,
            fetchUnpaged = {
                val partial = (1..100).map { CollectionRawItem(video("smOld$it"), null) }
                Result.success(
                    CollectionRawPage(partial, 100, 107, null, false, CollectionMetadata.Series(UserSeries(999L, "S2")))
                )
            },
            fetchPaged = { page, _ ->
                calledPages += page
                val range = if (page == 1) 1..100 else 101..107
                val items = range.map { CollectionRawItem(video("smNew$it"), null) }
                Result.success(
                    CollectionRawPage(items, items.size, 107, null, false, CollectionMetadata.Series(UserSeries(999L, "S2")))
                )
            },
        ).getOrThrow()
        assertEquals(listOf(1, 2), calledPages)
        assertEquals(107, fallbackPaged.videos.size)
        assertEquals("smNew1", fallbackPaged.videos.first().contentId)
    }

    @Test
    fun `T05_T06_異常ページと安全上限と途中失敗およびキャンセルを検出する`() = runBlocking {
        // 1. 総数矛盾 (hasNext=false なのに総数未達)
        val mismatch = loadSingleFailure { page ->
            CollectionRawPage(listOf(CollectionRawItem(video("sm1"), 1L)), 1, 5, false, false, CollectionMetadata.WatchLater)
        }
        assertTrue(mismatch.exceptionOrNull() is CollectionPagingException)

        // 2. hasNext=true で空ページ
        val emptyHasNext = loadSingleFailure {
            CollectionRawPage(emptyList(), 0, null, true, false, CollectionMetadata.WatchLater)
        }
        assertTrue(emptyHasNext.exceptionOrNull() is CollectionPagingException)

        // 3. 同一ページ反復
        val repeated = CollectionPageLoader.loadPaged(
            target = VideoCollectionTarget.WatchLater,
            requestedSortOrder = VideoSortOrder.ADDED_AT_DESC,
            appliedSortOrder = VideoSortOrder.ADDED_AT_DESC,
            availableSortOrders = VideoSortOrder.MYLIST_SORT_ORDERS,
            deduplicateByItemId = true,
            pageSize = 1,
        ) { _, _ ->
            Result.success(
                CollectionRawPage(listOf(CollectionRawItem(video("sm1"), 10L)), 1, 3, true, false, CollectionMetadata.WatchLater)
            )
        }
        assertTrue(repeated.exceptionOrNull() is CollectionPagingException)

        // 4. 安全上限超過（総数未知でも停止）
        val capped = CollectionPageLoader.loadPaged(
            target = VideoCollectionTarget.WatchLater,
            requestedSortOrder = VideoSortOrder.ADDED_AT_DESC,
            appliedSortOrder = VideoSortOrder.ADDED_AT_DESC,
            availableSortOrders = VideoSortOrder.MYLIST_SORT_ORDERS,
            deduplicateByItemId = true,
            pageSize = 1,
            maxPages = 2,
        ) { page, _ ->
            Result.success(
                CollectionRawPage(listOf(CollectionRawItem(video("sm$page"), page.toLong())), 1, null, null, false, CollectionMetadata.WatchLater)
            )
        }
        assertTrue(capped.exceptionOrNull() is CollectionPagingException)

        // 5. キャンセル例外は必ず再送出する
        val cancelled = runCatching {
            CollectionPageLoader.loadPaged(
                target = VideoCollectionTarget.WatchLater,
                requestedSortOrder = VideoSortOrder.ADDED_AT_DESC,
                appliedSortOrder = VideoSortOrder.ADDED_AT_DESC,
                availableSortOrders = VideoSortOrder.MYLIST_SORT_ORDERS,
                deduplicateByItemId = true,
            ) { _, _ -> throw CancellationException("cancelled") }
        }
        assertTrue(cancelled.exceptionOrNull() is CancellationException)
    }

    @Test
    fun `T07_登録ID優先と欠損行除外およびページ跨ぎ重複不足を正確に集計する`() = runBlocking {
        val target = VideoCollectionTarget.Mylist(10L, CloudMylistAccessScope.OWNED)
        val meta = CollectionMetadata.Mylist(CloudMylist(10L, "M"), isOwned = true, isPublicKnown = true)
        val result = CollectionPageLoader.loadPaged(
            target = target,
            requestedSortOrder = VideoSortOrder.ADDED_AT_DESC,
            appliedSortOrder = VideoSortOrder.ADDED_AT_DESC,
            availableSortOrders = VideoSortOrder.MYLIST_SORT_ORDERS,
            deduplicateByItemId = true,
            pageSize = 5,
        ) { page, _ ->
            val items = when (page) {
                1 -> listOf(
                    CollectionRawItem(video("smSame"), cloudItemId = 101L),
                    CollectionRawItem(video("smSame"), cloudItemId = 102L), // 別IDの同一動画は両方残す
                    CollectionRawItem(video("smMix"), cloudItemId = null), // 後続ページの正IDで置換される
                    CollectionRawItem(video("smMissingOnly"), cloudItemId = null),
                    CollectionRawItem(null, cloudItemId = 103L), // 動画欠損 -> 除外件数へ
                )
                else -> listOf(
                    CollectionRawItem(video("smMix"), cloudItemId = 201L), // ID欠損より優先
                    CollectionRawItem(video("smMissingOnly"), cloudItemId = null), // ID欠損同士は重複抑止
                    CollectionRawItem(video(""), cloudItemId = 202L), // 空ID -> 除外件数へ
                    CollectionRawItem(video("smSame"), cloudItemId = 101L), // ページ跨ぎ重複 -> 件数不足フラグ
                )
            }
            Result.success(CollectionRawPage(items, items.size, 9, page == 1, false, meta))
        }.getOrThrow()

        assertEquals(2, result.excludedCount)
        assertEquals(
            listOf("smSame" to 101L, "smSame" to 102L, "smMissingOnly" to null, "smMix" to 201L),
            result.videos.map { it.contentId to it.cloudItemId },
        )
        assertTrue(result.hasDuplicateShortfall)
        assertFalse(result.videos.any { it.contentId.isBlank() })
    }

    private suspend fun loadSingleFailure(build: (Int) -> CollectionRawPage) =
        CollectionPageLoader.loadPaged(
            target = VideoCollectionTarget.WatchLater,
            requestedSortOrder = VideoSortOrder.ADDED_AT_DESC,
            appliedSortOrder = VideoSortOrder.ADDED_AT_DESC,
            availableSortOrders = VideoSortOrder.MYLIST_SORT_ORDERS,
            deduplicateByItemId = true,
        ) { page, _ -> Result.success(build(page)) }

    private fun video(id: String) = VideoSummary(
        contentId = id,
        title = id,
        viewCounter = 1,
        commentCounter = 0,
        likeCounter = 0,
        mylistCounter = 0,
        lengthSeconds = 60,
        thumbnailUrl = "",
        startTime = "",
    )
}
