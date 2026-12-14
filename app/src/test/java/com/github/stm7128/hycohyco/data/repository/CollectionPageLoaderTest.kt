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
    fun `T07_登録ID優先と正常除外および重複不足エラーと総数不明や非表示ありを区別する`() = runBlocking {
        val target = VideoCollectionTarget.Mylist(10L, CloudMylistAccessScope.OWNED)
        val meta = CollectionMetadata.Mylist(CloudMylist(10L, "M"), isOwned = true, isPublicKnown = true)

        // 1. 正常な除外・別登録・ID欠損統合（総数8に一致）
        val valid = CollectionPageLoader.loadPaged(
            target = target,
            requestedSortOrder = VideoSortOrder.ADDED_AT_DESC,
            appliedSortOrder = VideoSortOrder.ADDED_AT_DESC,
            availableSortOrders = VideoSortOrder.MYLIST_SORT_ORDERS,
            deduplicateByItemId = true,
            allowDeletedManagement = true,
            pageSize = 5,
        ) { page, _ ->
            val items = when (page) {
                1 -> listOf(
                    CollectionRawItem(video("smSame"), cloudItemId = 101L),
                    CollectionRawItem(video("smSame"), cloudItemId = 102L),
                    CollectionRawItem(video("smMix"), cloudItemId = null),
                    CollectionRawItem(video("smMissingOnly"), cloudItemId = null),
                    CollectionRawItem(null, cloudItemId = 103L),
                )
                else -> listOf(
                    CollectionRawItem(video("smMix"), cloudItemId = 201L),
                    CollectionRawItem(video("smMissingOnly"), cloudItemId = null),
                    CollectionRawItem(video(""), cloudItemId = 202L),
                )
            }
            val pageTotal = if (page == 1) 6 else null // 後続の欠損で既知総数を失わない
            Result.success(CollectionRawPage(items, items.size, pageTotal, page == 1, false, meta))
        }.getOrThrow()

        assertEquals(2, valid.excludedCount)
        assertEquals(6, valid.totalCount)
        assertEquals(
            listOf("smSame" to 101L, "smSame" to 102L, "smMissingOnly" to null, "smMix" to 201L),
            valid.videos.map { it.contentId to it.cloudItemId },
        )
        assertFalse(valid.videos.any { it.contentId.isBlank() })

        // 2. 重複不足 (総数4で [A,B] と [B,C]) は失敗
        val shortfall = CollectionPageLoader.loadPaged(
            target = target,
            requestedSortOrder = VideoSortOrder.ADDED_AT_DESC,
            appliedSortOrder = VideoSortOrder.ADDED_AT_DESC,
            availableSortOrders = VideoSortOrder.MYLIST_SORT_ORDERS,
            deduplicateByItemId = true,
            pageSize = 2,
        ) { page, _ ->
            val items = if (page == 1) {
                listOf(CollectionRawItem(video("smA"), 1L), CollectionRawItem(video("smB"), 2L))
            } else {
                listOf(CollectionRawItem(video("smB"), 2L), CollectionRawItem(video("smC"), 3L))
            }
            Result.success(CollectionRawPage(items, 2, 4, page == 1, false, meta))
        }
        assertTrue(shortfall.exceptionOrNull() is CollectionPagingException)

        // 3. 総数不明・非表示ありは重複があっても確定できる
        val unknownTotal = CollectionPageLoader.loadPaged(
            target, VideoSortOrder.ADDED_AT_DESC, VideoSortOrder.ADDED_AT_DESC, VideoSortOrder.MYLIST_SORT_ORDERS, true, pageSize = 2,
        ) { page, _ ->
            val items = if (page == 1) listOf(CollectionRawItem(video("smA"), 1L)) else listOf(CollectionRawItem(video("smA"), 1L), CollectionRawItem(video("smB"), 2L))
            Result.success(CollectionRawPage(items, items.size, null, page == 1, false, meta))
        }.getOrThrow()
        assertEquals(listOf("smA", "smB"), unknownTotal.videos.map { it.contentId })

        val invisible = CollectionPageLoader.loadPaged(
            target, VideoSortOrder.ADDED_AT_DESC, VideoSortOrder.ADDED_AT_DESC, VideoSortOrder.MYLIST_SORT_ORDERS, true, pageSize = 2,
        ) { _, _ ->
            Result.success(CollectionRawPage(listOf(CollectionRawItem(video("smA"), 1L)), 1, 3, false, true, meta))
        }.getOrThrow()
        assertEquals(listOf("smA"), invisible.videos.map { it.contentId })
    }

    @Test
    fun `削除済み行は自分用で管理だけに残し公開とID不明では除外し二重加算しない`() = runBlocking {
        val meta = CollectionMetadata.Mylist(CloudMylist(10L, "M"), isOwned = true, isPublicKnown = true)
        val raw = listOf(
            CollectionRawItem(video("smOk"), cloudItemId = 1L, isDeleted = false),
            CollectionRawItem(video("smDelOwned"), cloudItemId = 2L, isDeleted = true),
            CollectionRawItem(video("smDelNoId"), cloudItemId = null, isDeleted = true),
        )
        suspend fun runWith(scope: CloudMylistAccessScope, allow: Boolean) = CollectionPageLoader.loadPaged(
            target = VideoCollectionTarget.Mylist(10L, scope),
            requestedSortOrder = VideoSortOrder.ADDED_AT_DESC,
            appliedSortOrder = VideoSortOrder.ADDED_AT_DESC,
            availableSortOrders = VideoSortOrder.MYLIST_SORT_ORDERS,
            deduplicateByItemId = true,
            allowDeletedManagement = allow,
        ) { _, _ -> Result.success(CollectionRawPage(raw, 3, 3, false, false, meta)) }.getOrThrow()

        val owned = runWith(CloudMylistAccessScope.OWNED, true)
        assertEquals(listOf("smOk"), owned.videos.map { it.contentId })
        assertEquals(listOf("smOk", "smDelOwned"), owned.entries.map { it.video.contentId })
        assertEquals(1, owned.excludedCount)

        val pub = runWith(CloudMylistAccessScope.PUBLIC, false)
        assertEquals(listOf("smOk"), pub.videos.map { it.contentId })
        assertEquals(listOf("smOk"), pub.entries.map { it.video.contentId })
        assertEquals(2, pub.excludedCount)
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
