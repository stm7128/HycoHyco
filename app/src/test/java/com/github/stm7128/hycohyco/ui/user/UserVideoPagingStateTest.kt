package com.github.stm7128.hycohyco.ui.user

import com.github.stm7128.hycohyco.domain.model.UserVideoPage
import com.github.stm7128.hycohyco.domain.model.VideoSortOrder
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class UserVideoPagingStateTest {

    @Test
    fun `T01_並び替え時は1ページ目から指定順で再取得し次ページも同順を引き継ぐ`() = runTest {
        val requests = mutableListOf<Pair<Int, VideoSortOrder>>()
        val paging = UserVideoPagingState(pageSize = 25, scope = this) { page, sort ->
            requests += page to sort
            when (sort) {
                VideoSortOrder.REGISTERED_AT_DESC -> UserVideoPage(
                    videos = (1..25).map { video("sm$it", views = it) },
                    totalCount = 26,
                    rawItemCount = 25,
                )
                VideoSortOrder.VIEW_COUNT_DESC -> if (page == 1) {
                    UserVideoPage(
                        videos = listOf(video("sm26", views = 9999)) + (25 downTo 2).map { video("sm$it", views = it) },
                        totalCount = 26,
                        rawItemCount = 25,
                    )
                } else {
                    UserVideoPage(videos = listOf(video("sm1", views = 1)), totalCount = 26, rawItemCount = 1)
                }
                else -> UserVideoPage()
            }.let { Result.success(it) }
        }

        paging.loadInitial()
        advanceUntilIdle()
        assertEquals(VideoSortOrder.REGISTERED_AT_DESC, paging.appliedSort)
        assertEquals("sm1", paging.videos.first().contentId)
        val initialScrollTrigger = paging.scrollToTopTrigger

        paging.selectSort(VideoSortOrder.VIEW_COUNT_DESC)
        advanceUntilIdle()
        assertEquals(VideoSortOrder.VIEW_COUNT_DESC, paging.appliedSort)
        assertEquals("sm26", paging.videos.first().contentId)
        assertEquals(1, paging.currentPage)
        assertTrue(paging.hasMore)
        assertEquals(initialScrollTrigger + 1, paging.scrollToTopTrigger)

        paging.loadMore()
        advanceUntilIdle()
        assertEquals(26, paging.videos.size)
        assertFalse(paging.hasMore)
        assertEquals(
            listOf(
                1 to VideoSortOrder.REGISTERED_AT_DESC,
                1 to VideoSortOrder.VIEW_COUNT_DESC,
                2 to VideoSortOrder.VIEW_COUNT_DESC,
            ),
            requests,
        )
    }

    @Test
    fun `T02_AからBからA切替と連打抑止で遅延Bの完了や失敗が最新状態を壊さない`() = runTest {
        val deferredB = CompletableDeferred<Result<UserVideoPage>>()
        val deferredA2 = CompletableDeferred<Result<UserVideoPage>>()
        val requests = mutableListOf<VideoSortOrder>()
        val paging = UserVideoPagingState(pageSize = 25, scope = this) { _, sort ->
            requests += sort
            when {
                requests.size == 1 -> Result.success(UserVideoPage(listOf(video("smA1")), totalCount = 1, rawItemCount = 1))
                sort == VideoSortOrder.VIEW_COUNT_DESC -> deferredB.await()
                else -> deferredA2.await()
            }
        }

        paging.loadInitial()
        advanceUntilIdle()

        paging.selectSort(VideoSortOrder.VIEW_COUNT_DESC)
        paging.selectSort(VideoSortOrder.VIEW_COUNT_DESC) // 保留中の同一条件連打は無視
        runCurrent()
        paging.selectSort(VideoSortOrder.REGISTERED_AT_DESC) // A -> B -> A
        runCurrent()

        assertEquals(
            listOf(
                VideoSortOrder.REGISTERED_AT_DESC,
                VideoSortOrder.VIEW_COUNT_DESC,
                VideoSortOrder.REGISTERED_AT_DESC,
            ),
            requests,
        )

        deferredB.complete(Result.failure(RuntimeException("古いB失敗")))
        advanceUntilIdle()
        assertTrue(paging.isLoadingInitial)
        assertNull(paging.sortErrorMessage)

        deferredA2.complete(Result.success(UserVideoPage(listOf(video("smA2")), totalCount = 1, rawItemCount = 1)))
        advanceUntilIdle()
        assertFalse(paging.isLoadingInitial)
        assertEquals(listOf("smA2"), paging.videos.map { it.contentId })
        assertNull(paging.pendingSort)
    }

    @Test
    fun `T03_境界件数と総数欠損および総数減少と欠損行のみページを正しく判定する`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = TestScope(dispatcher)

        // 0・24・25・26件、総数欠損(24/25)
        suspend fun checkSinglePage(count: Int, total: Int?, raw: Int = count): Boolean {
            val state = UserVideoPagingState(pageSize = 25, scope = scope) { _, _ ->
                Result.success(UserVideoPage((1..count).map { video("sm$it") }, totalCount = total, rawItemCount = raw))
            }
            state.loadInitial()
            scope.advanceUntilIdle()
            return state.hasMore
        }
        assertFalse(checkSinglePage(0, 0))
        assertFalse(checkSinglePage(24, 24))
        assertFalse(checkSinglePage(25, 25))
        assertTrue(checkSinglePage(25, 26))
        assertFalse(checkSinglePage(24, null))
        assertTrue(checkSinglePage(25, null))

        // 欠損行のみのページ(videos=empty, raw=25, total=30)でも次ページへ進める＋総数減少追従
        var reqCount = 0
        val missingPageState = UserVideoPagingState(pageSize = 25, scope = scope) { page, _ ->
            reqCount++
            when (page) {
                1 -> Result.success(UserVideoPage(videos = emptyList(), totalCount = 30, rawItemCount = 25))
                else -> Result.success(UserVideoPage(videos = listOf(video("smLast")), totalCount = 27, rawItemCount = 2))
            }
        }
        missingPageState.loadInitial()
        scope.advanceUntilIdle()
        assertTrue(missingPageState.videos.isEmpty())
        assertTrue(missingPageState.hasMore)
        assertEquals(25, missingPageState.consumedRawCount)
        assertEquals(30, missingPageState.totalCount)

        missingPageState.loadMore()
        missingPageState.loadMore() // 同一ページの同時送信は1本
        scope.advanceUntilIdle()
        assertEquals(2, reqCount)
        assertEquals(27, missingPageState.totalCount) // maxOf で 30 に固定しない
        assertEquals(27, missingPageState.consumedRawCount)
        assertFalse(missingPageState.hasMore)
        assertEquals(listOf("smLast"), missingPageState.videos.map { it.contentId })
    }

    @Test
    fun `T03_T06_重複ページ停止と並び替えおよび追加失敗時の完成一覧維持と手動再試行`() = runTest {
        var shouldFailSort = true
        var shouldFailMore = true
        var shouldFixDuplicate = false
        val requestedPages = mutableListOf<Pair<Int, VideoSortOrder>>()
        val paging = UserVideoPagingState(pageSize = 2, scope = this) { page, sort ->
            requestedPages += page to sort
            when {
                sort == VideoSortOrder.LIKE_COUNT_DESC && shouldFailSort ->
                    Result.failure(RuntimeException("並び替え失敗"))
                sort == VideoSortOrder.LIKE_COUNT_DESC ->
                    Result.success(UserVideoPage(listOf(video("smLiked1")), totalCount = 1, rawItemCount = 1))
                page == 1 && !shouldFixDuplicate ->
                    Result.success(UserVideoPage(listOf(video("sm1"), video("sm2")), totalCount = 4, rawItemCount = 2))
                page == 1 ->
                    Result.success(UserVideoPage(listOf(video("sm1"), video("sm2")), totalCount = 3, rawItemCount = 2))
                page == 2 && shouldFailMore ->
                    Result.failure(RuntimeException("追加失敗"))
                page == 2 && !shouldFixDuplicate ->
                    Result.success(UserVideoPage(listOf(video("sm1"), video("sm2")), totalCount = 4, rawItemCount = 2))
                page == 2 ->
                    Result.success(UserVideoPage(listOf(video("sm3")), totalCount = 3, rawItemCount = 1))
                else -> UserVideoPage().let { Result.success(it) }
            }
        }

        paging.loadInitial()
        advanceUntilIdle()

        // 並び替え失敗時は元の完成一覧・並び名を維持し、失敗した条件で再試行できる
        paging.selectSort(VideoSortOrder.LIKE_COUNT_DESC)
        advanceUntilIdle()
        assertEquals(VideoSortOrder.REGISTERED_AT_DESC, paging.appliedSort)
        assertEquals(listOf("sm1", "sm2"), paging.videos.map { it.contentId })
        assertNotNull(paging.sortErrorMessage)
        assertEquals(VideoSortOrder.LIKE_COUNT_DESC, paging.failedSortRetry)

        // 追加通信失敗時は確定したページ番号・消費数・hasMoreを維持し、手動で同じ2ページ目を1回だけ要求
        paging.loadMore(auto = true)
        advanceUntilIdle()
        assertEquals(1, paging.currentPage)
        assertEquals(2, paging.consumedRawCount)
        assertTrue(paging.hasMore)
        assertEquals(LoadMoreRetryKind.RETRY_PAGE, paging.loadMoreRetryKind)
        assertFalse(paging.canAutoLoadMore)

        shouldFailMore = false
        paging.retryLoadMore() // page 2 は重複のみのため確定せず異常停止（RELOAD_FROM_START）
        advanceUntilIdle()
        assertEquals(1, paging.currentPage)
        assertEquals(2, paging.consumedRawCount)
        assertTrue(paging.isAutoLoadStoppedByAnomaly)
        assertEquals(LoadMoreRetryKind.RELOAD_FROM_START, paging.loadMoreRetryKind)
        assertNotNull(paging.loadMoreErrorMessage)
        assertEquals(listOf(1, 1, 2, 2), requestedPages.map { it.first })

        // 異常停止後の再試行は「先頭から再取得」で同じ適用順の1ページ目を要求
        shouldFixDuplicate = true
        paging.retryLoadMore()
        advanceUntilIdle()
        assertEquals(listOf(1, 1, 2, 2, 1), requestedPages.map { it.first })
        assertEquals(VideoSortOrder.REGISTERED_AT_DESC, requestedPages.last().second)
        assertEquals(LoadMoreRetryKind.NONE, paging.loadMoreRetryKind)

        shouldFailSort = false
        paging.selectSort(VideoSortOrder.LIKE_COUNT_DESC)
        advanceUntilIdle()
        assertEquals(VideoSortOrder.LIKE_COUNT_DESC, paging.appliedSort)
        assertEquals(listOf("smLiked1"), paging.videos.map { it.contentId })
    }

    private fun video(id: String, views: Int = 10) = VideoSummary(
        contentId = id,
        title = id,
        viewCounter = views,
        commentCounter = 0,
        likeCounter = 0,
        mylistCounter = 0,
        lengthSeconds = 60,
        thumbnailUrl = "",
        startTime = "",
    )
}
