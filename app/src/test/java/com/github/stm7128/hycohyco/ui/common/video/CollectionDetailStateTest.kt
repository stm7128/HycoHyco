package com.github.stm7128.hycohyco.ui.common.video

import com.github.stm7128.hycohyco.domain.model.CloudMylist
import com.github.stm7128.hycohyco.domain.model.CloudMylistAccessScope
import com.github.stm7128.hycohyco.domain.model.CollectionMetadata
import com.github.stm7128.hycohyco.domain.model.LoadedVideoCollection
import com.github.stm7128.hycohyco.domain.model.UserSeries
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.VideoCollectionTarget
import com.github.stm7128.hycohyco.domain.model.VideoSortOrder
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import com.github.stm7128.hycohyco.ui.user.UserDetailState
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CollectionDetailStateTest {

    @Test
    fun `T03_シリーズ初期表示は登録古い順でコメント日時順を除外する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val repo = RecordingCollectionRepo { target, sort ->
            Result.success(seriesCollection((target as VideoCollectionTarget.Series).seriesId, sort ?: VideoSortOrder.REGISTERED_AT_ASC, listOf("sm1", "sm2"), excludedCount = 1))
        }
        val state = CollectionDetailState(repo, scope)

        state.open(
            newTarget = VideoCollectionTarget.Series(321570L),
            initialSort = VideoSortOrder.REGISTERED_AT_ASC,
            defaultSortOptions = VideoSortOrder.SERIES_SORT_ORDERS,
        )

        assertEquals(VideoSortOrder.REGISTERED_AT_ASC, state.selectedSort)
        assertFalse(VideoSortOrder.COMMENT_TIME_DESC in state.availableSortOrders)
        assertFalse(VideoSortOrder.COMMENT_TIME_ASC in state.availableSortOrders)
        assertEquals(1, state.excludedCount)
        assertEquals(listOf("sm1", "sm2"), state.videos.map { it.contentId })
    }

    @Test
    fun `T02_並び替え高速切替で最終要求だけ反映し失敗時は直前確定一覧と並び順を保持する`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val d1 = CompletableDeferred<Result<LoadedVideoCollection>>()
        val d2 = CompletableDeferred<Result<LoadedVideoCollection>>()
        val d3 = CompletableDeferred<Result<LoadedVideoCollection>>()
        val queue = ArrayDeque(listOf(d1, d2, d3))
        val calls = mutableListOf<VideoSortOrder?>()
        val repo = RecordingCollectionRepo { _, sort ->
            calls += sort
            queue.removeFirst().await()
        }
        val state = CollectionDetailState(repo, scope)

        state.open(VideoCollectionTarget.Mylist(10L, CloudMylistAccessScope.UNKNOWN_OWNER), initialSort = null)
        d1.complete(Result.success(mylistCollection(10L, VideoSortOrder.ADDED_AT_DESC, listOf("sm1", "sm2"))))
        assertEquals(VideoSortOrder.ADDED_AT_DESC, state.selectedSort)

        state.changeSort(VideoSortOrder.VIEW_COUNT_DESC)
        state.changeSort(VideoSortOrder.TITLE_ASC)
        d3.complete(Result.success(mylistCollection(10L, VideoSortOrder.TITLE_ASC, listOf("sm2", "sm1"))))
        d2.complete(Result.success(mylistCollection(10L, VideoSortOrder.VIEW_COUNT_DESC, listOf("smOld"))))

        assertEquals(listOf("sm2", "sm1"), state.videos.map { it.contentId })
        assertEquals(VideoSortOrder.TITLE_ASC, state.selectedSort)

        val d4 = CompletableDeferred<Result<LoadedVideoCollection>>()
        queue += d4
        state.changeSort(VideoSortOrder.LIKE_COUNT_DESC)
        d4.complete(Result.failure(IllegalStateException("一時失敗")))

        assertEquals(listOf("sm2", "sm1"), state.videos.map { it.contentId })
        assertEquals(VideoSortOrder.TITLE_ASC, state.selectedSort)
        assertTrue(state.errorMessage?.contains("一時失敗") == true)

        val d5 = CompletableDeferred<Result<LoadedVideoCollection>>()
        queue += d5
        state.retry()
        d5.complete(Result.success(mylistCollection(10L, VideoSortOrder.LIKE_COUNT_DESC, listOf("smRetry"))))

        assertNull(state.errorMessage)
        assertEquals(VideoSortOrder.LIKE_COUNT_DESC, state.selectedSort)
        assertEquals(listOf("smRetry"), state.videos.map { it.contentId })
        assertEquals(listOf(null, VideoSortOrder.VIEW_COUNT_DESC, VideoSortOrder.TITLE_ASC, VideoSortOrder.LIKE_COUNT_DESC, VideoSortOrder.LIKE_COUNT_DESC), calls)
    }

    @Test
    fun `T02_対象切替とUserDetailStateドリルダウンで旧応答破棄と公開範囲設定が行われる`() = runTest {
        val scope = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        val sessionFlow = MutableStateFlow(UserSession(userId = 1L, userSessionCookie = "user_session=A"))
        val tracker = tracker(sessionFlow, scope)
        val firstSeriesGate = CompletableDeferred<Result<LoadedVideoCollection>>()
        val recorded = mutableListOf<VideoCollectionTarget>()
        val repo = RecordingCollectionRepo { target, _ ->
            recorded += target
            if (target is VideoCollectionTarget.Series && target.seriesId == 100L) {
                firstSeriesGate.await()
            } else {
                Result.success(mylistCollection((target as VideoCollectionTarget.Mylist).mylistId, VideoSortOrder.ADDED_AT_DESC, listOf("smPub")))
            }
        }
        val userState = UserDetailState(1L, repo, scope, accountSessionTracker = tracker)

        userState.selectSeries(UserSeries(100L, "S1"))
        userState.selectMylist(CloudMylist(200L, "M1", isPublic = true))
        firstSeriesGate.complete(Result.success(seriesCollection(100L, VideoSortOrder.REGISTERED_AT_ASC, listOf("smStale"))))

        assertEquals(listOf(VideoCollectionTarget.Series(100L), VideoCollectionTarget.Mylist(200L, CloudMylistAccessScope.PUBLIC)), recorded)
        assertEquals(listOf("smPub"), userState.detailVideos.map { it.contentId })
        userState.clearDrillDown()
        assertTrue(userState.detailVideos.isEmpty())
    }

    private fun tracker(flow: MutableStateFlow<UserSession>, scope: CoroutineScope): AccountSessionTracker {
        val auth = AuthRepository::class.java.let { cls ->
            cls.cast(Proxy.newProxyInstance(cls.classLoader, arrayOf(cls)) { _, m, _ ->
                if (m.name == "getUserSession") flow else error(m.name)
            })!!
        }
        return AccountSessionTracker(auth, scope)
    }

    private class RecordingCollectionRepo(
        private val onLoad: suspend (VideoCollectionTarget, VideoSortOrder?) -> Result<LoadedVideoCollection>,
    ) : CloudLibraryRepository by unusedProxy() {
        override suspend fun getVideoCollection(
            target: VideoCollectionTarget,
            sortOrder: VideoSortOrder?,
            expectedSession: SessionRequestGuard?,
        ): Result<LoadedVideoCollection> = onLoad(target, sortOrder)
    }

    private fun seriesCollection(id: Long, sort: VideoSortOrder, ids: List<String>, excludedCount: Int = 0) = LoadedVideoCollection(
        target = VideoCollectionTarget.Series(id),
        metadata = CollectionMetadata.Series(UserSeries(id, "Series $id", itemsCount = ids.size)),
        videos = ids.map { VideoSummary(it, it, 0, 0, 0, 0, 60, "", "") },
        requestedSortOrder = sort,
        appliedSortOrder = sort,
        availableSortOrders = VideoSortOrder.SERIES_SORT_ORDERS,
        totalCount = ids.size,
        excludedCount = excludedCount,
    )

    private fun mylistCollection(id: Long, sort: VideoSortOrder, ids: List<String>) = LoadedVideoCollection(
        target = VideoCollectionTarget.Mylist(id, CloudMylistAccessScope.PUBLIC),
        metadata = CollectionMetadata.Mylist(CloudMylist(id, "Mylist $id", isPublic = true, itemsCount = ids.size), isOwned = false, isPublicKnown = true, defaultSortOrder = sort),
        videos = ids.map { VideoSummary(it, it, 0, 0, 0, 0, 60, "", "") },
        requestedSortOrder = sort,
        appliedSortOrder = sort,
        availableSortOrders = VideoSortOrder.MYLIST_SORT_ORDERS,
        totalCount = ids.size,
    )
}

private inline fun <reified T> unusedProxy(): T = T::class.java.let { t ->
    t.cast(Proxy.newProxyInstance(t.classLoader, arrayOf(t)) { _, m, _ -> error("想定外: ${m.name}") })!!
}
