package com.github.stm7128.hycohyco.ui.user

import com.github.stm7128.hycohyco.domain.model.UserVideoPage
import com.github.stm7128.hycohyco.domain.model.VideoSortOrder
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
class UserVideoPagingF3Test {

    @Test
    fun `通信失敗から再失敗と成功まで送信ページ列が1_2_2_2となり連打は1回に抑止される`() = runTest {
        val gate = CompletableDeferred<Result<UserVideoPage>>()
        val pages = mutableListOf<Int>()
        var step = 0
        val paging = UserVideoPagingState(pageSize = 2, scope = this) { page, _ ->
            pages += page
            when {
                page == 1 -> Result.success(UserVideoPage(listOf(video("sm1"), video("sm2")), totalCount = 4, rawItemCount = 2))
                step == 0 -> { step++; Result.failure(RuntimeException("失敗1")) }
                step == 1 -> { step++; gate.await() }
                else -> Result.success(UserVideoPage(listOf(video("sm3"), video("sm4")), totalCount = 4, rawItemCount = 2))
            }
        }
        paging.loadInitial()
        advanceUntilIdle()
        paging.loadMore(auto = true)
        advanceUntilIdle()
        assertEquals(listOf(1, 2), pages)
        assertFalse(paging.canAutoLoadMore)

        // 再試行連打しても同一ページ2は1本だけ
        paging.retryLoadMore()
        paging.retryLoadMore()
        runCurrent()
        assertEquals(listOf(1, 2, 2), pages)
        assertFalse(paging.canAutoLoadMore)

        gate.complete(Result.failure(RuntimeException("再失敗")))
        advanceUntilIdle()
        assertFalse(paging.canAutoLoadMore)
        assertEquals(LoadMoreRetryKind.RETRY_PAGE, paging.loadMoreRetryKind)

        paging.retryLoadMore()
        advanceUntilIdle()
        assertEquals(listOf(1, 2, 2, 2), pages)
        assertEquals(listOf("sm1", "sm2", "sm3", "sm4"), paging.videos.map { it.contentId })
        assertFalse(paging.hasMore)
    }

    @Test
    fun `総数未達の生受信0件異常では先頭から再取得で1_2_1となり別順変更も機能する`() = runTest {
        val requests = mutableListOf<Pair<Int, VideoSortOrder>>()
        var fixZeroRaw = false
        val paging = UserVideoPagingState(pageSize = 2, scope = this) { page, sort ->
            requests += page to sort
            when {
                sort == VideoSortOrder.VIEW_COUNT_DESC -> Result.success(UserVideoPage(listOf(video("smV1")), totalCount = 1, rawItemCount = 1))
                page == 1 && !fixZeroRaw -> Result.success(UserVideoPage(listOf(video("sm1"), video("sm2")), totalCount = 4, rawItemCount = 2))
                page == 1 -> Result.success(UserVideoPage(listOf(video("sm1"), video("sm2")), totalCount = 2, rawItemCount = 2))
                else -> Result.success(UserVideoPage(emptyList(), totalCount = 4, rawItemCount = 0))
            }
        }
        paging.loadInitial()
        advanceUntilIdle()
        paging.loadMore(auto = true)
        advanceUntilIdle()
        assertEquals(1, paging.currentPage)
        assertEquals(2, paging.consumedRawCount)
        assertEquals(LoadMoreRetryKind.RELOAD_FROM_START, paging.loadMoreRetryKind)
        assertFalse(paging.canAutoLoadMore)

        fixZeroRaw = true
        paging.retryLoadMore()
        advanceUntilIdle()
        assertEquals(listOf(1 to VideoSortOrder.REGISTERED_AT_DESC, 2 to VideoSortOrder.REGISTERED_AT_DESC, 1 to VideoSortOrder.REGISTERED_AT_DESC), requests)
        assertFalse(paging.hasMore)

        paging.selectSort(VideoSortOrder.VIEW_COUNT_DESC)
        advanceUntilIdle()
        assertEquals(VideoSortOrder.VIEW_COUNT_DESC, paging.appliedSort)
        assertEquals(listOf("smV1"), paging.videos.map { it.contentId })
    }

    @Test
    fun `1ページ目異常は正常空一覧と区別され確定済みなら一覧と順と位置を維持して再試行できる`() = runTest {
        var anomaly = true
        val paging = UserVideoPagingState(pageSize = 2, scope = this) { _, sort ->
            if (sort == VideoSortOrder.LIKE_COUNT_DESC && anomaly) {
                Result.success(UserVideoPage(emptyList(), totalCount = 5, rawItemCount = 0))
            } else if (sort == VideoSortOrder.LIKE_COUNT_DESC) {
                Result.success(UserVideoPage(listOf(video("smL1")), totalCount = 1, rawItemCount = 1))
            } else {
                Result.success(UserVideoPage(listOf(video("sm1")), totalCount = 1, rawItemCount = 1))
            }
        }
        // 初回異常
        paging.loadInitial(VideoSortOrder.LIKE_COUNT_DESC)
        advanceUntilIdle()
        assertNotNull(paging.initialErrorMessage)
        assertEquals(VideoSortOrder.LIKE_COUNT_DESC, paging.failedSortRetry)

        // 確定後の並び変更先1ページ目異常は一覧・順・scrollToTopTriggerを維持
        paging.loadInitial(VideoSortOrder.REGISTERED_AT_DESC)
        advanceUntilIdle()
        val triggerBefore = paging.scrollToTopTrigger
        paging.selectSort(VideoSortOrder.LIKE_COUNT_DESC)
        advanceUntilIdle()
        assertEquals(listOf("sm1"), paging.videos.map { it.contentId })
        assertEquals(VideoSortOrder.REGISTERED_AT_DESC, paging.appliedSort)
        assertEquals(triggerBefore, paging.scrollToTopTrigger)
        assertNotNull(paging.sortErrorMessage)
        assertEquals(VideoSortOrder.LIKE_COUNT_DESC, paging.failedSortRetry)

        anomaly = false
        paging.retrySortChange()
        advanceUntilIdle()
        assertNull(paging.sortErrorMessage)
        assertEquals(VideoSortOrder.LIKE_COUNT_DESC, paging.appliedSort)
        assertEquals(triggerBefore + 1, paging.scrollToTopTrigger)
    }

    @Test
    fun `欠損除外で表示0件でも生受信数を消費し2ページ目失敗時は再試行可能で回復できる`() = runTest {
        var failPage2 = true
        val paging = UserVideoPagingState(pageSize = 2, scope = this) { page, _ ->
            when {
                page == 1 -> Result.success(UserVideoPage(emptyList(), totalCount = 3, rawItemCount = 2))
                failPage2 -> Result.failure(RuntimeException("2ページ目失敗"))
                else -> Result.success(UserVideoPage(listOf(video("sm3")), totalCount = 3, rawItemCount = 1))
            }
        }
        paging.loadInitial()
        advanceUntilIdle()
        assertTrue(paging.videos.isEmpty())
        assertTrue(paging.hasMore)
        assertEquals(2, paging.consumedRawCount)

        paging.loadMore(auto = true)
        advanceUntilIdle()
        assertNotNull(paging.loadMoreErrorMessage)
        assertEquals(LoadMoreRetryKind.RETRY_PAGE, paging.loadMoreRetryKind)

        failPage2 = false
        paging.retryLoadMore()
        advanceUntilIdle()
        assertEquals(listOf("sm3"), paging.videos.map { it.contentId })
        assertFalse(paging.hasMore)
    }

    @Test
    fun `全件重複と総数未達空ページ異常後の復旧1ページ目再失敗でも自動取得せず手動復旧成功後に再開できる`() = runTest {
        suspend fun verifyRecoveryFailure(anomalyPage: UserVideoPage) {
            val pages = mutableListOf<Int>()
            var stage = 0
            val paging = UserVideoPagingState(pageSize = 2, scope = this) { page, _ ->
                pages += page
                when {
                    page == 1 && stage == 0 -> Result.success(UserVideoPage(listOf(video("sm1"), video("sm2")), totalCount = 4, rawItemCount = 2))
                    page == 2 && stage == 0 -> { stage = 1; Result.success(anomalyPage) }
                    page == 1 && stage == 1 -> { stage = 2; Result.failure(RuntimeException("復旧1失敗")) }
                    page == 1 && stage == 2 -> Result.success(UserVideoPage(listOf(video("sm1"), video("sm2")), totalCount = 4, rawItemCount = 2))
                    else -> Result.success(UserVideoPage(listOf(video("sm3")), totalCount = 3, rawItemCount = 1))
                }
            }
            paging.loadInitial()
            advanceUntilIdle()
            paging.loadMore(auto = true)
            advanceUntilIdle()
            assertEquals(LoadMoreRetryKind.RELOAD_FROM_START, paging.loadMoreRetryKind)
            assertFalse(paging.canAutoLoadMore)

            // 復旧1ページ目が失敗しても canAutoLoadMore は false のままで自動取得しない
            paging.retryLoadMore()
            advanceUntilIdle()
            assertFalse(paging.canAutoLoadMore)
            assertTrue(paging.isAutoLoadStoppedByAnomaly)
            assertEquals(LoadMoreRetryKind.RELOAD_FROM_START, paging.loadMoreRetryKind)
            assertEquals(listOf("sm1", "sm2"), paging.videos.map { it.contentId })
            assertEquals(VideoSortOrder.REGISTERED_AT_DESC, paging.appliedSort)
            paging.loadMore(auto = true)
            advanceUntilIdle()
            assertEquals(listOf(1, 2, 1), pages)

            // 手動復旧1成功後は通常ページングを再開できる
            paging.retryLoadMore()
            advanceUntilIdle()
            assertEquals(listOf(1, 2, 1, 1), pages)
            assertTrue(paging.canAutoLoadMore)
            assertFalse(paging.isAutoLoadStoppedByAnomaly)
            paging.loadMore(auto = true)
            advanceUntilIdle()
            assertEquals(listOf(1, 2, 1, 1, 2), pages)
            assertEquals(listOf("sm1", "sm2", "sm3"), paging.videos.map { it.contentId })
        }

        verifyRecoveryFailure(UserVideoPage(listOf(video("sm1"), video("sm2")), totalCount = 4, rawItemCount = 2))
        verifyRecoveryFailure(UserVideoPage(emptyList(), totalCount = 4, rawItemCount = 0))
    }

    @Test
    fun `並び替え失敗時はcanAutoLoadMoreがfalseとなり旧一覧への自動追加を抑止する`() = runTest {
        val paging = UserVideoPagingState(pageSize = 2, scope = this) { _, sort ->
            if (sort == VideoSortOrder.VIEW_COUNT_DESC) Result.failure(RuntimeException("並び替え失敗"))
            else Result.success(UserVideoPage(listOf(video("sm1"), video("sm2")), totalCount = 4, rawItemCount = 2))
        }
        paging.loadInitial()
        advanceUntilIdle()
        assertTrue(paging.canAutoLoadMore)

        paging.selectSort(VideoSortOrder.VIEW_COUNT_DESC)
        advanceUntilIdle()
        assertFalse(paging.canAutoLoadMore)
        assertNotNull(paging.sortErrorMessage)
        assertEquals(VideoSortOrder.VIEW_COUNT_DESC, paging.failedSortRetry)
        assertEquals(listOf("sm1", "sm2"), paging.videos.map { it.contentId })
        assertEquals(VideoSortOrder.REGISTERED_AT_DESC, paging.appliedSort)
    }

    private fun video(id: String) = VideoSummary(id, id, 1, 0, 0, 0, 60, "", "")
}
