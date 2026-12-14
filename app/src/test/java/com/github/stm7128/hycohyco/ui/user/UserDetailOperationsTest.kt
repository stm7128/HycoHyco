package com.github.stm7128.hycohyco.ui.user

import com.github.stm7128.hycohyco.domain.model.CloudHistoryPage
import com.github.stm7128.hycohyco.domain.model.CloudLikeHistoryItem
import com.github.stm7128.hycohyco.domain.model.CloudMylist
import com.github.stm7128.hycohyco.domain.model.CloudWatchHistoryItem
import com.github.stm7128.hycohyco.domain.model.CommentItem
import com.github.stm7128.hycohyco.domain.model.LikeResult
import com.github.stm7128.hycohyco.domain.model.NicoruHistoryItem
import com.github.stm7128.hycohyco.domain.model.OwnerProfile
import com.github.stm7128.hycohyco.domain.model.UserSearchPage
import com.github.stm7128.hycohyco.domain.model.UserSeries
import com.github.stm7128.hycohyco.domain.model.UserSession
import com.github.stm7128.hycohyco.domain.model.UserVideoPage
import com.github.stm7128.hycohyco.domain.model.VideoSortOrder
import com.github.stm7128.hycohyco.domain.model.VideoSummary
import com.github.stm7128.hycohyco.domain.repository.AuthRepository
import com.github.stm7128.hycohyco.domain.repository.CloudLibraryRepository
import com.github.stm7128.hycohyco.domain.repository.InteractionRepository
import com.github.stm7128.hycohyco.domain.session.AccountSessionTracker
import com.github.stm7128.hycohyco.domain.session.SessionRequestGuard
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [UserDetailOperations] および [UserDetailState] のページネーション・フォローガード境界テスト。
 */
class UserDetailOperationsTest {

    @Test
    fun `初回ロード中はtoggleFollowがブロックされ通信を発火しない`() = runBlocking {
        val fakeInteraction = FakeInteractionRepository()
        val state = UserDetailState(
            userId = 42L,
            repo = FakeCloudLibraryRepository(),
            coroutineScope = this,
            interactionRepository = fakeInteraction,
            authRepository = FakeAuthRepository()
        ).apply {
            isLoading = true
        }

        state.toggleFollow()
        assertFalse(state.isFollowSubmitting)
        assertEquals(0, fakeInteraction.followCalls)
    }

    @Test
    fun `フォロー成功時は状態・フォロワー数・コールバックが同期され送信フラグが解除される`() = runBlocking {
        val fakeInteraction = FakeInteractionRepository()
        var notifiedPair: Pair<Long, Boolean>? = null
        val state = UserDetailState(
            userId = 42L,
            repo = FakeCloudLibraryRepository(),
            coroutineScope = this,
            interactionRepository = fakeInteraction
        ).apply {
            isLoading = false
            isFollowed = false
            profile = OwnerProfile(id = 42L, nickname = "テスト", followerCount = 10L)
            onFollowChanged = { uid, followed -> notifiedPair = uid to followed }
        }

        state.toggleFollow()
        kotlinx.coroutines.yield()

        assertTrue(state.isFollowed)
        assertFalse(state.isFollowSubmitting)
        assertEquals(11L, state.profile?.followerCount)
        assertEquals(42L to true, notifiedPair)

        // 失敗時も finally で isFollowSubmitting が必ず false に戻る
        fakeInteraction.shouldFail = true
        state.toggleFollow()
        kotlinx.coroutines.yield()
        assertTrue(state.isFollowed)
        assertFalse(state.isFollowSubmitting)
        assertEquals("ネットワークエラー", state.followFeedbackMessage)
    }

    @Test
    fun `重複ページ受信時はhasMoreを打ち切り総数残存時の削除欠けページでは継続する`() = runBlocking {
        val state = UserDetailState(
            userId = 42L,
            repo = FakeCloudLibraryRepository(),
            coroutineScope = this
        )
        val initial = listOf(dummyVideo("sm1"), dummyVideo("sm2"))

        // 1. 全件重複ページ -> hasMore = false
        var hasMoreDup = true
        var appendedDup: List<VideoSummary> = initial
        var pageDup = 1
        state.loadNextUserDetailPage(
            currentItems = initial,
            currentPage = 1,
            pageSize = 25,
            isLoadingMore = false,
            hasMore = hasMoreDup,
            setLoadingMore = {},
            setHasMore = { hasMoreDup = it },
            keySelector = { it.contentId },
            fetchPage = { Result.success(listOf(dummyVideo("sm1"), dummyVideo("sm2"))) },
            onAppended = { list, next -> appendedDup = list; pageDup = next }
        )
        kotlinx.coroutines.yield()
        assertFalse(hasMoreDup)
        assertEquals(1, pageDup)
        assertEquals(2, appendedDup.size)

        // 2. newItems.size < pageSize でも totalCount 残存時は継続する
        var hasMorePartial = true
        var pagePartial = 1
        var mergedCount = 0
        state.loadNextUserDetailPage(
            currentItems = initial,
            currentPage = 1,
            pageSize = 25,
            isLoadingMore = false,
            hasMore = hasMorePartial,
            setLoadingMore = {},
            setHasMore = { hasMorePartial = it },
            keySelector = { it.contentId },
            fetchPage = { Result.success(listOf(dummyVideo("sm3"))) },
            hasRemainingByTotal = { true },
            onAppended = { list, next -> mergedCount = list.size; pagePartial = next }
        )
        kotlinx.coroutines.yield()
        assertTrue(hasMorePartial)
        assertEquals(2, pagePartial)
        assertEquals(3, mergedCount)
    }

    @Test
    fun `アカウントセッション交代時は旧フォロー結果の適用を抑止しguardを引き渡す`() = runBlocking {
        val tracker = AccountSessionTracker()
        val deferred = kotlinx.coroutines.CompletableDeferred<Result<Unit>>()
        val interaction = FakeInteractionRepository().apply {
            pendingFollow = deferred
        }
        val state = UserDetailState(
            userId = 42L,
            repo = FakeCloudLibraryRepository(),
            coroutineScope = this,
            interactionRepository = interaction,
            accountSessionTracker = tracker,
        ).apply {
            isLoading = false
            isFollowed = false
        }

        val expectedGen = tracker.currentGuard().generation
        state.toggleFollow()
        kotlinx.coroutines.yield()
        assertEquals(expectedGen, interaction.lastCapturedGuard?.generation)

        tracker.markExplicitSessionTransition()
        deferred.complete(Result.success(Unit))
        kotlinx.coroutines.yield()
        assertFalse(state.isFollowed)
        assertFalse(state.isFollowSubmitting)
    }

    private fun dummyVideo(id: String) = VideoSummary(
        contentId = id,
        title = "タイトル $id",
        viewCounter = 0,
        commentCounter = 0,
        likeCounter = 0,
        mylistCounter = 0,
        lengthSeconds = 60,
        thumbnailUrl = "",
        startTime = ""
    )

    private class FakeInteractionRepository : InteractionRepository {
        var followCalls = 0
        var shouldFail = false
        var lastCapturedGuard: SessionRequestGuard? = null
        var pendingFollow: kotlinx.coroutines.CompletableDeferred<Result<Unit>>? = null

        override suspend fun likeVideo(videoId: String, expectedSession: SessionRequestGuard?): Result<LikeResult> = Result.failure(UnsupportedOperationException())
        override suspend fun unlikeVideo(videoId: String, expectedSession: SessionRequestGuard?): Result<Unit> = Result.failure(UnsupportedOperationException())
        override suspend fun followUser(userId: Long, expectedSession: SessionRequestGuard?): Result<Unit> {
            followCalls++
            lastCapturedGuard = expectedSession
            pendingFollow?.let { return it.await() }
            return if (shouldFail) Result.failure(RuntimeException("ネットワークエラー")) else Result.success(Unit)
        }
        override suspend fun unfollowUser(userId: Long, expectedSession: SessionRequestGuard?): Result<Unit> {
            followCalls++
            return if (shouldFail) Result.failure(RuntimeException("ネットワークエラー")) else Result.success(Unit)
        }
        override suspend fun isUserFollowed(userId: Long, expectedSession: SessionRequestGuard?): Result<Boolean> = Result.success(false)
        override suspend fun postComment(videoId: String, threadId: Long, serverUrl: String, body: String, commands: List<String>, vposMs: Long, expectedSession: SessionRequestGuard?): Result<CommentItem> = Result.failure(UnsupportedOperationException())
        override suspend fun deleteComment(videoId: String, threadId: Long, serverUrl: String, commentId: String, commentNo: Long, expectedSession: SessionRequestGuard?): Result<Unit> = Result.failure(UnsupportedOperationException())
        override suspend fun postNicoru(videoId: String, threadId: Long, serverUrl: String, commentNo: Long, commentBody: String, fork: String, expectedSession: SessionRequestGuard?): Result<Pair<String, Int>> = Result.failure(UnsupportedOperationException())
        override suspend fun deleteNicoru(nicoruId: String, expectedSession: SessionRequestGuard?): Result<Unit> = Result.failure(UnsupportedOperationException())
    }

    private class FakeAuthRepository : AuthRepository {
        override val userSession: Flow<UserSession> = MutableStateFlow(UserSession(userId = 1L, nickname = "self"))
        override suspend fun importSessionCookie(cookieValue: String): Result<UserSession> = Result.failure(UnsupportedOperationException())
        override suspend fun refreshProfile(): Result<UserSession> = Result.failure(UnsupportedOperationException())
        override suspend fun logout() = Unit
    }

    private class FakeCloudLibraryRepository : CloudLibraryRepository {
        override suspend fun getWatchLaterVideos(page: Int, expectedSession: SessionRequestGuard?): Result<List<VideoSummary>> = Result.success(emptyList())
        override suspend fun addWatchLater(videoId: String, expectedSession: SessionRequestGuard?): Result<Unit> = Result.success(Unit)
        override suspend fun deleteWatchLaterItem(itemId: String, expectedSession: SessionRequestGuard?): Result<Unit> = Result.success(Unit)
        override suspend fun getMylists(expectedSession: SessionRequestGuard?): Result<List<CloudMylist>> = Result.success(emptyList())
        override suspend fun createMylist(name: String, description: String, isPublic: Boolean, expectedSession: SessionRequestGuard?): Result<CloudMylist> =
            Result.failure(UnsupportedOperationException("公式マイリストの作成は検証対象外です"))
        override suspend fun updateMylist(mylistId: Long, name: String, description: String, isPublic: Boolean, expectedSession: SessionRequestGuard?): Result<Unit> =
            Result.failure(UnsupportedOperationException("公式マイリストの更新は検証対象外です"))
        override suspend fun deleteMylist(mylistId: Long, expectedSession: SessionRequestGuard?): Result<Unit> =
            Result.failure(UnsupportedOperationException("公式マイリストの削除は検証対象外です"))
        override suspend fun addMylistItem(mylistId: Long, videoId: String, expectedSession: SessionRequestGuard?): Result<Unit> = Result.success(Unit)
        override suspend fun deleteMylistItem(mylistId: Long, itemId: String, expectedSession: SessionRequestGuard?): Result<Unit> = Result.success(Unit)
        override suspend fun getMylistVideos(mylistId: Long, page: Int, expectedSession: SessionRequestGuard?): Result<List<VideoSummary>> = Result.success(emptyList())
        override suspend fun getMylistDetail(mylistId: Long, expectedSession: SessionRequestGuard?): Result<Pair<CloudMylist, List<VideoSummary>>> = Result.failure(UnsupportedOperationException())
        override suspend fun getFollowFeed(expectedSession: SessionRequestGuard?): Result<List<VideoSummary>> = Result.success(emptyList())
        override suspend fun getOwnerVideos(userId: Long, page: Int, sortOrder: VideoSortOrder): Result<UserVideoPage> = Result.success(UserVideoPage())
        override suspend fun getOwnerShorts(userId: Long, page: Int, sortOrder: VideoSortOrder): Result<UserVideoPage> = Result.success(UserVideoPage())
        override suspend fun getOwnerProfile(userId: Long): Result<OwnerProfile> = Result.failure(UnsupportedOperationException())
        override suspend fun getOwnerSeries(userId: Long): Result<List<UserSeries>> = Result.success(emptyList())
        override suspend fun getSeriesVideos(seriesId: Long): Result<List<VideoSummary>> = Result.success(emptyList())
        override suspend fun getSeriesDetail(seriesId: Long): Result<Pair<UserSeries, List<VideoSummary>>> = Result.failure(UnsupportedOperationException())
        override suspend fun getOwnerPublicMylists(userId: Long): Result<List<CloudMylist>> = Result.success(emptyList())
        override suspend fun getFollowingUsers(userId: Long, page: Int): Result<List<OwnerProfile>> = Result.success(emptyList())
        override suspend fun getFollowers(userId: Long, page: Int): Result<List<OwnerProfile>> = Result.success(emptyList())
        override suspend fun searchUsers(keyword: String, offset: Int): Result<UserSearchPage> = Result.success(UserSearchPage())
        override suspend fun getCloudWatchHistory(cursor: String?, expectedSession: SessionRequestGuard?): Result<CloudHistoryPage<CloudWatchHistoryItem>> = Result.failure(UnsupportedOperationException())
        override suspend fun deleteCloudWatchHistory(videoId: String?, expectedSession: SessionRequestGuard?): Result<Unit> = Result.success(Unit)
        override suspend fun deleteCloudWatchHistoryVideo(videoId: String, expectedSession: SessionRequestGuard?): Result<Unit> = Result.success(Unit)
        override suspend fun getCloudLikeHistory(page: Int, expectedSession: SessionRequestGuard?): Result<CloudHistoryPage<CloudLikeHistoryItem>> = Result.failure(UnsupportedOperationException())
        override suspend fun unlikeCloudVideo(videoId: String, expectedSession: SessionRequestGuard?): Result<Unit> = Result.success(Unit)
        override suspend fun getNicoruReceiveHistory(cursor: String?, byVideoOwner: Boolean, expectedSession: SessionRequestGuard?): Result<CloudHistoryPage<NicoruHistoryItem>> = Result.failure(UnsupportedOperationException())
        override suspend fun getNicoruReceiveCount(expectedSession: SessionRequestGuard?): Result<Int> = Result.success(0)
        override suspend fun getNicoruSendHistory(cursor: String?, expectedSession: SessionRequestGuard?): Result<CloudHistoryPage<NicoruHistoryItem>> = Result.failure(UnsupportedOperationException())
        override suspend fun deleteNicoruSendItem(nicoruId: String, expectedSession: SessionRequestGuard?): Result<Unit> = Result.success(Unit)
    }
}
