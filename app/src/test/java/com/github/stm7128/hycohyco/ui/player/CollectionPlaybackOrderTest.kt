package com.github.stm7128.hycohyco.ui.player

import com.github.stm7128.hycohyco.domain.model.CloudMylist
import com.github.stm7128.hycohyco.domain.model.CloudMylistAccessScope
import com.github.stm7128.hycohyco.domain.model.CollectionMetadata
import com.github.stm7128.hycohyco.domain.model.LoadedVideoCollection
import com.github.stm7128.hycohyco.domain.model.UserSeries
import com.github.stm7128.hycohyco.domain.model.VideoCollectionTarget
import com.github.stm7128.hycohyco.domain.model.VideoSortOrder
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryRepository
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import com.github.stm7128.hycohyco.ui.common.video.CollectionDetailState
import java.lang.reflect.Proxy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CollectionPlaybackOrderTest {

    @Test
    fun `T08_並び替え後のシリーズおよびマイリスト詳細から表示順どおりのキューを構築しショートや重複を除外する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val s1 = video("sm10", title = "A", cloudItemId = 1L)
        val s2 = video("ss20", title = "Short", contentType = "short", cloudItemId = 2L)
        val s3 = video("sm30", title = "B", cloudItemId = 3L)
        val s1Dup = video("sm10", title = "A2", cloudItemId = 4L)
        val s4 = video("sm40", title = "C", cloudItemId = 5L)

        val repo = object : CloudLibraryRepository by playbackUnusedProxy() {
            override suspend fun getVideoCollection(target: VideoCollectionTarget, sortOrder: VideoSortOrder?, expectedSession: SessionRequestGuard?): Result<LoadedVideoCollection> {
                val sorted = when (sortOrder) {
                    VideoSortOrder.VIEW_COUNT_DESC -> listOf(s4, s1Dup, s2, s3, s1)
                    else -> listOf(s1, s2, s3, s1Dup, s4)
                }
                return Result.success(
                    LoadedVideoCollection(
                        target = target,
                        metadata = when (target) {
                            is VideoCollectionTarget.Mylist -> CollectionMetadata.Mylist(CloudMylist(target.mylistId, "M", isPublic = true), false, true)
                            is VideoCollectionTarget.Series -> CollectionMetadata.Series(UserSeries(target.seriesId, "S"))
                            VideoCollectionTarget.WatchLater -> CollectionMetadata.WatchLater
                        },
                        videos = sorted,
                        requestedSortOrder = sortOrder ?: VideoSortOrder.ADDED_AT_DESC,
                        appliedSortOrder = sortOrder ?: VideoSortOrder.ADDED_AT_DESC,
                        availableSortOrders = VideoSortOrder.MYLIST_SORT_ORDERS,
                        totalCount = sorted.size,
                    )
                )
            }
        }

        val state = CollectionDetailState(repo, scope)
        state.open(VideoCollectionTarget.Mylist(55L, CloudMylistAccessScope.UNKNOWN_OWNER), VideoSortOrder.ADDED_AT_DESC)
        val defaultPlan = buildPlaybackQueuePlan(state.videos, s3)!!
        assertEquals(listOf("sm10", "sm30", "sm40"), defaultPlan.queueIds)
        assertEquals(1, defaultPlan.startIndex)
        assertNull(buildPlaybackQueuePlan(state.videos, s2))

        state.changeSort(VideoSortOrder.VIEW_COUNT_DESC)
        val sortedPlan = buildPlaybackQueuePlan(state.videos, s3)!!
        assertEquals(listOf("sm40", "sm10", "sm30"), sortedPlan.queueIds)
        assertEquals(2, sortedPlan.startIndex)
        assertEquals("A2", sortedPlan.initialSummaries["sm10"]?.title)
    }

    @Test
    fun `T08_投稿者ショート一覧とコレクション再生キュー構築の棲み分けを維持する`() {
        val mixed = listOf(video("sm1"), video("ss1", contentType = "short"), video("sm2"), video("ss2"))
        val shortsQueue = mixed.filter { it.isShort }.ifEmpty { listOf(mixed.first()) }
        assertEquals(listOf("ss1", "ss2"), shortsQueue.map { it.contentId })

        val collectionPlan = buildPlaybackQueuePlan(mixed, mixed[2])!!
        assertEquals(listOf("sm1", "sm2"), collectionPlan.queueIds)
        assertEquals(1, collectionPlan.startIndex)
    }

    @Test
    fun `削除済み行を含む自分用コレクションの本体変換結果から管理行を除いてキューと開始位置を組む`() = runTest {
        val loaded = com.github.stm7128.hycohyco.data.repository.CollectionPageLoader.loadPaged(
            target = VideoCollectionTarget.WatchLater,
            requestedSortOrder = VideoSortOrder.ADDED_AT_DESC,
            appliedSortOrder = VideoSortOrder.ADDED_AT_DESC,
            availableSortOrders = VideoSortOrder.MYLIST_SORT_ORDERS,
            deduplicateByItemId = true,
            allowDeletedManagement = true,
        ) { _, _ ->
            Result.success(
                com.github.stm7128.hycohyco.data.api.CollectionRawPage(
                    items = listOf(
                        com.github.stm7128.hycohyco.data.api.CollectionRawItem(video("smDel"), cloudItemId = 1L, isDeleted = true),
                        com.github.stm7128.hycohyco.data.api.CollectionRawItem(video("sm1"), cloudItemId = 2L, isDeleted = false),
                        com.github.stm7128.hycohyco.data.api.CollectionRawItem(video("sm2"), cloudItemId = 3L, isDeleted = false),
                    ),
                    rawItemCount = 3,
                    totalCount = 3,
                    hasNext = false,
                    hasInvisibleItems = false,
                    metadata = CollectionMetadata.WatchLater,
                )
            )
        }.getOrThrow()

        assertEquals(listOf("smDel", "sm1", "sm2"), loaded.entries.map { it.video.contentId })
        val plan = buildPlaybackQueuePlan(loaded.videos, loaded.videos[1])!!
        assertEquals(listOf("sm1", "sm2"), plan.queueIds)
        assertEquals(1, plan.startIndex)
    }

    @Test
    fun `API順と投稿日時順が異なる101件以上の実データで並び順とキューと開始位置が一致する`() = runTest {
        val loaded = com.github.stm7128.hycohyco.data.repository.CollectionPageLoader.loadPaged(
            target = VideoCollectionTarget.Mylist(77L, CloudMylistAccessScope.PUBLIC),
            requestedSortOrder = VideoSortOrder.ADDED_AT_DESC,
            appliedSortOrder = VideoSortOrder.ADDED_AT_DESC,
            availableSortOrders = emptyList(),
            deduplicateByItemId = true,
        ) { page, pageSize ->
            val start = (page - 1) * pageSize + 1
            val end = minOf(start + pageSize - 1, 105)
            val items = (start..end).map { idx ->
                // API返却順(idx昇順)と投稿日時(startTime降順)を逆にする
                val day = ((106 - idx) % 28) + 1
                val v = VideoSummary(
                    contentId = "sm$idx",
                    title = "V$idx",
                    viewCounter = idx,
                    commentCounter = 0,
                    likeCounter = 0,
                    mylistCounter = 0,
                    lengthSeconds = 60,
                    thumbnailUrl = "",
                    startTime = "2026-01-${day.toString().padStart(2, '0')}T00:00:00Z",
                    cloudItemId = idx.toLong(),
                )
                com.github.stm7128.hycohyco.data.api.CollectionRawItem(v, cloudItemId = idx.toLong())
            }
            Result.success(
                com.github.stm7128.hycohyco.data.api.CollectionRawPage(
                    items = items,
                    rawItemCount = items.size,
                    totalCount = 105,
                    hasNext = end < 105,
                    hasInvisibleItems = false,
                    metadata = CollectionMetadata.Mylist(CloudMylist(77L, "M", isPublic = true), isOwned = false, isPublicKnown = true),
                )
            )
        }.getOrThrow()

        val selected = loaded.videos[102]
        val plan = buildPlaybackQueuePlan(loaded.videos, selected)!!
        assertEquals(loaded.videos.map { it.contentId }, plan.queueIds)
        assertEquals(102, plan.startIndex)
        assertEquals("sm103", plan.startVideoId)
    }

    private fun video(id: String, title: String = id, contentType: String = "official", cloudItemId: Long? = null) =
        VideoSummary(id, title, 0, 0, 0, 0, 60, "", "", contentType = contentType, cloudItemId = cloudItemId)
}

private inline fun <reified T> playbackUnusedProxy(): T = T::class.java.let { t ->
    t.cast(Proxy.newProxyInstance(t.classLoader, arrayOf(t)) { _, m, _ -> error("想定外: ${m.name}") })!!
}
